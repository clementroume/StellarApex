package apex.stellar.aldebaran.security;

import apex.stellar.aldebaran.model.enums.Division;
import apex.stellar.sol.identity.GymAccess;
import apex.stellar.sol.identity.StellarPrincipal;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The authenticated user within Aldebaran: the shared {@link StellarPrincipal} (id, platform role,
 * memberships, support-session actor) plus the athlete facts Aldebaran copies on the scores the
 * user logs (division and birth year).
 */
public class AldebaranUserPrincipal extends StellarPrincipal {

  /**
   * The user's competition division ({@code X-Auth-User-Division}), or {@code null} when not chosen.
   * Copied on each score the user logs for themselves.
   */
  private final @Nullable Division division;

  /**
   * The user's birth year ({@code X-Auth-User-Birth-Year}), or {@code null} when not given. Only used
   * to derive the age group copied on the user's own scores (D55); never stored.
   */
  private final @Nullable Integer birthYear;

  /**
   * Creates the principal.
   *
   * @param id The user's id.
   * @param platformRole The platform role (ADMIN or USER).
   * @param memberships Usable memberships keyed by gym id; null means none.
   * @param division The division, or null.
   * @param birthYear The birth year, or null.
   * @param actorId The admin acting through a support session, or null.
   */
  public AldebaranUserPrincipal(
      Long id,
      String platformRole,
      @Nullable Map<Long, GymAccess> memberships,
      @Nullable Division division,
      @Nullable Integer birthYear,
      @Nullable Long actorId) {
    super(id, platformRole, memberships, actorId);
    this.division = division;
    this.birthYear = birthYear;
  }

  /**
   * Starts a principal.
   *
   * @return An empty builder.
   */
  public static Builder builder() {
    return new Builder();
  }

  /**
   * Returns the division.
   *
   * @return The division, or null when not chosen.
   */
  public @Nullable Division getDivision() {
    return division;
  }

  /**
   * Returns the birth year.
   *
   * @return The birth year, or null when not given.
   */
  public @Nullable Integer getBirthYear() {
    return birthYear;
  }

  /** Builder of {@link AldebaranUserPrincipal} (security filter, demo actors, tests). */
  public static final class Builder {

    private Long id;
    private String platformRole;
    private Map<Long, GymAccess> memberships = Map.of();
    private Division division;
    private Integer birthYear;
    private Long actorId;

    private Builder() {}

    /**
     * Sets the user id.
     *
     * @param id The user id.
     * @return This builder.
     */
    public Builder id(Long id) {
      this.id = id;
      return this;
    }

    /**
     * Sets the platform role.
     *
     * @param platformRole ADMIN or USER.
     * @return This builder.
     */
    public Builder platformRole(String platformRole) {
      this.platformRole = platformRole;
      return this;
    }

    /**
     * Sets the memberships.
     *
     * @param memberships Usable memberships keyed by gym id.
     * @return This builder.
     */
    public Builder memberships(Map<Long, GymAccess> memberships) {
      this.memberships = memberships;
      return this;
    }

    /**
     * Sets the division.
     *
     * @param division The division, or null.
     * @return This builder.
     */
    public Builder division(Division division) {
      this.division = division;
      return this;
    }

    /**
     * Sets the birth year.
     *
     * @param birthYear The birth year, or null.
     * @return This builder.
     */
    public Builder birthYear(Integer birthYear) {
      this.birthYear = birthYear;
      return this;
    }

    /**
     * Sets the support-session actor.
     *
     * @param actorId The admin id, or null.
     * @return This builder.
     */
    public Builder actorId(Long actorId) {
      this.actorId = actorId;
      return this;
    }

    /**
     * Builds the principal.
     *
     * @return The principal.
     */
    public AldebaranUserPrincipal build() {
      return new AldebaranUserPrincipal(
          id, platformRole, memberships, division, birthYear, actorId);
    }
  }
}
