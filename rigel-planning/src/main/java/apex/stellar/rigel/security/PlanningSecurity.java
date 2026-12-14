package apex.stellar.rigel.security;

import apex.stellar.sol.identity.GymAccess;
import apex.stellar.sol.identity.GymRole;
import apex.stellar.sol.identity.Permission;
import apex.stellar.sol.identity.StellarPrincipal;
import org.springframework.stereotype.Component;

/**
 * Rights of the planning (D264), evaluated on the box of the resource from the identity headers.
 * Used from {@code @PreAuthorize} on box ids ({@code @planningSecurity.canRead(#gymId,
 * principal)}) and by the services on loaded resources.
 */
@Component("planningSecurity")
public class PlanningSecurity {

  /**
   * @param principal The caller.
   * @return Whether the caller is a platform admin.
   */
  public boolean isAdmin(StellarPrincipal principal) {
    return principal != null && "ADMIN".equals(principal.getPlatformRole());
  }

  /**
   * Members of the box (any role) and admins read its planning.
   *
   * @param gymId The box.
   * @param principal The caller.
   * @return Whether the caller reads it.
   */
  public boolean canRead(Long gymId, StellarPrincipal principal) {
    return isAdmin(principal) || (principal != null && principal.isMemberOf(gymId));
  }

  /**
   * Staff of any role (Owner, Programmer, Coach) and admins: attendance, adding or removing a
   * member, who is booked (D282).
   *
   * @param gymId The box.
   * @param principal The caller.
   * @return Whether the caller is staff of the box.
   */
  public boolean isStaff(Long gymId, StellarPrincipal principal) {
    if (isAdmin(principal)) {
      return true;
    }
    GymAccess access = principal == null ? null : principal.getMemberships().get(gymId);
    return access != null && !GymRole.ATHLETE.name().equals(access.role());
  }

  /**
   * {@code MANAGE_SCHEDULE} (and admins): tracks, recurring week, classes, settings.
   *
   * @param gymId The box.
   * @param principal The caller.
   * @return Whether the caller manages the schedule.
   */
  public boolean canManage(Long gymId, StellarPrincipal principal) {
    return isAdmin(principal)
        || (principal != null
            && principal.hasGymPermission(gymId, Permission.MANAGE_SCHEDULE.name()));
  }

  /**
   * {@code MANAGE_SETTINGS} (and admins): the box's plans, its commercial offer (D295).
   *
   * @param gymId The box.
   * @param principal The caller.
   * @return Whether they manage the plans.
   */
  public boolean canManagePlans(Long gymId, StellarPrincipal principal) {
    return isAdmin(principal)
        || (principal != null
            && principal.hasGymPermission(gymId, Permission.MANAGE_SETTINGS.name()));
  }

  /**
   * {@code MANAGE_MEMBERSHIPS} (and admins): giving and closing the members' plans (D295).
   *
   * @param gymId The box.
   * @param principal The caller.
   * @return Whether they give plans.
   */
  public boolean canGivePlans(Long gymId, StellarPrincipal principal) {
    return isAdmin(principal)
        || (principal != null
            && principal.hasGymPermission(gymId, Permission.MANAGE_MEMBERSHIPS.name()));
  }

  /**
   * A member's plans: the member, staff of any role (D295, as who is booked) and admins.
   *
   * @param gymId The box.
   * @param userId The member.
   * @param principal The caller.
   * @return Whether they read them.
   */
  public boolean canReadMemberPlans(Long gymId, Long userId, StellarPrincipal principal) {
    return isStaff(gymId, principal)
        || (principal != null && userId.equals(principal.getId()) && principal.isMemberOf(gymId));
  }

  /**
   * {@code WOD_WRITE} (and admins): linking a class to a session by hand, since it changes who reads
   * the session's content.
   *
   * @param gymId The box.
   * @param principal The caller.
   * @return Whether the caller links classes.
   */
  public boolean canLink(Long gymId, StellarPrincipal principal) {
    return isAdmin(principal)
        || (principal != null && principal.hasGymPermission(gymId, Permission.WOD_WRITE.name()));
  }
}
