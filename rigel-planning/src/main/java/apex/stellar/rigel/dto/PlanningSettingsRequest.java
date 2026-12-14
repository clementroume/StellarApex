package apex.stellar.rigel.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Planning settings of a box. Besides the booking window, a field left null keeps its value.
 *
 * @param bookingWindowDays Days before a class its members can book it, 1 to 60.
 * @param cancellationDeadlineMinutes Minutes before a class a member's cancellation is late, 0
 *     (none) to 1440.
 * @param promotionMarginMinutes The waitlist gives places until this many minutes before the
 *     deadline, 0 to 240.
 * @param noShowLimit Missed classes that block self-booking, 1 to 10, 0 = off.
 * @param noShowPeriodDays Sliding window of the missed classes, 7 to 90 days.
 * @param plansRequired Whether a member needs a plan to book for themselves.
 */
public record PlanningSettingsRequest(
    @NotNull(message = "{validation.settings.bookingWindow.range}")
        @Min(value = 1, message = "{validation.settings.bookingWindow.range}")
        @Max(value = 60, message = "{validation.settings.bookingWindow.range}")
        Integer bookingWindowDays,
    @Min(value = 0, message = "{validation.settings.cancellationDeadline.range}")
        @Max(value = 1440, message = "{validation.settings.cancellationDeadline.range}")
        Integer cancellationDeadlineMinutes,
    @Min(value = 0, message = "{validation.settings.promotionMargin.range}")
        @Max(value = 240, message = "{validation.settings.promotionMargin.range}")
        Integer promotionMarginMinutes,
    @Min(value = 0, message = "{validation.settings.noShowLimit.range}")
        @Max(value = 10, message = "{validation.settings.noShowLimit.range}")
        Integer noShowLimit,
    @Min(value = 7, message = "{validation.settings.noShowPeriod.range}")
        @Max(value = 90, message = "{validation.settings.noShowPeriod.range}")
        Integer noShowPeriodDays,
    Boolean plansRequired) {}
