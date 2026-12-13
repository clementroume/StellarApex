package apex.stellar.sol.identity;

import java.util.List;

/**
 * Identity headers that Antares returns to Traefik's forward-auth and that Traefik copies onto each
 * request to a downstream API (Aldebaran, Rigel).
 *
 * <p>Every header is listed in Traefik's {@code authResponseHeaders} ({@code dynamic/routes.yml}),
 * which also strips client-forged values: a new header must be added there too.
 *
 * <ul>
 *   <li>{@link #USER_ID}, {@link #USER_LOCALE}, {@link #INTERNAL_SECRET}: always.
 *   <li>{@link #USER_ROLE}: the platform role ({@code ADMIN|USER}), never a gym role.
 *   <li>{@link #MEMBERSHIPS}: every usable membership, see {@link MembershipsCodec}.
 *   <li>{@link #USER_DIVISION}: {@code MEN|WOMEN}, empty when not chosen.
 *   <li>{@link #USER_BIRTH_YEAR}: the birth year, empty when not given.
 *   <li>{@link #ACTOR_ID}: the platform admin's id, only during a support session (the other
 *       headers then describe the supported user).
 * </ul>
 */
public final class IdentityHeaders {

  /** The user's id. */
  public static final String USER_ID = "X-Auth-User-Id";

  /** The platform role, {@code ADMIN} or {@code USER}. */
  public static final String USER_ROLE = "X-Auth-User-Role";

  /** The user's language. */
  public static final String USER_LOCALE = "X-Auth-User-Locale";

  /** The usable memberships, {@code gymId:ROLE:PERM+PERM} joined by {@code ,}. */
  public static final String MEMBERSHIPS = "X-Auth-Memberships";

  /** The competition division, {@code MEN|WOMEN} or empty. */
  public static final String USER_DIVISION = "X-Auth-User-Division";

  /** The birth year, or empty. */
  public static final String USER_BIRTH_YEAR = "X-Auth-User-Birth-Year";

  /** The admin acting through a support session, absent otherwise. */
  public static final String ACTOR_ID = "X-Auth-Actor-Id";

  /** The secret shared by the StellarApex services, proving that Traefik called Antares. */
  public static final String INTERNAL_SECRET = "X-Internal-Secret";

  /** The headers a downstream API accepts from the gateway (e.g. in its CORS configuration). */
  public static final List<String> FORWARDED =
      List.of(
          INTERNAL_SECRET,
          USER_ID,
          USER_ROLE,
          MEMBERSHIPS,
          USER_DIVISION,
          USER_BIRTH_YEAR,
          ACTOR_ID);

  private IdentityHeaders() {}
}
