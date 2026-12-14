package apex.stellar.rigel.dto;

import apex.stellar.rigel.model.enums.TrackColor;

/**
 * Attendance of one track over the period.
 *
 * @param trackId The track.
 * @param trackName Its name.
 * @param color Its colour.
 * @param figures Its figures.
 */
public record TrackAttendance(
    Long trackId, String trackName, TrackColor color, AttendanceFigures figures) {}
