package apex.stellar.aldebaran.service;

import static apex.stellar.aldebaran.config.RedisCacheConfig.CACHE_GYM_FACTS;

import apex.stellar.aldebaran.client.AntaresClient;
import apex.stellar.aldebaran.client.AntaresClient.GymFacts;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * A gym's type and time zone, owned by Antares (D267), kept in the Redis cache for 10 minutes and
 * emptied when Antares announces a time zone change ({@code antares.gym.zone-changed}).
 */
@Service
@RequiredArgsConstructor
public class GymFactsService {

  private final AntaresClient antaresClient;

  /**
   * The facts of a gym.
   *
   * @param gymId The gym.
   * @return Its type and time zone.
   * @throws apex.stellar.aldebaran.exception.AntaresUnavailableException on a cache miss while
   *     Antares cannot answer (503).
   */
  @Cacheable(cacheNames = CACHE_GYM_FACTS, key = "#gymId")
  public GymFacts factsOf(Long gymId) {
    return antaresClient.getGymFacts(gymId);
  }

  /**
   * Forgets the cached facts of a gym.
   *
   * @param gymId The gym.
   */
  @CacheEvict(cacheNames = CACHE_GYM_FACTS, key = "#gymId")
  public void evict(Long gymId) {
    // The annotation does the work
  }
}
