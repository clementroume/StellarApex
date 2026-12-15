package apex.stellar.aldebaran.service;

import static apex.stellar.aldebaran.config.RedisCacheConfig.CACHE_WODS;

import apex.stellar.aldebaran.dto.BalanceExclusionResponse;
import apex.stellar.aldebaran.dto.UncountedLineResponse;
import apex.stellar.aldebaran.model.entities.BalanceLineExclusion;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.enums.UncountedReason;
import apex.stellar.aldebaran.repository.BalanceLineExclusionRepository;
import apex.stellar.aldebaran.repository.BalanceWeekRepository;
import apex.stellar.aldebaran.repository.WodRepository;
import apex.stellar.aldebaran.security.SecurityService;
import apex.stellar.sol.problem.DataConflictException;
import apex.stellar.sol.problem.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the stored weeks of the balance honest (D120): every write that changes what an athlete did
 * only marks the weeks to rebuild; the rebuild happens on the next display.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BalanceMaintenanceService {

  private final BalanceWeekRepository weekRepository;
  private final WodRepository wodRepository;
  private final CacheManager cacheManager;
  private final BalanceLineExclusionRepository exclusionRepository;
  private final SecurityService securityService;
  private final Clock clock;

  /**
   * A score was logged, corrected, re-dated or deleted. On a WOD that feeds the records, the later
   * weeks are marked too: "near the record" reads the record of each day (D124).
   *
   * @param userIds The athletes of the score (a whole team).
   * @param date The day of the score (call once per day when re-dated).
   * @param wod Its WOD.
   */
  public void scoreChanged(Collection<Long> userIds, @Nullable LocalDate date, Wod wod) {
    if (date == null) {
      return;
    }
    LocalDate monday = WeeklyBalanceService.monday(date);
    boolean feedsRecords = LiftVariant.of(wod).isPresent();
    for (Long userId : userIds) {
      if (feedsRecords) {
        weekRepository.markStale(userId, monday);
        weekRepository.markStaleAfter(userId, monday);
      } else {
        weekRepository.markStale(userId, monday);
      }
    }
  }

  /**
   * A journal was created, deleted, or one of its blocks checked or unchecked.
   *
   * @param userId The athlete.
   * @param date The day of the journal.
   */
  public void journalChanged(Long userId, @Nullable LocalDate date) {
    if (date != null) {
      weekRepository.markStale(userId, WeeklyBalanceService.monday(date));
    }
  }

  /**
   * A WOD's prescription changed: the journals that checked one of its blocks count it again.
   *
   * @param wodId The WOD.
   */
  public void wodChanged(Long wodId) {
    weekRepository.markStaleForWod(wodId);
  }

  /**
   * A session's blocks changed (a block added, removed, or borrowing another WOD).
   *
   * @param sessionId The session.
   */
  public void sessionChanged(Long sessionId) {
    weekRepository.markStaleForSession(sessionId);
  }

  /** The catalog changed (roles, values of a set, modality): every week is rebuilt. */
  public void catalogChanged() {
    weekRepository.markAllStale();
  }

  /**
   * Marks every week to rebuild, recomputes the modalities of every WOD with the rules of today
   * (calibration during the beta, D120, D127). The records are rebuilt after it, pair by pair
   * ({@link MovementRecordService#rebuildAll}, D318).
   */
  @Transactional
  public void recomputeAll() {
    weekRepository.markAllStale();
    int changed = 0;
    for (Wod wod : wodRepository.findAll()) {
      var modalities = CatalogRules.modalities(wod.getMovements());
      if (!modalities.equals(wod.getModalities())) {
        wod.getModalities().clear();
        wod.getModalities().addAll(modalities);
        changed++;
      }
    }
    Cache wods = cacheManager.getCache(CACHE_WODS);
    if (wods != null) {
      wods.clear();
    }
    log.info("Balance recompute: every week marked stale, modalities changed on {} WODs", changed);
  }

  /**
   * Lists the WOD lines that count nothing in the balance (D121 rule 5, D126): an unreadable text,
   * or a unit without the value of one set in the catalog. Admin control, read only.
   *
   * @return The lines, by WOD title then position.
   */
  @Transactional(readOnly = true)
  public List<UncountedLineResponse> uncountedLines() {
    Map<Long, BalanceLineExclusion> exclusions =
        exclusionRepository.findAll().stream()
            .collect(Collectors.toMap(BalanceLineExclusion::getWodMovementId, Function.identity()));
    List<UncountedLineResponse> lines = new ArrayList<>();
    for (Wod wod : wodRepository.findAllWithMovements()) {
      wod.getMovements().stream()
          .sorted(Comparator.comparing(WodMovement::getOrderIndex, Comparator.nullsLast(Comparator.naturalOrder())))
          .forEach(
              line -> {
                UncountedReason reason = BalanceCalculator.uncounted(wod, line);
                if (reason != null) {
                  BalanceLineExclusion exclusion = exclusions.get(line.getId());
                  // Validated for another reason or another text: back to the lines to check
                  if (exclusion != null
                      && (exclusion.getReason() != reason
                          || !Objects.equals(exclusion.getRepsScheme(), line.getRepsScheme()))) {
                    exclusion = null;
                  }
                  lines.add(
                      new UncountedLineResponse(
                          line.getId(),
                          wod.getId(),
                          wod.getTitle(),
                          wod.isPublic(),
                          wod.isStandalone(),
                          line.getOrderIndex() == null ? 0 : line.getOrderIndex(),
                          line.getMovement().getName(),
                          line.getRepsScheme(),
                          reason,
                          exclusion == null
                              ? null
                              : new BalanceExclusionResponse(
                                  exclusion.getNote(), exclusion.getCreatedAt())));
                }
              });
    }
    return lines;
  }

  /**
   * Validates a line of the control as counting nothing on purpose (D316), or changes its note.
   *
   * @param wodMovementId The line.
   * @param note Why.
   * The exclusion holds for the line's reason and text of now.
   *
   * @param wodMovementId The line.
   * @param note Why.
   * @return The exclusion.
   * @throws ResourceNotFoundException when the line does not exist.
   * @throws DataConflictException when the line counts in the balance.
   */
  @Transactional
  public BalanceExclusionResponse exclude(Long wodMovementId, String note) {
    WodMovement line =
        exclusionRepository
            .findWodIdOfLine(wodMovementId)
            .flatMap(wodRepository::findByIdWithMovements)
            .flatMap(
                wod ->
                    wod.getMovements().stream()
                        .filter(l -> wodMovementId.equals(l.getId()))
                        .findFirst())
            .orElseThrow(
                () -> new ResourceNotFoundException("error.wod.movement.not.found", wodMovementId));
    UncountedReason reason = BalanceCalculator.uncounted(line.getWod(), line);
    if (reason == null) {
      throw new DataConflictException("error.balance.exclusion.counted", wodMovementId);
    }
    Instant now = Instant.now(clock);
    exclusionRepository.upsert(
        wodMovementId,
        note.strip(),
        reason.name(),
        line.getRepsScheme(),
        securityService.getCurrentUserId(),
        now);
    return new BalanceExclusionResponse(note.strip(), now);
  }

  /**
   * Withdraws the validation of a line: it is listed again with the lines to look at.
   *
   * @param wodMovementId The line.
   */
  @Transactional
  public void include(Long wodMovementId) {
    exclusionRepository.deleteById(wodMovementId);
  }
}
