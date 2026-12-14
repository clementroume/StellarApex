package apex.stellar.rigel.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Planning settings of a box.
 *
 * @param bookingWindowDays Days before a class its members can book it, 1 to 60.
 */
public record PlanningSettingsRequest(
    @NotNull(message = "{validation.settings.bookingWindow.range}")
        @Min(value = 1, message = "{validation.settings.bookingWindow.range}")
        @Max(value = 60, message = "{validation.settings.bookingWindow.range}")
        Integer bookingWindowDays) {}
