package apex.stellar.rigel.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Attendance of a box over a period (staff of any role, D298), computed when read from the past
 * classes.
 *
 * @param from First day.
 * @param to Last day.
 * @param totals The whole period.
 * @param tracks Per track.
 * @param slotTimes Per class time of the week, latest-filled first is up to Sirius.
 * @param weeks Per week, oldest first.
 */
public record AttendanceStatsResponse(
    LocalDate from,
    LocalDate to,
    AttendanceFigures totals,
    List<TrackAttendance> tracks,
    List<SlotTimeAttendance> slotTimes,
    List<WeekAttendance> weeks) {}
