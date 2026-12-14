package apex.stellar.rigel.dto;

import apex.stellar.rigel.model.enums.PlanKind;
import java.util.List;

/**
 * A plan of a box (D294).
 *
 * @param id Id.
 * @param gymId Box.
 * @param name Name.
 * @param kind Unlimited, per week, per month or pack.
 * @param maxBookings Classes per period, null for unlimited.
 * @param trackIds Tracks it opens (empty = every track), sorted.
 * @param sortOrder Display order.
 * @param archived Whether it is archived (no longer given).
 * @param capabilities What the caller may do.
 */
public record PlanResponse(
    Long id,
    Long gymId,
    String name,
    PlanKind kind,
    Integer maxBookings,
    List<Long> trackIds,
    int sortOrder,
    boolean archived,
    Capabilities capabilities) {

  /**
   * @param canModify Update, archive or delete it ({@code MANAGE_SETTINGS}).
   */
  public record Capabilities(boolean canModify) {}
}
