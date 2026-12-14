package apex.stellar.rigel.dto;

import java.time.LocalDate;

/**
 * Attendance of one week of the period.
 *
 * @param monday Monday of the week.
 * @param figures Its figures.
 */
public record WeekAttendance(LocalDate monday, AttendanceFigures figures) {}
