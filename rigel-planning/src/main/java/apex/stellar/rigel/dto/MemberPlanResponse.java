package apex.stellar.rigel.dto;

import java.time.LocalDate;

/**
 * A plan given to a member (D294).
 *
 * @param id Id.
 * @param gymId Box.
 * @param userId Member.
 * @param plan The plan.
 * @param validFrom First day.
 * @param validUntil Last day included, null for no end.
 * @param capabilities What the caller may do.
 */
public record MemberPlanResponse(
    Long id,
    Long gymId,
    Long userId,
    PlanResponse plan,
    LocalDate validFrom,
    LocalDate validUntil,
    Capabilities capabilities) {

  /**
   * @param canModify Change its days or delete it ({@code MANAGE_MEMBERSHIPS}).
   */
  public record Capabilities(boolean canModify) {}
}
