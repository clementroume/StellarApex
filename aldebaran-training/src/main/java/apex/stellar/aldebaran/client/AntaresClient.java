package apex.stellar.aldebaran.client;

import java.io.Serializable;

import apex.stellar.aldebaran.exception.AntaresUnavailableException;
import apex.stellar.aldebaran.model.enums.Division;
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
 * Client of the Antares internal API ({@code /antares/internal/**}), reached on the Docker network
 * with the shared {@code X-Internal-Secret}, never through Traefik.
 *
 * <p>Aldebaran only knows the caller's memberships (forward-auth headers). This client answers what
 * it cannot know, such as whether another user belongs to a gym. Any failure (timeout, error
 * status, empty answer) raises {@link AntaresUnavailableException}: callers must refuse, never
 * authorize by default.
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
   * @param internalSecret The secret shared by the StellarApex services.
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
   * Asks Antares whether a user holds a usable membership in a gym.
   *
   * @param gymId The gym.
   * @param userId The user.
   * @return {@code true} if the user is a usable member of the gym.
   * @throws AntaresUnavailableException if Antares does not give a clear answer.
   */
  public boolean isGymMember(Long gymId, Long userId) {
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
      return check.member();
    } catch (RestClientException e) {
      log.warn("Antares membership check failed (gym {}, user {})", gymId, userId, e);
      throw new AntaresUnavailableException("Antares membership check failed", e);
    }
  }

  /**
   * Asks Antares whether a gym is a virtual programming (no competition, no WOD copies there).
   *
   * @param gymId The gym.
   * @return {@code true} for a virtual programming.
   * @throws AntaresUnavailableException if Antares does not give a clear answer (unknown gym
   *     included).
   */
  public boolean isProgrammingGym(Long gymId) {
    return getGymFacts(gymId).programming();
  }

  /**
   * Asks Antares for a gym's type and time zone (D267). Read through {@code GymFactsService}, which
   * caches the answer.
   *
   * @param gymId The gym.
   * @return Whether it is a virtual programming, and its IANA time zone.
   * @throws AntaresUnavailableException if Antares does not give a clear answer (unknown gym
   *     included).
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
   * Asks Antares for a user's competition division, e.g. for a teammate of a team score.
   *
   * @param userId The user.
   * @return The division, or {@code null} when the user has not chosen one.
   * @throws AntaresUnavailableException if Antares does not give a clear answer (unknown user
   *     included).
   */
  public @Nullable Division getUserDivision(Long userId) {
    return getAthleteFacts(userId).division();
  }

  /**
   * Asks Antares for the facts a score needs about its athlete (division and birth year), e.g. for
   * a score staff log for an athlete: the score takes the athlete's, never the judge's.
   *
   * @param userId The user.
   * @return The division and birth year, each null when not given.
   * @throws AntaresUnavailableException if Antares does not give a clear answer (unknown user
   *     included).
   */
  public AthleteFacts getAthleteFacts(Long userId) {
    try {
      UserDivision answer =
          restClient
              .get()
              .uri("/antares/internal/users/{userId}/division", userId)
              .retrieve()
              .body(UserDivision.class);
      if (answer == null) {
        throw new AntaresUnavailableException("Empty division answer from Antares", null);
      }
      return new AthleteFacts(Division.parse(answer.division()), answer.birthYear());
    } catch (RestClientException e) {
      log.warn("Antares division lookup failed (user {})", userId, e);
      throw new AntaresUnavailableException("Antares division lookup failed", e);
    }
  }

  /**
   * Asks Antares for the usable members of a gym (records board of a box).
   *
   * @param gymId The gym.
   * @return The user IDs (empty for an unknown gym).
   * @throws AntaresUnavailableException if Antares does not give a clear answer.
   */
  public List<Long> getGymMemberIds(Long gymId) {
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
  record MemberCheck(boolean member) {}

  /**
   * Answer of {@code GET /antares/internal/gyms/{gymId}}: what Aldebaran needs about a gym.
   *
   * @param programming Whether the gym is a virtual programming.
   * @param timeZone Its IANA time zone.
   */
  public record GymFacts(boolean programming, String timeZone) implements Serializable {}

  /** Answer of {@code GET /antares/internal/users/{userId}/division}. */
  record UserDivision(@Nullable String division, @Nullable Integer birthYear) {}

  /**
   * What a score needs about its athlete.
   *
   * @param division The competition division, or null.
   * @param birthYear The birth year, or null (never stored: only the age group derived from it).
   */
  public record AthleteFacts(@Nullable Division division, @Nullable Integer birthYear) {}
}
