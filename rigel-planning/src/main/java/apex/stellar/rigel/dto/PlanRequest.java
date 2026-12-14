package apex.stellar.rigel.dto;

import apex.stellar.rigel.model.enums.PlanKind;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;

/**
 * A plan to create or update (D294).
 *
 * @param name Name in the box's words (40 characters at most).
 * @param kind Unlimited, per week, per month or pack.
 * @param maxBookings Classes per period, 1 to 500; required except for an unlimited plan.
 * @param trackIds Tracks it opens (empty or null = every track).
 * @param sortOrder Display order (0 when omitted).
 */
public record PlanRequest(
    @NotBlank(message = "{validation.plan.name.required}")
        @Size(max = 40, message = "{validation.plan.name.size}")
        String name,
    @NotNull(message = "{validation.plan.kind.required}") PlanKind kind,
    @Min(value = 1, message = "{validation.plan.maxBookings.range}")
        @Max(value = 500, message = "{validation.plan.maxBookings.range}")
        Integer maxBookings,
    Set<Long> trackIds,
    @Min(value = 0, message = "{validation.track.sortOrder.range}")
        @Max(value = 99, message = "{validation.track.sortOrder.range}")
        Integer sortOrder) {}
