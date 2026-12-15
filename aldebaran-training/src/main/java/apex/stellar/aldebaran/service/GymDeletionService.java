package apex.stellar.aldebaran.service;

import static apex.stellar.aldebaran.config.RedisCacheConfig.CACHE_WODS;

import apex.stellar.aldebaran.repository.BalanceWeekRepository;
import apex.stellar.aldebaran.repository.GymSessionSettingsRepository;
import apex.stellar.aldebaran.repository.MovementRecordRepository;
import apex.stellar.aldebaran.repository.ScoreRepository;
import apex.stellar.aldebaran.repository.ScoreTeamRepository;
import apex.stellar.aldebaran.repository.SessionBlockRepository;
import apex.stellar.aldebaran.repository.SessionRepository;
import apex.stellar.aldebaran.repository.WodRepository;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * A gym was deleted in Antares (D315): what belonged to it goes. Its sessions (blocks, journals),
 * its WODs (lines, scores and teams by cascade) and its session settings are deleted; blocks
 * elsewhere borrowing one of its WODs go with the WOD; scores done in it on a surviving WOD (public,
 * personal) stay without a gym, and so do their teams; the athletes' records are rebuilt and their weekly balance marked to
 * rebuild. Copies of its WODs elsewhere stay ({@code source_wod_id} set to null by the database).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GymDeletionService {

  private final WodRepository wodRepository;
  private final SessionRepository sessionRepository;
  private final SessionBlockRepository blockRepository;
  private final ScoreRepository scoreRepository;
  private final ScoreTeamRepository scoreTeamRepository;
  private final GymSessionSettingsRepository settingsRepository;
  private final MovementRecordRepository recordRepository;
  private final BalanceWeekRepository weekRepository;
  private final MovementRecordService recordService;
  private final GymFactsService gymFactsService;
  private final CacheManager cacheManager;

  /**
   * Deletes a gym's training data, in the order the foreign keys allow (scores detached from
   * journals and blocks, sessions, borrowing blocks, WODs).
   *
   * @param gymId The deleted gym.
   */
  @Transactional
  public void gymDeleted(Long gymId) {
    List<Long> wodIds = wodRepository.findIdsOfGym(gymId);
    Set<Long> athletes = new LinkedHashSet<>(scoreRepository.findUserIdsTouchedByGym(gymId));
    // Records to rebuild: every movement of the athletes who scored on the gym's WODs, read before
    // the deletion cascades on the records built from those scores
    Map<Long, List<Long>> records = new LinkedHashMap<>();
    for (Long userId : scoreRepository.findUserIdsScoredOnWodsOfGym(gymId)) {
      records.put(userId, recordRepository.findMovementIdsOf(userId));
    }

    scoreRepository.detachFromSessionsOfGym(gymId);
    int sessions = sessionRepository.deleteAllOfGym(gymId);
    blockRepository.deleteBorrowingWodsOfGym(gymId);
    int wods = wodRepository.deleteAllOfGym(gymId);
    scoreRepository.clearGym(gymId);
    scoreTeamRepository.clearGym(gymId);
    settingsRepository.deleteAllOfGym(gymId);

    records.forEach((userId, movements) -> movements.forEach(m -> recordService.rebuild(userId, m)));
    if (!athletes.isEmpty()) {
      weekRepository.markAllStaleOf(athletes);
    }
    // After the commit: a read in between would cache a WOD again
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            Cache cache = cacheManager.getCache(CACHE_WODS);
            if (cache != null) {
              wodIds.forEach(cache::evict);
            }
            gymFactsService.evict(gymId);
          }
        });
    log.info("Training data of deleted gym {} removed: {} sessions, {} WODs", gymId, sessions, wods);
  }
}
