package apex.stellar.sol.identity;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * The authenticated user of a downstream API, built from the identity headers Traefik forwards
 * after Antares' forward-auth (see {@link ForwardedAuthFilter}).
 *
 * <p>The platform role (ADMIN/USER) is kept apart from the per-gym memberships: rights are
 * evaluated on the gym owning each resource, never on a single "current" gym. A service extends
 * this class when it needs more of the headers (e.g. Aldebaran's division and birth year).
 */
public class StellarPrincipal implements UserDetails {

  private final Long id;
  private final String platformRole;
  private final Map<Long, GymAccess> memberships;
  private final @Nullable Long actorId;

  /**
   * Creates the principal.
   *
   * @param id The user's id.
   * @param platformRole The platform role (ADMIN or USER).
   * @param memberships Usable memberships keyed by gym id; null means none.
   * @param actorId The admin acting through a support session, or null.
   */
  public StellarPrincipal(
      Long id,
      String platformRole,
      @Nullable Map<Long, GymAccess> memberships,
      @Nullable Long actorId) {
    this.id = id;
    this.platformRole = platformRole;
    this.memberships = memberships == null ? Map.of() : memberships;
    this.actorId = actorId;
  }

  /**
   * Returns the user's id.
   *
   * @return The unique identifier of the user (subject).
   */
  public Long getId() {
    return id;
  }

  /**
   * Returns the platform role.
   *
   * @return ADMIN or USER, independent of any gym.
   */
  public String getPlatformRole() {
    return platformRole;
  }

  /**
   * Returns the usable memberships.
   *
   * @return The memberships keyed by gym id (never null).
   */
  public Map<Long, GymAccess> getMemberships() {
    return memberships;
  }

  /**
   * Returns the support-session actor.
   *
   * @return The platform admin acting as this user through an audited support session, or {@code
   *     null} for a normal request. Rights stay those of the user.
   */
  public @Nullable Long getActorId() {
    return actorId;
  }

  /**
   * Returns every gym the user can read from.
   *
   * @return The member gym IDs (never null).
   */
  public Set<Long> getMemberGymIds() {
    return memberships.keySet();
  }

  /**
   * Checks if the user is a member of the given gym.
   *
   * @param gymId The gym owning the resource.
   * @return true if the user holds a usable membership in that gym.
   */
  public boolean isMemberOf(Long gymId) {
    return gymId != null && memberships.containsKey(gymId);
  }

  /**
   * Checks if the user holds a permission in the given gym.
   *
   * @param gymId The gym owning the resource.
   * @param permission The permission to verify (e.g., "WOD_WRITE").
   * @return true if the user's membership in that gym grants the permission.
   */
  public boolean hasGymPermission(Long gymId, String permission) {
    if (gymId == null) {
      return false;
    }
    GymAccess access = memberships.get(gymId);
    return access != null && access.hasPermission(permission);
  }

  /**
   * Returns the authorities granted to the user, derived from the platform role only (so that
   * {@code hasRole('ADMIN')} never depends on the gym context), with the {@code ROLE_} prefix.
   */
  @Override
  public @NonNull Collection<? extends GrantedAuthority> getAuthorities() {
    if (platformRole == null) {
      return List.of();
    }
    // Defensive check: avoid double prefixing if upstream changes
    String authority = platformRole.startsWith("ROLE_") ? platformRole : "ROLE_" + platformRole;
    return List.of(new SimpleGrantedAuthority(authority));
  }

  /**
   * Returns no password: authentication is done by Antares before the request gets here.
   *
   * @return null.
   */
  @Override
  public @Nullable String getPassword() {
    return null;
  }

  /**
   * Returns the user id as text: the id is the principal's unique identifier.
   *
   * @return The user id, empty when unknown. Never null.
   */
  @Override
  public @NonNull String getUsername() {
    return id != null ? String.valueOf(id) : "";
  }

  @Override
  public String toString() {
    return getClass().getSimpleName()
        + "{id="
        + id
        + ", platformRole="
        + platformRole
        + ", memberships="
        + memberships
        + ", actorId="
        + actorId
        + "}";
  }
}
