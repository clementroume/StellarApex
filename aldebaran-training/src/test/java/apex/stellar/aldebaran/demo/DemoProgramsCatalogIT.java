package apex.stellar.aldebaran.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import apex.stellar.aldebaran.client.AntaresClient;
import apex.stellar.aldebaran.client.AntaresClient.AthleteFacts;
import apex.stellar.aldebaran.client.AntaresClient.GymFacts;
import apex.stellar.aldebaran.repository.MovementRepository;
import apex.stellar.aldebaran.repository.SessionRepository;
import apex.stellar.aldebaran.repository.WodRepository;
import apex.stellar.aldebaran.service.SessionService;
import apex.stellar.aldebaran.service.WodService;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Seeds the demo programs through the real services against the real catalog, so that a line the
 * catalog rules refuse fails here instead of being logged and skipped at start-up. The catalog
 * migrations are private (git-ignored): the test runs only where they are present, never in CI.
 *
 * <p>Its own database: the other integration tests never load the catalog.
 */
@EnabledIf("catalogPresent")
@SpringBootTest(
    properties = {
      "spring.flyway.locations=classpath:db/migration,classpath:db/catalog",
      "application.security.internal-secret=test-internal-secret",
      "application.security.jwt.secret-key="
          + "YjQ1ZGRjYjU5YjYwNzZkMWY2MzE4YmFiY2Y4ZjgxMGE0YzY4ZmIwYmZkOTRkMjYxYmVjZGU1Y2Y3YWQyYjQzYw==",
      "management.tracing.sampling.probability=0",
      "management.otlp.metrics.export.enabled=false",
      "management.tracing.export.otlp.enabled=false",
      "management.logging.export.otlp.enabled=false"
    })
class DemoProgramsCatalogIT {

  private static final long BOX = 1L;
  private static final long PROGRAM = 2L;
  private static final long OWNER = 101L;
  private static final long PROGRAMMER = 102L;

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
    if (catalogPresent()) {
      postgres.start();
      redis.start();
      rabbit.start();
    }
  }

  @Autowired private JsonMapper objectMapper;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private SessionRepository sessionRepository;
  @Autowired private MovementRepository movementRepository;
  @Autowired private WodRepository wodRepository;
  @Autowired private WodService wodService;
  @Autowired private SessionService sessionService;
  @MockitoBean private AntaresClient antaresClient;

  static boolean catalogPresent() {
    return new ClassPathResource("db/catalog/R__11_Movements.sql").exists();
  }

  @Test
  @DisplayName("Every session, copy and fallback WOD of the demo programs passes the catalog rules")
  void shouldSeedEverySession() {
    createAntaresTables();
    when(antaresClient.getAthleteFacts(anyLong())).thenReturn(new AthleteFacts(null, null));
    when(antaresClient.getGymFacts(BOX)).thenReturn(new GymFacts(false, "Europe/Paris"));
    when(antaresClient.getGymFacts(PROGRAM)).thenReturn(new GymFacts(true, "Europe/Paris"));
    when(antaresClient.isProgrammingGym(PROGRAM)).thenReturn(true);
    DemoActor actor = new DemoActor(jdbcTemplate);
    DemoPrograms demoPrograms =
        new DemoPrograms(
            objectMapper,
            sessionRepository,
            movementRepository,
            wodRepository,
            wodService,
            sessionService,
            actor);

    for (DemoPrograms.Program program : demoPrograms.programs()) {
      boolean zeus = "ZEUS".equals(program.key());
      long gymId = zeus ? PROGRAM : BOX;
      long authorId = zeus ? PROGRAMMER : OWNER;
      int created = demoPrograms.seed(program, gymId, authorId, LocalDate.now());
      assertEquals(
          program.node().get("sessions").size(),
          created,
          program.key() + ": a session was skipped, see the warnings above");
      for (JsonNode copy : program.node().get("copies")) {
        String title = copy.get("wod").get("title").asString();
        assertEquals(
            1,
            wodRepository.findAll().stream()
                .filter(w -> Long.valueOf(gymId).equals(w.getGymId()) && title.equals(w.getTitle()))
                .count(),
            program.key() + ": copy of " + title + " was skipped");
      }
      createFallbacks(demoPrograms, program, gymId, authorId, actor);
    }
  }

  /** The WODs used only where the catalog lacks a benchmark, which seeding never writes here. */
  private void createFallbacks(
      DemoPrograms demoPrograms,
      DemoPrograms.Program program,
      long gymId,
      long authorId,
      DemoActor actor) {
    Map<String, Long> movementIds = new HashMap<>();
    movementRepository.findAll().forEach(m -> movementIds.put(m.getName(), m.getId()));
    for (JsonNode session : program.node().get("sessions")) {
      for (JsonNode block : session.get("blocks")) {
        if (block.has("fallback")) {
          // The flag is the block's, as in the seeder
          boolean competition = block.path("competition").asBoolean(false);
          actor.run(
              authorId,
              () ->
                  wodService.createWod(
                      demoPrograms.wodRequest(
                          block.get("fallback"), gymId, competition, movementIds)));
        }
      }
    }
  }

  /** The few Antares columns {@link DemoActor} reads to build an identity. */
  private void createAntaresTables() {
    jdbcTemplate.execute("CREATE SCHEMA antares");
    jdbcTemplate.execute(
        "CREATE TABLE antares.users (id bigint, platform_role text, division text, birth_year int)");
    jdbcTemplate.execute("CREATE TABLE antares.gyms (id bigint, status text)");
    jdbcTemplate.execute(
        "CREATE TABLE antares.memberships"
            + " (id bigint, user_id bigint, gym_id bigint, gym_role text, status text)");
    jdbcTemplate.update(
        "INSERT INTO antares.users (id, platform_role) VALUES (?, 'USER'), (?, 'USER')",
        OWNER,
        PROGRAMMER);
    jdbcTemplate.update(
        "INSERT INTO antares.gyms VALUES (?, 'ACTIVE'), (?, 'ACTIVE')", BOX, PROGRAM);
    jdbcTemplate.update(
        "INSERT INTO antares.memberships VALUES (1, ?, ?, 'OWNER', 'ACTIVE'),"
            + " (2, ?, ?, 'PROGRAMMER', 'ACTIVE')",
        OWNER,
        BOX,
        PROGRAMMER,
        PROGRAM);
  }
}
