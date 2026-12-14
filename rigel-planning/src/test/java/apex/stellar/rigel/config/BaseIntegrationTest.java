package apex.stellar.rigel.config;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import apex.stellar.rigel.client.AntaresClient;
import apex.stellar.rigel.client.AntaresClient.GymFacts;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.json.JsonMapper;

/**
 * Base of the integration tests: full context on PostgreSQL, Redis and RabbitMQ (Testcontainers),
 * one context shared by every IT, tables emptied before each test. Antares is mocked; the scheduled
 * tasks are off (tests call them).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
public abstract class BaseIntegrationTest {

  @ServiceConnection
  static final PostgreSQLContainer postgres =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));

  @ServiceConnection(name = "redis")
  @SuppressWarnings("resource")
  static final GenericContainer<?> redis =
      new GenericContainer<>(DockerImageName.parse("redis:8-alpine")).withExposedPorts(6379);

  @ServiceConnection
  static final RabbitMQContainer rabbit = new RabbitMQContainer("rabbitmq:4-management-alpine");

  static {
    postgres.start();
    redis.start();
    rabbit.start();
  }

  @Autowired protected MockMvc mockMvc;
  @Autowired protected JsonMapper objectMapper;
  @Autowired protected StringRedisTemplate redisTemplate;
  @Autowired protected JdbcTemplate jdbcTemplate;

  /** Antares internal API: each test states the memberships it needs. */
  @MockitoBean protected AntaresClient antaresClient;

  @DynamicPropertySource
  static void registerCustomProperties(DynamicPropertyRegistry registry) {
    registry.add("application.security.internal-secret", () -> "test-internal-secret");
    registry.add("application.planning.tasks.enabled", () -> "false");
    registry.add("management.tracing.sampling.probability", () -> "0");
  }

  private static volatile String truncateStatement;

  /** A physical box in Paris unless a test says otherwise. */
  @BeforeEach
  void defaultGymFacts() {
    when(antaresClient.getGymFacts(any())).thenReturn(new GymFacts(false, "Europe/Paris"));
  }

  /** Every test starts from empty tables (Flyway history kept). */
  @BeforeEach
  void truncateAllTables() {
    String sql = truncateStatement;
    if (sql == null) {
      List<String> tables =
          jdbcTemplate.queryForList(
              "select tablename from pg_tables where schemaname = 'rigel'"
                  + " and tablename <> 'flyway_schema_history'",
              String.class);
      sql =
          "TRUNCATE TABLE "
              + String.join(", ", tables.stream().map(t -> "rigel." + t).toList())
              + " RESTART IDENTITY CASCADE";
      truncateStatement = sql;
    }
    jdbcTemplate.execute(sql);
  }

  @AfterEach
  void cleanUpCache() {
    redisTemplate.execute(
        (RedisConnection connection) -> {
          connection.serverCommands().flushAll();
          return null;
        });
  }

  /**
   * A request with the identity headers Traefik forwards.
   *
   * @param request The request.
   * @param userId The caller.
   * @param memberships {@code X-Auth-Memberships} ({@code gymId:ROLE:PERM+PERM}).
   * @return The request.
   */
  protected static MockHttpServletRequestBuilder as(
      MockHttpServletRequestBuilder request, long userId, String memberships) {
    return request
        .header("X-Auth-User-Id", String.valueOf(userId))
        .header("X-Auth-User-Role", "USER")
        .header("X-Auth-Memberships", memberships)
        .header("X-Internal-Secret", "test-internal-secret")
        .contentType(MediaType.APPLICATION_JSON);
  }
}
