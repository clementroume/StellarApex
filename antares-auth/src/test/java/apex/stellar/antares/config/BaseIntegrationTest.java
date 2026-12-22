package apex.stellar.antares.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import apex.stellar.antares.dto.AuthenticationRequest;
import apex.stellar.antares.dto.RegisterRequest;
import apex.stellar.antares.model.PlatformRole;
import apex.stellar.antares.model.User;
import apex.stellar.antares.repository.jpa.UserRepository;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.servlet.http.Cookie;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.support.WebTestUtils;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class BaseIntegrationTest {

  @ServiceConnection
  static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:19-alpine");

  @ServiceConnection(name = "redis")
  @SuppressWarnings("resource")
  static final GenericContainer<?> redis =
      new GenericContainer<>("redis:8-alpine").withExposedPorts(6379);

  /** Events between services (sol-commons outbox relayed to RabbitMQ). */
  @ServiceConnection
  static final RabbitMQContainer rabbit = new RabbitMQContainer("rabbitmq:4-management-alpine");

  static {
    postgres.start();
    redis.start();
    rabbit.start();
  }

  @Autowired protected StringRedisTemplate redisTemplate;
  @Autowired protected MockMvc mockMvc;
  @Autowired protected JsonMapper jsonMapper;
  @Autowired protected UserRepository userRepository;
  @Autowired protected PasswordEncoder passwordEncoder;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private WebApplicationContext webApplicationContext;

  /** The application's real CSRF repository, captured before any test swaps it. */
  private static volatile CsrfTokenRepository realCsrfRepository;

  /** No SMTP server in tests: sent messages can be captured from this mock. */
  @MockitoBean protected JavaMailSender mailSender;

  @DynamicPropertySource
  static void registerCustomProperties(DynamicPropertyRegistry registry) {
    registry.add(
        "ANTARES_JWT_SECRET",
        () ->
            "YjQ1ZGRjYjU5YjYwNzZkMWY2MzE4YmFiY2Y4ZjgxMGE0YzY4ZmIwYmZkOTRkMjYxYmVjZGU1Y2Y3YWQyYjQzYw==");
    registry.add("application.admin.default-firstname", () -> "Test");
    registry.add("application.admin.default-lastname", () -> "Admin");
    registry.add("application.admin.default-email", () -> "admin.test@antares.com");
    registry.add("application.admin.default-password", () -> "testPassword123!");
    registry.add("application.security.jwt.issuer", () -> "antares-test-issuer");
    registry.add("application.security.jwt.audience", () -> "antares-test-audience");
    registry.add("application.security.jwt.cookie.domain", () -> "antares-domain");
    // BCrypt at cost 4 (minimum): hashing dominates the run time at the production cost
    registry.add("application.security.password.bcrypt-strength", () -> "4");
    registry.add("application.security.internal-secret", () -> "test-internal-secret");
    // Every test request comes from the same IP: registration throttling is tested on its own
    registry.add("application.security.registration.max-per-ip", () -> "1000");

    registry.add("management.tracing.sampling.probability", () -> "0");
    registry.add("management.otlp.metrics.export.enabled", () -> "false");
    registry.add("management.tracing.export.otlp.enabled", () -> "false");
    registry.add("management.logging.export.otlp.enabled", () -> "false");
  }

  private static volatile String truncateStatement;

  /**
   * Every test starts from empty tables (Flyway history kept), so that the classes sharing one
   * database and one Spring context never depend on each other's leftovers or on execution order.
   */
  @BeforeEach
  void truncateAllTables() {
    String sql = truncateStatement;
    if (sql == null) {
      List<String> tables =
          jdbcTemplate.queryForList(
              "select tablename from pg_tables where schemaname = 'antares'"
                  + " and tablename <> 'flyway_schema_history'",
              String.class);
      sql =
          "TRUNCATE TABLE "
              + String.join(", ", tables.stream().map(t -> "antares." + t).toList())
              + " RESTART IDENTITY CASCADE";
      truncateStatement = sql;
    }
    jdbcTemplate.execute(sql);
  }

  /**
   * {@code csrf()} (spring-security-test) replaces the repository of the shared CSRF filter for good,
   * so the {@code XSRF-TOKEN} cookie would vanish for every class running after it. Put the real
   * one back before each test, to keep tests independent of their execution order.
   */
  @BeforeEach
  void restoreRealCsrfRepository() {
    MockHttpServletRequest request = new MockHttpServletRequest(webApplicationContext.getServletContext());
    CsrfTokenRepository current = WebTestUtils.getCsrfTokenRepository(request);
    if (current instanceof CookieCsrfTokenRepository) {
      realCsrfRepository = current;
    } else if (realCsrfRepository != null) {
      WebTestUtils.setCsrfTokenRepository(request, realCsrfRepository);
    }
  }

  @BeforeEach
  void mailSenderBuildsRealMessages() {
    Mockito.when(mailSender.createMimeMessage())
        .thenAnswer(invocation -> new MimeMessage((Session) null));
  }

  @AfterEach
  void cleanRedis() {
    redisTemplate.execute(
        (RedisConnection connection) -> {
          connection.serverCommands().flushAll();
          return null;
        });
  }

  /**
   * Registers an account and marks its address verified, as if the mailed link had been opened
   * (test accounts join gyms). Use {@link #registerUnverified} to keep it unverified.
   */
  protected void register(String email, String password) throws Exception {
    registerUnverified(email, password);
    User user = userRepository.findByEmail(email).orElseThrow();
    user.setEmailVerified(true);
    userRepository.save(user);
  }

  /** Registers an account through the API, leaving its address unverified. */
  protected void registerUnverified(String email, String password) throws Exception {
    RegisterRequest registerRequest = new RegisterRequest("Test", "User", email, password);
    mockMvc
        .perform(
            post("/antares/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(registerRequest)))
        .andExpect(status().isCreated());
  }

  protected Cookie[] login(String email, String password) throws Exception {
    AuthenticationRequest loginRequest = new AuthenticationRequest(email, password);
    MvcResult result =
        mockMvc
            .perform(
                post("/antares/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(jsonMapper.writeValueAsString(loginRequest)))
            .andExpect(status().isOk())
            .andReturn();
    // As a browser would: a cookie cleared by the response is not sent back
    return Arrays.stream(result.getResponse().getCookies())
        .filter(c -> c.getMaxAge() != 0)
        .toArray(Cookie[]::new);
  }

  protected Cookie[] registerAndLogin(String email, String password) throws Exception {
    register(email, password);
    return login(email, password);
  }

  protected User createAdmin(String email, String password) {
    return userRepository.save(
        User.builder()
            .firstName("Admin")
            .lastName("User")
            .email(email)
            .password(passwordEncoder.encode(password))
            .platformRole(PlatformRole.ADMIN)
            .emailVerified(true)
            .build());
  }

  protected String getXsrfToken(Cookie[] cookies) {
    return Arrays.stream(cookies)
        .filter(c -> "XSRF-TOKEN".equals(c.getName()))
        .map(Cookie::getValue)
        .findFirst()
        .orElseThrow(() -> new AssertionError("XSRF-TOKEN cookie not found"));
  }
}
