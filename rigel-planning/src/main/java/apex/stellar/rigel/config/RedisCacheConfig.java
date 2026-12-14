package apex.stellar.rigel.config;

import apex.stellar.rigel.client.AntaresClient.GymFacts;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import tools.jackson.databind.ObjectMapper;

/**
 * Redis cache of Rigel: only the gym facts read from Antares (type and time zone, D267), in its own
 * key space of the Redis shared with the other services ("rigel:gym-facts::12").
 */
@Configuration
public class RedisCacheConfig {

  /** Cache of a gym's type and time zone, emptied on {@code antares.gym.zone-changed}. */
  public static final String CACHE_GYM_FACTS = "gym-facts";

  /**
   * The cache manager.
   *
   * @param connectionFactory The Redis connection.
   * @param objectMapper The JSON mapper.
   * @param ttl Time to live of the gym facts.
   * @param keyPrefix Key space of the service.
   * @return The manager.
   */
  @Bean
  public RedisCacheManager cacheManager(
      RedisConnectionFactory connectionFactory,
      ObjectMapper objectMapper,
      @Value("${application.cache.gym-facts-ttl:10m}") Duration ttl,
      @Value("${application.cache.key-prefix:rigel}") String keyPrefix) {
    RedisCacheConfiguration base =
        RedisCacheConfiguration.defaultCacheConfig()
            .entryTtl(ttl)
            .disableCachingNullValues()
            .serializeKeysWith(SerializationPair.fromSerializer(new StringRedisSerializer()))
            .prefixCacheNameWith(keyPrefix + ":");
    RedisCacheConfiguration gymFacts =
        base.serializeValuesWith(
            SerializationPair.fromSerializer(
                new JacksonJsonRedisSerializer<>(objectMapper, GymFacts.class)));
    return RedisCacheManager.builder(connectionFactory)
        .cacheDefaults(base)
        .withInitialCacheConfigurations(Map.of(CACHE_GYM_FACTS, gymFacts))
        .build();
  }
}
