package apex.stellar.antares.service;

import apex.stellar.antares.model.Membership;
import apex.stellar.antares.model.User;
import apex.stellar.antares.repository.jpa.UserRepository;
import apex.stellar.sol.identity.IdentityHeaders;
import apex.stellar.sol.identity.MembershipsCodec;
import java.util.Comparator;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves the identity forwarded by Traefik to downstream APIs (Aldebaran) after a successful
 * forward-auth check on {@code /antares/auth/verify/api}.
 *
 * <p><b>Header contract</b> ({@link IdentityHeaders}; every {@code X-Auth-*} header is listed in
 * Traefik's {@code authResponseHeaders}, so client-forged values are always stripped):
 *
 * <ul>
 *   <li>{@code X-Auth-User-Id}, {@code X-Auth-User-Locale}, {@code X-Internal-Secret}: always.
 *   <li>{@code X-Auth-User-Role}: the platform role ({@code ADMIN|USER}), never a gym role.
 *   <li>{@code X-Auth-Memberships}: every usable membership (see {@link Membership#isUsable()}),
 *       always sent, formatted by {@link MembershipsCodec} (e.g. {@code
 *       12:COACH:WOD_WRITE+SCORE_VERIFY,15:ATHLETE:}); empty when there are none. Permissions are
 *       the effective ones (see {@link Membership#effectivePermissions()}).
 *   <li>{@code X-Auth-User-Division}: the competition division ({@code MEN|WOMEN}), always sent,
 *       empty when not chosen; Aldebaran copies it on the scores the user logs.
 *   <li>{@code X-Auth-User-Birth-Year}: the birth year, always sent, empty when not given;
 *       Aldebaran only derives the age group copied on a score from it, never stores it.
 *   <li>{@code X-Auth-Actor-Id}: the platform admin's id, only during a support session. The other
 *       headers then describe the supported (target) user, resolved upstream by the JWT filter.
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class GatewayIdentityService {

  private final UserRepository userRepository;
  private final String internalSecret;

  /**
   * Creates the service.
   *
   * @param userRepository used to reload the user with its memberships.
   * @param internalSecret shared secret proving to downstream services that Traefik called Antares.
   */
  public GatewayIdentityService(
      UserRepository userRepository,
      @Value("${application.security.internal-secret}") String internalSecret) {
    this.userRepository = userRepository;
    this.internalSecret = internalSecret;
  }

  /**
   * Builds the forward-auth response for an authenticated identity.
   *
   * @param principal the request identity (the target user during a support session).
   * @param actorId the admin acting through a support session, or {@code null} otherwise.
   * @return 200 with identity headers.
   */
  public ResponseEntity<Void> verify(User principal, @Nullable Long actorId) {
    User user = userRepository.findById(principal.getId()).orElse(principal);

    String memberships =
        MembershipsCodec.join(
            user.getMemberships().stream()
                .filter(Membership::isUsable)
                .sorted(Comparator.comparing(Membership::getGymId))
                .map(
                    m ->
                        MembershipsCodec.formatEntry(
                            m.getGymId(), m.getGymRole(), m.effectivePermissions()))
                .toList());

    ResponseEntity.BodyBuilder response =
        ResponseEntity.ok()
            .header(IdentityHeaders.USER_ID, String.valueOf(user.getId()))
            .header(IdentityHeaders.USER_ROLE, user.getPlatformRole().name())
            .header(IdentityHeaders.USER_LOCALE, user.getLocale())
            .header(IdentityHeaders.MEMBERSHIPS, memberships)
            .header(
                IdentityHeaders.USER_DIVISION,
                user.getDivision() == null ? "" : user.getDivision().name())
            .header(
                IdentityHeaders.USER_BIRTH_YEAR,
                user.getBirthYear() == null ? "" : String.valueOf(user.getBirthYear()))
            .header(IdentityHeaders.INTERNAL_SECRET, internalSecret);
    if (actorId != null) {
      response.header(IdentityHeaders.ACTOR_ID, String.valueOf(actorId));
    }
    return response.build();
  }
}
