package apex.stellar.rigel.security;

import apex.stellar.rigel.model.entities.MemberPlan;
import apex.stellar.rigel.model.entities.Plan;
import apex.stellar.rigel.model.entities.RecurringSlot;
import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.rigel.model.entities.Track;
import apex.stellar.rigel.repository.MemberPlanRepository;
import apex.stellar.rigel.repository.PlanRepository;
import apex.stellar.rigel.repository.RecurringSlotRepository;
import apex.stellar.rigel.repository.SlotRepository;
import apex.stellar.rigel.repository.TrackRepository;
import apex.stellar.sol.identity.StellarPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rights on a resource by id, evaluated on its box (D264). A resource that does not exist passes,
 * so the service answers 404 rather than 403.
 */
@Component("resourceSecurity")
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ResourceSecurity {

  private final PlanningSecurity planningSecurity;
  private final TrackRepository trackRepository;
  private final RecurringSlotRepository recurringSlotRepository;
  private final SlotRepository slotRepository;
  private final PlanRepository planRepository;
  private final MemberPlanRepository memberPlanRepository;

  /**
   * @param id A track.
   * @param principal The caller.
   * @return Whether the caller manages its box's schedule.
   */
  public boolean canManageTrack(Long id, StellarPrincipal principal) {
    return trackRepository
        .findById(id)
        .map(Track::getGymId)
        .map(gymId -> planningSecurity.canManage(gymId, principal))
        .orElse(true);
  }

  /**
   * @param id A recurring-week row.
   * @param principal The caller.
   * @return Whether the caller manages its box's schedule.
   */
  public boolean canManageRecurring(Long id, StellarPrincipal principal) {
    return recurringSlotRepository
        .findById(id)
        .map(RecurringSlot::getGymId)
        .map(gymId -> planningSecurity.canManage(gymId, principal))
        .orElse(true);
  }

  /**
   * @param id A class.
   * @param principal The caller.
   * @return Whether the caller reads its box's planning.
   */
  public boolean canReadSlot(Long id, StellarPrincipal principal) {
    return slotRepository
        .findById(id)
        .map(Slot::getGymId)
        .map(gymId -> planningSecurity.canRead(gymId, principal))
        .orElse(true);
  }

  /**
   * @param id A class.
   * @param principal The caller.
   * @return Whether the caller manages its box's schedule.
   */
  public boolean canManageSlot(Long id, StellarPrincipal principal) {
    return slotRepository
        .findById(id)
        .map(Slot::getGymId)
        .map(gymId -> planningSecurity.canManage(gymId, principal))
        .orElse(true);
  }

  /**
   * @param id A class.
   * @param principal The caller.
   * @return Whether the caller links its box's classes to sessions.
   */
  public boolean canLinkSlot(Long id, StellarPrincipal principal) {
    return slotRepository
        .findById(id)
        .map(Slot::getGymId)
        .map(gymId -> planningSecurity.canLink(gymId, principal))
        .orElse(true);
  }

  /**
   * @param id A plan.
   * @param principal The caller.
   * @return Whether they manage it ({@code MANAGE_SETTINGS} on its box).
   */
  public boolean canManagePlan(Long id, StellarPrincipal principal) {
    return planRepository
        .findById(id)
        .map(Plan::getGymId)
        .map(gymId -> planningSecurity.canManagePlans(gymId, principal))
        .orElse(true);
  }

  /**
   * @param id A plan given to a member.
   * @param principal The caller.
   * @return Whether they change it ({@code MANAGE_MEMBERSHIPS} on its box).
   */
  public boolean canGiveMemberPlan(Long id, StellarPrincipal principal) {
    return memberPlanRepository
        .findById(id)
        .map(MemberPlan::getGymId)
        .map(gymId -> planningSecurity.canGivePlans(gymId, principal))
        .orElse(true);
  }
}
