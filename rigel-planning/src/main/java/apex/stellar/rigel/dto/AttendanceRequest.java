package apex.stellar.rigel.dto;

import apex.stellar.rigel.model.enums.Attendance;
import jakarta.validation.constraints.NotNull;

/**
 * Attendance taken by staff.
 *
 * @param attendance PRESENT or ABSENT.
 */
public record AttendanceRequest(
    @NotNull(message = "{validation.attendance.required}") Attendance attendance) {}
