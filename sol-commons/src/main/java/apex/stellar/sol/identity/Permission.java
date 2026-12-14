package apex.stellar.sol.identity;

/**
 * Enumeration of granular permissions that can be assigned to a user within a specific Gym context.
 *
 * <p>Granted and stored by Antares; the effective ones travel to downstream services in {@link
 * IdentityHeaders#MEMBERSHIPS}. A downstream service ignores a permission it does not use.
 */
public enum Permission {
  /** Allows creating, editing, and deleting Workouts of the Day (WODs). Used in Aldebaran. */
  WOD_WRITE,

  /** Allows verifying and validating athlete scores. Used in Aldebaran. */
  SCORE_VERIFY,

  /**
   * Allows advanced membership management (e.g., validating pending members). Typically assigned to
   * Coaches by Owners.
   */
  MANAGE_MEMBERSHIPS,
  /**
   * Allows managing gym configuration settings such as enrollment codes and auto-subscription
   * rules. Typically assigned to Owners.
   */
  MANAGE_SETTINGS,

  /**
   * Allows managing a box's planning: tracks, recurring week, classes, planning settings (D264). Used
   * in Rigel; grantable to a Coach without the gym settings.
   */
  MANAGE_SCHEDULE
}
