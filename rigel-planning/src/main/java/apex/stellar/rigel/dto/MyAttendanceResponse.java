package apex.stellar.rigel.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * The caller's attendance in one box, week by week (D299): facts only, never a judgement.
 *
 * @param gymId The box.
 * @param weeks Oldest first, the current week last.
 */
public record MyAttendanceResponse(Long gymId, List<Week> weeks) {

  /**
   * One week.
   *
   * @param monday Its Monday.
   * @param booked Classes booked (held at the start, present or absent).
   * @param present Classes done.
   * @param absent Absences.
   * @param lateCancels Late cancellations.
   */
  public record Week(LocalDate monday, int booked, int present, int absent, int lateCancels) {}
}
