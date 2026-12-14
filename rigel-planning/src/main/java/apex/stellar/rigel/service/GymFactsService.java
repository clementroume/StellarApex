package apex.stellar.rigel.service;

import static apex.stellar.rigel.config.RedisCacheConfig.CACHE_GYM_FACTS;

import apex.stellar.rigel.client.AntaresClient;
import apex.stellar.rigel.client.AntaresClient.GymFacts;
import apex.stellar.rigel.exception.InvalidPlanningException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * A box's type and time zone, owned by Antares (D267), cached 10 minutes and emptied when Antares
 * announces a zone change. The static helpers work on the facts it returns.
 */
@Service
@RequiredArgsConstructor
public class GymFactsService {

  private final AntaresClient antaresClient;

  /**
   * @param gymId The box.
   * @return Its type and zone.
   * @throws apex.stellar.rigel.exception.AntaresUnavailableException on a cache miss while Antares
   *     cannot answer (503).
   */
  @Cacheable(cacheNames = CACHE_GYM_FACTS, key = "#gymId")
  public GymFacts factsOf(Long gymId) {
    return antaresClient.getGymFacts(gymId);
  }

  /**
   * Forgets the cached facts of a box.
   *
   * @param gymId The box.
   */
  @CacheEvict(cacheNames = CACHE_GYM_FACTS, key = "#gymId")
  public void evict(Long gymId) {
    // The annotation does the work
  }

  /**
   * Time helpers in a box's zone ("today" of the box, D267).
   *
   * @param facts Facts of {@link #factsOf}.
   * @param clock The application clock (UTC).
   * @return Today in the box's zone.
   */
  public static LocalDate today(GymFacts facts, Clock clock) {
    return LocalDate.now(clock.withZone(ZoneId.of(facts.timeZone())));
  }

  /**
   * Refuses a planning write on a virtual programming (no planning in v1, D261).
   *
   * @param facts Facts of the box.
   */
  public static void requirePhysical(GymFacts facts) {
    if (facts.programming()) {
      throw new InvalidPlanningException("error.planning.programming");
    }
  }
}
