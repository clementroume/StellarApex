package apex.stellar.rigel.dto;

import java.time.DayOfWeek;
import java.time.LocalTime;

/**
 * Attendance of one class time of the week ("the Tuesday 7:00 WOD") over the period.
 *
 * @param day Day of the week.
 * @param startTime Local start time.
 * @param trackId The track.
 * @param trackName Its name.
 * @param figures Its figures.
 */
public record SlotTimeAttendance(
    DayOfWeek day, LocalTime startTime, Long trackId, String trackName, AttendanceFigures figures) {}
