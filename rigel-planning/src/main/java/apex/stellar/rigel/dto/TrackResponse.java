package apex.stellar.rigel.dto;

import apex.stellar.rigel.model.enums.Discipline;
import apex.stellar.rigel.model.enums.SessionType;
import apex.stellar.rigel.model.enums.TrackColor;

/**
 * A track of a box.
 *
 * @param id Id.
 * @param gymId Box.
 * @param name Name.
 * @param sessionType Type of the sessions its classes follow.
 * @param discipline Discipline of those sessions.
 * @param color Color key.
 * @param sortOrder Display order.
 * @param capabilities What the caller may do.
 */
public record TrackResponse(
    Long id,
    Long gymId,
    String name,
    SessionType sessionType,
    Discipline discipline,
    TrackColor color,
    int sortOrder,
    Capabilities capabilities) {

  /**
   * @param canModify Update or archive it ({@code MANAGE_SCHEDULE}).
   */
  public record Capabilities(boolean canModify) {}
}
