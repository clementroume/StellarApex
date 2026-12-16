package apex.stellar.aldebaran.service;

import static apex.stellar.aldebaran.config.RedisCacheConfig.CACHE_WODS;

import apex.stellar.aldebaran.client.AntaresClient;
import apex.stellar.aldebaran.dto.MovementComponentDto;
import apex.stellar.aldebaran.dto.MovementResponse;
import apex.stellar.aldebaran.dto.PositionValueDto;
import apex.stellar.aldebaran.dto.WodBlockDto;
import apex.stellar.aldebaran.dto.WodCopyRequest;
import apex.stellar.aldebaran.dto.WodFacetsResponse;
import apex.stellar.aldebaran.dto.WodMovementRequest;
import apex.stellar.aldebaran.dto.WodMovementResponse;
import apex.stellar.aldebaran.dto.WodPreviewResponse;
import apex.stellar.aldebaran.dto.WodReferenceData;
import apex.stellar.aldebaran.dto.WodRequest;
import apex.stellar.aldebaran.dto.WodResponse;
import apex.stellar.aldebaran.dto.WodScaledLineRequest;
import apex.stellar.aldebaran.dto.WodScaledLineResponse;
import apex.stellar.aldebaran.dto.WodSummaryResponse;
import apex.stellar.aldebaran.dto.WodTeamGroupDto;
import apex.stellar.aldebaran.exception.InvalidWodException;
import apex.stellar.aldebaran.exception.InvalidWodMovementException;
import apex.stellar.aldebaran.exception.WodLockedException;
import apex.stellar.aldebaran.mapper.WodMapper;
import apex.stellar.aldebaran.model.entities.CatalogCode;
import apex.stellar.aldebaran.model.entities.Movement;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.entities.Wod.WodCategory;
import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import apex.stellar.aldebaran.model.entities.WodBlock;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.entities.WodMovementPositionValue;
import apex.stellar.aldebaran.model.entities.WodScaledLine;
import apex.stellar.aldebaran.model.entities.WodTeamGroup;
import apex.stellar.aldebaran.model.enums.Technique;
import apex.stellar.aldebaran.model.enums.Unit;
import apex.stellar.aldebaran.model.enums.WodScope;
import apex.stellar.aldebaran.repository.MovementRepository;
import apex.stellar.aldebaran.repository.ScoreRepository;
import apex.stellar.aldebaran.repository.SessionBlockRepository;
import apex.stellar.aldebaran.repository.WodRepository;
import apex.stellar.aldebaran.security.SecurityService;
import apex.stellar.sol.problem.DataConflictException;
import apex.stellar.sol.problem.ResourceNotFoundException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Service responsible for the lifecycle management of Workout of the Day (WOD) entities.
 *
 * <p>This service orchestrates the creation, modification, and retrieval of WODs.
 *
 * <p><b>Performance Strategy:</b>
 *
 * <ul>
 *   <li><b>Batch Fetching:</b> Uses {@code findAllById} to load associated movements in a single
 *       query, eliminating N+1 issues.
 *   <li><b>Read-Optimized:</b> Uses Database Projections for lists and EntityGraphs for details.
 *   <li><b>Smart Updates:</b> Updates collections in-place to minimize database churn.
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WodService {

  private final WodRepository wodRepository;
  private final MovementRepository movementRepository;
  private final MovementService movementService;
  private final ScoreRepository scoreRepository;
  private final WodMapper wodMapper;
  private final SecurityService securityService;
  private final AntaresClient antaresClient;
  private final SessionBlockRepository sessionBlockRepository;
  private final BalanceMaintenanceService balanceMaintenance;
  private final BenchmarkService benchmarkService;

  /**
   * Retrieves the WOD list with a sub-category filter, each summary carrying the names of its
   * movements in order (catalogue preview).
   *
   * @param search Optional title search.
   * @param type Optional format.
   * @param structure Optional sub-category.
   * @param category Optional category (family).
   * @param movementId Optional movement contained.
   * @param scope List scope.
   * @param gymId Optional gym.
   * @param authorId Optional author of personal WODs.
   * @param pageable Pagination and sorting.
   * @return A slice of WOD summaries.
   */
  @Transactional(readOnly = true)
  @SuppressWarnings("java:S107") // Mirrors the list filters
  public Slice<WodSummaryResponse> getWods(
      String search,
      WodType type,
      WodStructure structure,
      WodCategory category,
      Long movementId,
      WodScope scope,
      Long gymId,
      Long authorId,
      Pageable pageable) {

    WodScope effectiveScope = scope != null ? scope : WodScope.ALL;

    Slice<WodSummaryResponse> page =
        wodRepository
            .findSecure(
                toSearchPattern(search),
                type,
                category,
                movementId,
                effectiveScope.name(),
                gymId,
                authorId,
                securityService.getCurrentUserId(),
                securityService.getCurrentUserMemberGymIds(),
                securityService.isCurrentUserAdmin(),
                structure,
                pageable)
            .map(wodMapper::toSummary);
    if (page.getContent().isEmpty()) {
      return page;
    }
    Map<Long, List<String>> names = new HashMap<>();
    for (WodMovement line :
        wodRepository.findPreviewLines(page.getContent().stream().map(WodSummaryResponse::id).toList())) {
      names
          .computeIfAbsent(line.getWod().getId(), k -> new ArrayList<>())
          .add(CatalogRules.listName(line));
    }
    return page.map(w -> w.withMovementNames(names.getOrDefault(w.id(), List.of())));
  }

  /**
   * Counts the WODs of the list for the same filters (numbered pagination).
   *
   * @return The number of WODs.
   */
  @Transactional(readOnly = true)
  @SuppressWarnings("java:S107") // Mirrors the list filters
  public long countWods(
      String search,
      WodType type,
      WodStructure structure,
      WodCategory category,
      Long movementId,
      WodScope scope,
      Long gymId,
      Long authorId) {
    return wodRepository.countSecure(
        toSearchPattern(search),
        type,
        category,
        movementId,
        (scope != null ? scope : WodScope.ALL).name(),
        gymId,
        authorId,
        securityService.getCurrentUserId(),
        securityService.getCurrentUserMemberGymIds(),
        securityService.isCurrentUserAdmin(),
        structure);
  }

  /**
   * Computes the values available to filter the WOD list.
   *
   * <p>WOD formats, categories and the counts per category follow the search and scope but not the
   * format and category filters themselves, so the UI only offers values that return results; the
   * sub-categories are those present for the given format. Gyms and authors ignore the scope, gym
   * and author filters: they feed the admin selectors, which must keep offering the other choices.
   *
   * @param search Optional title search.
   * @param scope List scope (defaults to ALL).
   * @param gymId Optional gym filter.
   * @param authorId Optional author filter (personal WODs).
   * @param type Format whose sub-categories are listed, or null.
   * @return The facets.
   */
  @Transactional(readOnly = true)
  public WodFacetsResponse getFacets(
      String search, WodScope scope, Long gymId, Long authorId, WodType type) {
    String pattern = toSearchPattern(search);
    String effectiveScope = (scope != null ? scope : WodScope.ALL).name();
    Long userId = securityService.getCurrentUserId();
    var memberGymIds = securityService.getCurrentUserMemberGymIds();
    boolean isAdmin = securityService.isCurrentUserAdmin();

    List<WodType> types =
        wodRepository
            .findSecureWodTypes(
                pattern,
                null,
                null,
                null,
                effectiveScope,
                gymId,
                authorId,
                userId,
                memberGymIds,
                isAdmin)
            .stream()
            .sorted()
            .toList();
    List<WodCategory> categories =
        wodRepository
            .findSecureCategories(
                pattern,
                null,
                null,
                null,
                effectiveScope,
                gymId,
                authorId,
                userId,
                memberGymIds,
                isAdmin)
            .stream()
            .sorted()
            .toList();
    List<Long> gymIds =
        wodRepository
            .findSecureGymIds(
                pattern, null, null, null, "ALL", null, null, userId, memberGymIds, isAdmin)
            .stream()
            .sorted()
            .toList();
    List<Long> authorIds =
        wodRepository
            .findSecureAuthorIds(
                pattern, null, null, null, "ALL", null, null, userId, memberGymIds, isAdmin)
            .stream()
            .sorted()
            .toList();

    Map<String, Long> categoryCounts = new LinkedHashMap<>();
    long total = 0;
    for (Object[] row :
        wodRepository.countSecureByCategory(
            pattern, null, null, null, effectiveScope, gymId, authorId, userId, memberGymIds, isAdmin)) {
      long count = (Long) row[1];
      categoryCounts.put(row[0] == null ? "NONE" : ((WodCategory) row[0]).name(), count);
      total += count;
    }
    List<WodStructure> structures =
        type == null
            ? List.of()
            : wodRepository
                .findSecureStructures(
                    pattern, type, null, null, effectiveScope, gymId, authorId, userId, memberGymIds,
                    isAdmin)
                .stream()
                .sorted()
                .toList();

    return new WodFacetsResponse(
        types, categories, gymIds, authorIds, categoryCounts, total, structures);
  }

  private static String toSearchPattern(String search) {
    return StringUtils.hasText(search) ? "%" + search.trim().toLowerCase(Locale.ROOT) + "%" : null;
  }

  /**
   * Retrieves full details of a specific WOD.
   *
   * <p><b>Optimization:</b> Uses {@code EntityGraph} to fetch the WOD and all movements in a single
   * query. Results are cached to reduce the database load.
   *
   * @param id The WOD ID.
   * @return The detailed response.
   * @throws ResourceNotFoundException if the WOD is not found.
   */
  @Transactional(readOnly = true)
  @Cacheable(value = CACHE_WODS, key = "#id")
  public WodResponse getWodDetail(Long id) {

    return wodRepository
        .findByIdWithMovements(id)
        .map(wodMapper::toResponse)
        .orElseThrow(() -> new ResourceNotFoundException("error.wod.not.found", id));
  }

  /**
   * Creates a new WOD.
   *
   * <p><b>Optimization:</b> Pre-fetches all referenced movements in a single SQL query using a Map
   * structure. This prevents the "N+1 Selects" problem while keeping the logic within a single
   * transaction scope.
   *
   * @param request The creation payload.
   * @return The created WOD details.
   */
  @Transactional
  public WodResponse createWod(WodRequest request) {
    if (request.isPublic()) {
      benchmarkService.invalidateAfterCommit();
    }
    return wodMapper.toResponse(create(request, null, true));
  }

  /**
   * The WOD as it would be saved, without saving it: lines normalized by the catalog, their display
   * (usual names), equivalences and modalities, after the same format checks as a creation. Gym,
   * competition and team ownership are not checked (the editor's preview, before the WOD has a
   * place).
   *
   * @param request The WOD being written.
   * @return The WOD as it reads, without id, and its points to check ({@link WodAdvisories}).
   * @throws InvalidWodException if the WOD breaks a format rule.
   */
  @Transactional(readOnly = true)
  public WodPreviewResponse previewWod(WodRequest request) {
    Wod wod = build(request, null, true, false);
    return new WodPreviewResponse(
        wodMapper.toResponse(wod), WodAdvisories.of(wod), benchmarkService.of(wod).orElse(null));
  }

  /**
   * Copies a WOD (prescription, texts and movements) into a gym or as a personal WOD of the caller.
   * The copy is never public, is not locked by the scores of its source and keeps a link to it.
   *
   * @param id The ID of the WOD to copy.
   * @param request The target gym and the competition flag.
   * @return The created copy.
   * @throws ResourceNotFoundException if the source WOD does not exist.
   * @throws InvalidWodException if a competition copy has no gym, or the target gym is a virtual
   *     programming (it sells its own programming: no copies, no competitions).
   */
  @Transactional
  public WodResponse copyWod(Long id, WodCopyRequest request) {
    WodResponse source =
        wodRepository
            .findByIdWithMovements(id)
            .map(wodMapper::toResponse)
            .orElseThrow(() -> new ResourceNotFoundException("error.wod.not.found", id));
    if (request.gymId() != null && antaresClient.isProgrammingGym(request.gymId())) {
      throw new InvalidWodException("error.wod.copy.programming");
    }

    WodRequest copy =
        new WodRequest(
                source.title(),
                source.wodType(),
                source.category(),
                source.scoreType(),
                null,
                null,
                false,
                false,
                source.descriptionEn(),
                source.descriptionFr(),
                source.notesEn(),
                source.notesFr(),
                source.tiebreakEn(),
                source.tiebreakFr(),
                source.timeCapSeconds(),
                source.repsPerRound(),
                source.emomInterval(),
                source.emomRounds(),
                source.repScheme(),
                List.of(),
                source.rounds(),
                source.restSeconds(),
                source.workSeconds(),
                source.ladderStart(),
                source.ladderStep(),
                source.carriedLoad(),
                source.carriedLoadFemale(),
                source.carriedLoadUnit(),
                source.structure(),
                source.teamSize(),
                source.teamMode(),
                null,
                source.rules().withFollowsWodId(
                    followedInCopy(source.rules().followsWodId(), request.gymId())),
                source.blocks(),
                source.teamGroups())
            .ownedBy(
                request.gymId(),
                request.competition(),
                source.movements().stream().map(WodService::toMovementRequest).toList());

    Wod saved = create(copy, id, true);
    log.info("Copied WOD id={} into WOD id={} (gym {})", id, saved.getId(), saved.getGymId());
    return wodMapper.toResponse(saved);
  }

  /**
   * The WOD a copy follows (D198): the target gym's latest copy of the WOD its source follows, else
   * that WOD when it is public, else none (a private WOD of another gym is never linked).
   *
   * @param followsWodId The WOD the source follows, or null.
   * @param gymId The target gym, or null.
   * @return The WOD the copy follows, or null.
   */
  private Long followedInCopy(Long followsWodId, Long gymId) {
    if (followsWodId == null) {
      return null;
    }
    if (gymId != null) {
      Optional<Wod> boxCopy =
          wodRepository.findFirstByGymIdAndSourceWodIdOrderByIdDesc(gymId, followsWodId);
      if (boxCopy.isPresent()) {
        return boxCopy.get().getId();
      }
    }
    return wodRepository.findById(followsWodId).filter(Wod::isPublic).map(Wod::getId).orElse(null);
  }

  /**
   * Creates the WOD of a session block ({@code standalone = false}): hidden from WOD lists, read
   * and edited through its session. The caller sets its gym, visibility and competition flag.
   *
   * @param request The WOD definition.
   * @return The saved entity.
   */
  @Transactional
  public Wod createSessionWod(WodRequest request) {
    return create(request, null, false);
  }

  /**
   * Copies a standalone WOD (e.g. the public Open WOD) as the competition WOD of a session block of
   * a physical box.
   *
   * @param sourceId The WOD to copy.
   * @param gymId The box.
   * @return The saved copy ({@code standalone = false}, competition).
   * @throws InvalidWodException if the gym is a virtual program.
   */
  @Transactional
  public Wod copySessionWod(Long sourceId, Long gymId) {
    WodResponse copy = copyWod(sourceId, new WodCopyRequest(gymId, true));
    Wod saved = wodRepository.getReferenceById(copy.id());
    saved.setStandalone(false);
    return saved;
  }

  /**
   * Updates the WOD of a session block. A WOD with scores keeps the usual lock (409).
   *
   * @param id The session WOD.
   * @param request The WOD definition (ownership set by the caller).
   * @return The saved entity.
   */
  @Transactional
  @CacheEvict(value = CACHE_WODS, key = "#id")
  public Wod updateSessionWod(Long id, WodRequest request) {
    if (scoreRepository.existsByWodId(id)) {
      throw new WodLockedException("error.wod.locked", id);
    }
    balanceMaintenance.wodChanged(id);
    return update(id, request);
  }

  /**
   * Deletes the WOD of a session block, once no block points at it any more.
   *
   * @param id The session WOD.
   */
  @Transactional
  @CacheEvict(value = CACHE_WODS, key = "#id")
  public void deleteSessionWod(Long id) {
    wodRepository.deleteById(id);
    log.info("Deleted session WOD id={}", id);
  }

  private static WodMovementRequest toMovementRequest(WodMovementResponse wm) {
    return new WodMovementRequest(
        wm.movement().id(),
        wm.orderIndex(),
        wm.repsScheme(),
        wm.weight(),
        wm.weightFemale(),
        wm.weightUnit(),
        wm.durationSeconds(),
        wm.durationDisplayUnit(),
        wm.distance(),
        wm.distanceUnit(),
        wm.calories(),
        wm.caloriesFemale(),
        wm.height(),
        wm.heightFemale(),
        wm.heightUnit(),
        wm.equipment(),
        wm.techniques(),
        wm.notesEn(),
        wm.notesFr(),
        wm.sets(),
        wm.segment(),
        wm.complexGroup(),
        wm.teamSplit(),
        wm.percentOfRm(),
        wm.rmReps(),
        wm.componentTechniques(),
        wm.length(),
        wm.lengthUnit(),
        toScaledRequest(wm.scaled()),
        wm.rules(),
        wm.positionValues());
  }

  /** The request that rebuilds a line of the official Scaled version (copy of a WOD). */
  private static WodScaledLineRequest toScaledRequest(WodScaledLineResponse s) {
    if (s == null) {
      return null;
    }
    return new WodScaledLineRequest(
        s.movement().id(),
        s.equipment(),
        s.techniques(),
        s.repsScheme(),
        s.weight(),
        s.weightFemale(),
        s.weightUnit(),
        s.distance(),
        s.distanceUnit(),
        s.calories(),
        s.caloriesFemale(),
        s.height(),
        s.heightFemale(),
        s.heightUnit(),
        s.durationSeconds());
  }

  /**
   * Builds, checks and saves a new WOD authored by the current user.
   *
   * @param request The WOD definition.
   * @param sourceWodId The WOD it was copied from, or null.
   * @param standalone False for the WOD of a session block.
   * @return The saved entity.
   */
  private Wod create(WodRequest request, Long sourceWodId, boolean standalone) {
    Wod wod = build(request, sourceWodId, standalone, true);

    // 3. Save & Map
    Wod savedWod = wodRepository.save(wod);

    log.info(
        "Created WOD id={} with {} movements", savedWod.getId(), savedWod.getMovements().size());

    // Mapping occurs inside the transaction (caller), avoiding LazyInitializationException
    return savedWod;
  }

  /**
   * Builds and checks a new WOD authored by the current user, without saving it.
   *
   * @param request The WOD definition.
   * @param sourceWodId The WOD it was copied from, or null.
   * @param standalone False for the WOD of a session block.
   * @param placed Whether the WOD is about to be saved: catalog code, competition and team checks.
   * @return The checked entity.
   */
  private Wod build(WodRequest request, Long sourceWodId, boolean standalone, boolean placed) {
    Long authorId = securityService.getCurrentUserId();

    // 1. Build Entity
    Wod wod = wodMapper.toEntity(request);
    wod.setAuthorId(authorId);
    // The family (Girls, Hero, Open...) is the admin's: catalog WODs and their copies (D200)
    if (sourceWodId == null && !securityService.isCurrentUserAdmin()) {
      wod.setCategory(null);
    }
    wod.setSourceWodId(sourceWodId);
    wod.setStandalone(standalone);
    if (placed) {
      if (wod.isPublic()) {
        checkPublisher();
      }
      assignCatalogCode(wod);
      checkCompetition(wod);
    }
    checkStructure(wod);
    if (placed) {
      checkTeam(wod);
    } else if (wod.getTeamSize() == null) {
      wod.setTeamMode(null);
    }

    // Ensure collections are initialized
    if (wod.getMovements() == null) {
      wod.setMovements(new ArrayList<>());
    }
    if (wod.getModalities() == null) {
      wod.setModalities(new HashSet<>());
    }

    // 2. Link Relations (In-Memory operation, extremely fast)
    request
        .movements()
        .forEach(
            item -> {
              final MovementResponse movementResponse =
                  movementService.getMovement(item.movementId());

              Movement movement = movementRepository.getReferenceById(item.movementId());

              WodMovement wm = wodMapper.toWodMovementEntity(item);
              applyCatalogRules(wm, movementResponse);
              wm.setWod(wod);
              wm.setMovement(movement);
              applyScaled(wm, item.scaled());
              applyLineModel(wm, item);

              wod.getMovements().add(wm);
            });
    applyModel(wod, request);
    // One modality per line: family, usual name, load (D127)
    wod.getModalities().clear();
    wod.getModalities().addAll(CatalogRules.modalities(wod.getMovements()));

    checkRecordFields(wod);
    FormatProfiles.check(wod);
    return wod;
  }

  /**
   * A team WOD never belongs to a program (virtual gym): its athletes train apart. Without a team
   * size, the WOD has no team mode either.
   *
   * @param wod The WOD about to be saved.
   * @throws InvalidWodException if a program WOD gets a team size.
   */
  private void checkTeam(Wod wod) {
    if (wod.getTeamSize() == null) {
      wod.setTeamMode(null);
      return;
    }
    if (wod.getGymId() != null && antaresClient.isProgrammingGym(wod.getGymId())) {
      throw new InvalidWodException("error.wod.team.programming");
    }
  }

  /**
   * Record fields (D50, D58): an "N RM" test is an individual For Load WOD with a single movement;
   * a percentage load refers to the 1RM unless another RM is given, and an RM without percentage
   * is dropped.
   *
   * @param wod The WOD about to be saved, with its movements.
   * @throws InvalidWodException if {@code repMax} is set on another kind of WOD.
   */
  static void checkRecordFields(Wod wod) {
    for (WodMovement line : wod.getMovements()) {
      if (line.getPercentOfRm() == null) {
        line.setRmReps(null);
      } else if (line.getRmReps() == null) {
        line.setRmReps(1);
      }
    }
    if (wod.getRepMax() != null
        && (wod.getWodType() != WodType.FOR_LOAD
            || wod.getTeamSize() != null
            || wod.getMovements().size() != 1)) {
      throw new InvalidWodException("error.wod.repmax.single");
    }
  }

  /**
   * The sub-category must belong to the WOD's format (Rounds in For Time or AMRAP, Sets in For
   * Load...).
   *
   * @param wod The WOD about to be saved.
   * @throws InvalidWodException if the sub-category does not belong to the format.
   */
  private static void checkStructure(Wod wod) {
    if (wod.getStructure() != null && !wod.getStructure().allowedIn(wod.getWodType())) {
      throw new InvalidWodException("error.wod.structure.mismatch");
    }
  }

  /**
   * A competition WOD belongs to a physical gym (its staff judges the scores; a virtual
   * programming has no competitions, Antares tells the gym type) and is never public: only the
   * gym's members may score it.
   *
   * @param wod The WOD about to be saved.
   * @throws InvalidWodException if the rule is broken.
   */
  private void checkCompetition(Wod wod) {
    if (!wod.isCompetition()) {
      return;
    }
    if (wod.getGymId() == null) {
      throw new InvalidWodException("error.wod.competition.gym.required");
    }
    if (wod.isPublic()) {
      throw new InvalidWodException("error.wod.competition.public");
    }
    if (antaresClient.isProgrammingGym(wod.getGymId())) {
      throw new InvalidWodException("error.wod.competition.programming");
    }
  }

  /**
   * Updates an existing WOD.
   *
   * <p><b>Strategy:</b>
   *
   * <ul>
   *   <li>Checks for data integrity (locks WOD if scores exist).
   *   <li>Uses "Smart Merge" to update movements in-place, preserving IDs and reducing DB churn.
   * </ul>
   *
   * @param id The ID of the WOD to update.
   * @param request The update payload.
   * @return The updated WOD details.
   * @throws WodLockedException if the WOD has linked scores.
   * @throws InvalidWodException for the WOD of a session block (edited through its session).
   */
  @Transactional
  @CacheEvict(value = CACHE_WODS, key = "#id")
  public WodResponse updateWod(Long id, WodRequest request) {
    // 1. Integrity Check: Lock WOD if scores exist
    if (scoreRepository.existsByWodId(id)) {
      throw new WodLockedException("error.wod.locked", id);
    }
    checkStandalone(id);
    balanceMaintenance.wodChanged(id);
    if (request.isPublic() || wodRepository.findById(id).map(Wod::isPublic).orElse(false)) {
      benchmarkService.invalidateAfterCommit();
    }
    return wodMapper.toResponse(update(id, request));
  }

  /**
   * The WOD of a session block is edited and deleted through its session only.
   *
   * @param id The WOD ID.
   * @throws InvalidWodException for a session WOD.
   */
  private void checkStandalone(Long id) {
    wodRepository
        .findById(id)
        .filter(w -> !w.isStandalone())
        .ifPresent(
            w -> {
              throw new InvalidWodException("error.wod.session.owned");
            });
  }

  /**
   * A public WOD is part of the verified catalog: only a platform admin publishes or unpublishes.
   *
   * @throws AccessDeniedException if the current user is not an admin (403).
   */
  private void checkPublisher() {
    if (!securityService.isCurrentUserAdmin()) {
      throw new AccessDeniedException("error.wod.publication.admin");
    }
  }

  /**
   * A public WOD stays public while others rely on it: a session of another box or user uses it, or
   * a WOD follows it from outside its owner (or is public itself, {@link #checkFollows}).
   *
   * @param wod The public WOD about to be made private.
   * @throws DataConflictException if it is used (409).
   */
  private void checkUnpublishable(Wod wod) {
    boolean used =
        sessionBlockRepository.findSessionsUsingWod(wod.getId()).stream()
                .anyMatch(s -> !sameOwner(wod, s.getGymId(), s.getAuthorId()))
            || wodRepository.findAllById(wodRepository.findIdsFollowing(wod.getId())).stream()
                .anyMatch(f -> f.isPublic() || !sameOwner(wod, f.getGymId(), f.getAuthorId()));
    if (used) {
      throw new DataConflictException("error.wod.publication.used");
    }
  }

  /** The same box, or for a personal WOD a personal resource of the same author. */
  private static boolean sameOwner(Wod wod, Long gymId, Long authorId) {
    return wod.getGymId() != null
        ? wod.getGymId().equals(gymId)
        : gymId == null && Objects.equals(wod.getAuthorId(), authorId);
  }

  /**
   * Gives a catalog WOD its stable code, once: a public WOD without gym that a platform admin
   * creates or publishes as its author (D191). An admin editing someone else's public WOD never
   * turns it into a catalog WOD. The code never changes afterwards; any other WOD has none.
   *
   * @param wod The WOD about to be saved (its author already set).
   */
  private void assignCatalogCode(Wod wod) {
    if (wod.getCode() != null
        || !wod.isPublic()
        || wod.getGymId() != null
        || !securityService.isCurrentUserAdmin()
        || !Objects.equals(wod.getAuthorId(), securityService.getCurrentUserId())) {
      return;
    }
    String base = CatalogCode.of(wod.getTitle(), "wod");
    String code = base;
    for (int n = 2; wodRepository.existsByCode(code); n++) {
      code = base + "-" + n;
    }
    wod.setCode(code);
  }

  private Wod update(Long id, WodRequest request) {
    // 2. Fetch Existing Data (with movements to allow merging)
    Wod existingWod =
        wodRepository
            .findByIdWithMovements(id)
            .orElseThrow(() -> new ResourceNotFoundException("error.wod.not.found", id));

    // 3. Update Scalar Fields (the family stays the admin's: catalog WODs, D200)
    if (request.isPublic() != existingWod.isPublic()) {
      checkPublisher();
      if (existingWod.isPublic()) {
        checkUnpublishable(existingWod);
      }
    }
    WodCategory category = existingWod.getCategory();
    wodMapper.updateEntity(request, existingWod);
    if (!securityService.isCurrentUserAdmin()) {
      existingWod.setCategory(category);
    }
    assignCatalogCode(existingWod);
    checkCompetition(existingWod);
    checkStructure(existingWod);
    checkTeam(existingWod);

    // 4. Smart Merge Movements, then the blocks, relay groups and rules (lot E)
    mergeWodMovements(existingWod, request.movements());
    applyModel(existingWod, request);
    checkRecordFields(existingWod);
    FormatProfiles.check(existingWod);

    // 5. Save & Return
    Wod savedWod = wodRepository.save(existingWod);
    log.info("Updated WOD id={}", savedWod.getId());

    return savedWod;
  }

  /**
   * Deletes a WOD definition.
   *
   * @param id The ID of the WOD to delete.
   * @throws ResourceNotFoundException if the WOD does not exist.
   */
  @Transactional
  @CacheEvict(value = CACHE_WODS, key = "#id")
  public void deleteWod(Long id) {
    if (!wodRepository.existsById(id)) {
      throw new ResourceNotFoundException("error.wod.not.found", id);
    }

    if (scoreRepository.existsByWodId(id)) {
      throw new WodLockedException("error.wod.locked", id);
    }
    checkStandalone(id);
    if (sessionBlockRepository.existsByWodId(id)) {
      throw new DataConflictException("error.wod.used.by.session", id);
    }

    if (wodRepository.findById(id).map(Wod::isPublic).orElse(false)) {
      benchmarkService.invalidateAfterCommit();
    }
    wodRepository.deleteById(id);
    log.info("Deleted WOD id={}", id);
  }

  /**
   * Retrieves reference data for workouts, including available WOD formats, categories, score
   * types, and unit group mappings.
   *
   * @return An instance of WodReferenceData containing lists of WOD types, score types, and a map
   *     of unit group types to their respective units.
   */
  public WodReferenceData getReferenceData() {
    List<String> wodTypes = Arrays.stream(WodType.values()).map(Enum::name).toList();
    Map<String, List<String>> structures = new LinkedHashMap<>();
    for (WodType type : WodType.values()) {
      structures.put(
          type.name(),
          Arrays.stream(WodStructure.values()).filter(st -> st.allowedIn(type)).map(Enum::name).toList());
    }
    List<String> categories = Arrays.stream(WodCategory.values()).map(Enum::name).toList();
    List<String> scoreTypes = Arrays.stream(ScoreType.values()).map(Enum::name).toList();

    Map<String, List<String>> unitGroups = new LinkedHashMap<>();
    for (Unit u : Unit.values()) {
      unitGroups.computeIfAbsent(u.getType().name(), k -> new ArrayList<>()).add(u.name());
    }

    return new WodReferenceData(
        wodTypes, structures, categories, scoreTypes, unitGroups, UnitEquivalence.sizes(),
        FormatProfiles.all(), securityService.isCurrentUserAdmin());
  }

  /**
   * Orchestrates the linking of Movement Entities to the WOD using a Smart Merge strategy. Matches
   * existing movements by {@code orderIndex} to update them in place.
   *
   * @param wod The parent WOD entity.
   * @param requests The list of movement requests.
   */
  private void mergeWodMovements(Wod wod, List<WodMovementRequest> requests) {
    if (requests == null || requests.isEmpty()) {
      return;
    }

    if (wod.getMovements() == null) {
      wod.setMovements(new ArrayList<>());
    }
    if (wod.getModalities() == null) {
      wod.setModalities(new HashSet<>());
    }

    // 1. Map existing items by OrderIndex for O(1) lookup
    Map<Integer, WodMovement> existingMap =
        wod.getMovements().stream()
            .collect(Collectors.toMap(WodMovement::getOrderIndex, Function.identity()));

    List<WodMovement> updatedList = new ArrayList<>();

    // 2. Process Request Items
    for (WodMovementRequest req : requests) {
      final MovementResponse movementResponse = movementService.getMovement(req.movementId());
      Movement movement = movementRepository.getReferenceById(req.movementId());

      WodMovement target;

      if (existingMap.containsKey(req.orderIndex())) {
        // Update the existing entity (Preserve ID)
        target = existingMap.get(req.orderIndex());
        updateWodMovementFields(target, req);
      } else {
        // Create a new entity
        target = wodMapper.toWodMovementEntity(req);
        target.setWod(wod);
      }

      applyCatalogRules(target, movementResponse);
      target.setMovement(movement);
      applyScaled(target, req.scaled());
      applyLineModel(target, req);
      updatedList.add(target);
    }

    // 3. Replace List
    wod.getMovements().clear();
    wod.getMovements().addAll(updatedList);

    // 4. One modality per line: family, usual name, load (D127)
    wod.getModalities().clear();
    wod.getModalities().addAll(CatalogRules.modalities(wod.getMovements()));
  }

  /**
   * Sets the line of the official Scaled version (D141), checked like any line: its variant in
   * canonical form, allowed by its movement. A version identical to the RX line is dropped. An
   * existing Scaled line is updated in place (one row per line, unique).
   *
   * @param line The RX line, with its movement.
   * @param request The Scaled line, or null (kept RX).
   */
  private void applyScaled(WodMovement line, WodScaledLineRequest request) {
    if (request == null) {
      line.setScaled(null);
      return;
    }
    WodScaledLine values = wodMapper.toWodScaledLineEntity(request);
    WodScaledLine scaled = line.getScaled();
    if (scaled == null) {
      scaled = new WodScaledLine();
    }
    scaled.setMovement(movementRepository.getReferenceById(request.movementId()));
    scaled.setEquipment(values.getEquipment() != null ? values.getEquipment() : new HashSet<>());
    scaled.setTechniques(values.getTechniques() != null ? values.getTechniques() : new HashSet<>());
    scaled.setRepsScheme(values.getRepsScheme());
    scaled.setWeight(values.getWeight());
    scaled.setWeightFemale(values.getWeightFemale());
    scaled.setWeightUnit(values.getWeightUnit());
    scaled.setDistance(values.getDistance());
    scaled.setDistanceUnit(values.getDistanceUnit());
    scaled.setCalories(values.getCalories());
    scaled.setCaloriesFemale(values.getCaloriesFemale());
    scaled.setHeight(values.getHeight());
    scaled.setHeightFemale(values.getHeightFemale());
    scaled.setHeightUnit(values.getHeightUnit());
    scaled.setDurationSeconds(values.getDurationSeconds());
    if (line.getScaled() == null) {
      line.setScaled(scaled);
    }
    // The version of the line is checked like any line, then its canonical variant kept
    WodMovement version = LineVersions.scaled(line);
    if (version != line) {
      MovementResponse movement = movementService.getMovement(request.movementId());
      // Another variant drops the quantities it cannot take: the version must then say its own
      if (!FormatProfiles.quantities(line).isEmpty()
          && FormatProfiles.quantities(version).isEmpty()) {
        throw new InvalidWodMovementException("error.wod.line.scaled.quantity", movement.name());
      }
      applyCatalogRules(version, movement);
      scaled.setEquipment(new HashSet<>(version.getEquipment()));
      scaled.setTechniques(new HashSet<>(version.getTechniques()));
    }
    if (sameAsRx(line, scaled)) {
      line.setScaled(null);
    }
  }

  /** Whether a Scaled line changes nothing of its RX line. */
  private static boolean sameAsRx(WodMovement rx, WodScaledLine s) {
    boolean sameMovement =
        s.getMovement() != null
            && rx.getMovement() != null
            && Objects.equals(s.getMovement().getId(), rx.getMovement().getId());
    return sameMovement
        && s.getEquipment().equals(rx.getEquipment())
        && s.getTechniques().equals(rx.getTechniques())
        && s.getRepsScheme() == null
        && s.getWeight() == null
        && s.getWeightFemale() == null
        && s.getDistance() == null
        && s.getCalories() == null
        && s.getCaloriesFemale() == null
        && s.getHeight() == null
        && s.getHeightFemale() == null
        && s.getDurationSeconds() == null;
  }

  /**
   * Applies the WOD model of lot E (D198): rules, blocks and relay groups (rows updated in place by
   * index: unique per WOD), then checks the whole model and the linked WOD.
   *
   * @param wod The WOD with its lines.
   * @param request The request.
   * @throws InvalidWodException if the model is inconsistent.
   */
  private void applyModel(Wod wod, WodRequest request) {
    wod.setRules(wodMapper.toRules(request.rules()));

    Map<Integer, WodBlock> blocks = new HashMap<>();
    wod.getBlocks().forEach(b -> blocks.put(b.getBlockIndex(), b));
    List<WodBlock> keptBlocks = new ArrayList<>();
    for (WodBlockDto dto : request.blocks()) {
      WodBlock block = blocks.get(dto.blockIndex());
      if (block == null || keptBlocks.contains(block)) {
        block = WodBlock.builder().wod(wod).blockIndex(dto.blockIndex()).build();
      }
      block.setRounds(dto.rounds());
      block.setTimeCapSeconds(dto.timeCapSeconds());
      block.setRestAfterSeconds(dto.restAfterSeconds());
      keptBlocks.add(block);
    }
    wod.getBlocks().retainAll(keptBlocks);
    keptBlocks.stream().filter(b -> !wod.getBlocks().contains(b)).forEach(wod.getBlocks()::add);

    Map<Integer, WodTeamGroup> groups = new HashMap<>();
    wod.getTeamGroups().forEach(g -> groups.put(g.getGroupIndex(), g));
    List<WodTeamGroup> keptGroups = new ArrayList<>();
    for (WodTeamGroupDto dto : request.teamGroups()) {
      WodTeamGroup group = groups.get(dto.groupIndex());
      if (group == null || keptGroups.contains(group)) {
        group = WodTeamGroup.builder().wod(wod).groupIndex(dto.groupIndex()).build();
      }
      group.setSize(dto.size());
      group.setMen(dto.men());
      group.setWomen(dto.women());
      keptGroups.add(group);
    }
    wod.getTeamGroups().retainAll(keptGroups);
    keptGroups.stream()
        .filter(g -> !wod.getTeamGroups().contains(g))
        .forEach(wod.getTeamGroups()::add);

    WodModelRules.normalizeAndCheck(wod);
    checkFollows(wod);
    // A line that carries the WOD's load counts as loaded (D127, D198)
    wod.getModalities().clear();
    wod.getModalities().addAll(CatalogRules.modalities(wod.getMovements()));
  }

  /**
   * A WOD follows a WOD it may see the scores of (D198, 18.2a after 18.2): a public WOD follows a
   * public WOD, a box WOD a WOD of the same box or a public WOD, a personal WOD one of its author's
   * WODs or a public WOD; never itself.
   *
   * @param wod The WOD about to be saved.
   * @throws ResourceNotFoundException if the WOD followed does not exist.
   * @throws InvalidWodException if the link is not allowed.
   */
  private void checkFollows(Wod wod) {
    Long followsId = wod.getRules().getFollowsWodId();
    if (followsId == null) {
      return;
    }
    if (followsId.equals(wod.getId())) {
      throw new InvalidWodException("error.wod.follows.not.allowed");
    }
    Wod followed =
        wodRepository
            .findById(followsId)
            .orElseThrow(() -> new ResourceNotFoundException("error.wod.not.found", followsId));
    boolean allowed;
    if (followed.isPublic()) {
      allowed = true;
    } else if (wod.isPublic()) {
      allowed = false;
    } else if (wod.getGymId() != null) {
      allowed = wod.getGymId().equals(followed.getGymId());
    } else {
      allowed = followed.getGymId() == null && Objects.equals(wod.getAuthorId(), followed.getAuthorId());
    }
    if (!allowed) {
      throw new InvalidWodException("error.wod.follows.not.allowed");
    }
  }

  /**
   * Applies the rules of a line (lot E) and its per-position values, updated in place by position
   * and field (unique per line).
   *
   * @param line The line.
   * @param request Its request.
   */
  private void applyLineModel(WodMovement line, WodMovementRequest request) {
    line.setRules(wodMapper.toLineRules(request.rules()));
    Map<String, WodMovementPositionValue> existing = new HashMap<>();
    line.getPositionValues().forEach(v -> existing.put(v.getPosition() + ":" + v.getField(), v));
    Set<WodMovementPositionValue> kept = new HashSet<>();
    for (PositionValueDto dto : request.positionValues()) {
      WodMovementPositionValue value = existing.remove(dto.position() + ":" + dto.field());
      if (value == null) {
        value =
            WodMovementPositionValue.builder()
                .wodMovement(line)
                .position(dto.position())
                .field(dto.field())
                .build();
      }
      value.setValue(dto.value());
      kept.add(value);
    }
    line.getPositionValues().retainAll(kept);
    line.getPositionValues().addAll(kept);
  }

  /** Writes a line in its canonical form and checks it against its catalog movement. */
  private void applyCatalogRules(WodMovement line, MovementResponse movement) {
    List<Set<Technique>> components =
        line.getComponentTechniques().isEmpty() || movement.components() == null
            ? List.of()
            : movement.components().stream()
                .sorted(Comparator.comparing(MovementComponentDto::componentOrder))
                .map(c -> movementService.getMovement(c.movementId()).techniques())
                .toList();
    CatalogRules.normalizeAndCheck(CatalogRules.Spec.of(movement), line, components);
    CatalogRules.checkPrescription(movement, line);
  }

  /**
   * Updates the fields of an existing WodMovement entity with values from the request DTO.
   *
   * @param target The existing WodMovement entity to update.
   * @param source The request DTO containing the new values.
   */
  private void updateWodMovementFields(WodMovement target, WodMovementRequest source) {
    // Leverage Mapper logic to create a temporary entity, then copy fields
    WodMovement temp = wodMapper.toWodMovementEntity(source);

    target.setRepsScheme(temp.getRepsScheme());
    target.setWeight(temp.getWeight());
    target.setWeightUnit(temp.getWeightUnit());
    target.setDurationSeconds(temp.getDurationSeconds());
    target.setDurationDisplayUnit(temp.getDurationDisplayUnit());
    target.setDistance(temp.getDistance());
    target.setDistanceUnit(temp.getDistanceUnit());
    target.setCalories(temp.getCalories());
    target.setCaloriesFemale(temp.getCaloriesFemale());
    target.setHeight(temp.getHeight());
    target.setHeightFemale(temp.getHeightFemale());
    target.setHeightUnit(temp.getHeightUnit());
    target.setLength(temp.getLength());
    target.setLengthUnit(temp.getLengthUnit());
    target.setWeightFemale(temp.getWeightFemale());
    target.setNotesEn(temp.getNotesEn());
    target.setNotesFr(temp.getNotesFr());
    target.setOrderIndex(temp.getOrderIndex());
    target.setSets(temp.getSets());
    target.setSegment(temp.getSegment());
    target.setComplexGroup(temp.getComplexGroup());
    target.setTeamSplit(temp.getTeamSplit());
    target.setPercentOfRm(temp.getPercentOfRm());
    target.setRmReps(temp.getRmReps());
    target.setRules(temp.getRules());

    target.getEquipment().clear();
    if (temp.getEquipment() != null) {
      target.getEquipment().addAll(temp.getEquipment());
    }

    target.getTechniques().clear();
    if (temp.getTechniques() != null) {
      target.getTechniques().addAll(temp.getTechniques());
    }

    target.getComponentTechniques().clear();
    if (temp.getComponentTechniques() != null) {
      target.getComponentTechniques().addAll(temp.getComponentTechniques());
    }
  }
}
