package apex.stellar.rigel.client;

import apex.stellar.rigel.exception.AntaresUnavailableException;
import apex.stellar.sol.identity.GymRole;
import java.io.Serializable;
import java.time.Duration;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Client of the Antares internal API ({@code /antares/internal/**}), on the Docker network with the
 * shared {@code X-Internal-Secret}, never through Traefik. Any failure raises {@link
 * AntaresUnavailableException} (503): callers refuse, never authorize by default.
 */
@Slf4j
@Component
public class AntaresClient {

  private final RestClient restClient;

  /**
   * Builds the client with short timeouts, so that an Antares outage fails fast. The builder is
   * Spring's (instrumented): each call is a span of the request's trace and carries its {@code
   * traceparent} to Antares.
   *
   * @param builder Spring's RestClient builder (a new instance per injection point).
   * @param baseUrl Antares base URL on the internal network.
   * @param internalSecret The secret shared by the services.
   * @param timeout Connect and read timeout.
   */
  @Autowired
  public AntaresClient(
      RestClient.Builder builder,
      @Value("${application.antares.url}") String baseUrl,
      @Value("${application.security.internal-secret}") String internalSecret,
      @Value("${application.antares.timeout:3s}") Duration timeout) {
    this(builder.requestFactory(requestFactory(timeout)), baseUrl, internalSecret);
  }

  /**
   * Builds the client from a prepared builder (tests bind a mock server to it).
   *
   * @param builder The RestClient builder.
   * @param baseUrl Antares base URL.
   * @param internalSecret The shared secret.
   */
  AntaresClient(RestClient.Builder builder, String baseUrl, String internalSecret) {
    this.restClient =
        builder.baseUrl(baseUrl).defaultHeader("X-Internal-Secret", internalSecret).build();
  }

  /**
   * A gym's type and time zone (D267). Read through {@code GymFactsService}, which caches it.
   *
   * @param gymId The gym.
   * @return Its facts.
   * @throws AntaresUnavailableException without a clear answer (unknown gym included).
   */
  public GymFacts getGymFacts(Long gymId) {
    try {
      GymFacts facts =
          restClient
              .get()
              .uri("/antares/internal/gyms/{gymId}", gymId)
              .retrieve()
              .body(GymFacts.class);
      if (facts == null || facts.timeZone() == null) {
        throw new AntaresUnavailableException("Empty gym answer from Antares", null);
      }
      return facts;
    } catch (RestClientException e) {
      log.warn("Antares gym check failed (gym {})", gymId, e);
      throw new AntaresUnavailableException("Antares gym check failed", e);
    }
  }

  /**
   * A user's role in a gym, when they hold a usable membership there (staff adding a member to a
   * class, a coach chosen for a class).
   *
   * @param gymId The gym.
   * @param userId The user.
   * @return The role, or {@code null} when the user is not a usable member.
   * @throws AntaresUnavailableException without a clear answer.
   */
  public @Nullable GymRole memberRole(Long gymId, Long userId) {
    try {
      MemberCheck check =
          restClient
              .get()
              .uri("/antares/internal/gyms/{gymId}/members/{userId}", gymId, userId)
              .retrieve()
              .body(MemberCheck.class);
      if (check == null) {
        throw new AntaresUnavailableException("Empty membership answer from Antares", null);
      }
      return check.member() ? check.role() : null;
    } catch (RestClientException e) {
      log.warn("Antares membership check failed (gym {}, user {})", gymId, userId, e);
      throw new AntaresUnavailableException("Antares membership check failed", e);
    }
  }

  /**
   * The usable members of a gym (attendance list of the staff, D298).
   *
   * @param gymId The gym.
   * @return Their ids.
   * @throws AntaresUnavailableException without a clear answer.
   */
  public List<Long> memberIds(Long gymId) {
    try {
      Long[] ids =
          restClient
              .get()
              .uri("/antares/internal/gyms/{gymId}/member-ids", gymId)
              .retrieve()
              .body(Long[].class);
      if (ids == null) {
        throw new AntaresUnavailableException("Empty member list from Antares", null);
      }
      return List.of(ids);
    } catch (RestClientException e) {
      log.warn("Antares member list failed (gym {})", gymId, e);
      throw new AntaresUnavailableException("Antares member list failed", e);
    }
  }

  private static SimpleClientHttpRequestFactory requestFactory(Duration timeout) {
    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(timeout);
    factory.setReadTimeout(timeout);
    return factory;
  }

  /** Answer of {@code GET /antares/internal/gyms/{gymId}/members/{userId}}. */
  record MemberCheck(boolean member, @Nullable GymRole role) {}

  /**
   * Answer of {@code GET /antares/internal/gyms/{gymId}}.
   *
   * @param programming Whether the gym is a virtual programming (no planning in v1, D261).
   * @param timeZone Its IANA time zone.
   */
  public record GymFacts(boolean programming, String timeZone) implements Serializable {}
}
