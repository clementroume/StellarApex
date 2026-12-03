package apex.stellar.aldebaran.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

/**
 * A team member's own value in a computed team score (lot E, D198: sum of the members' bests,
 * total load lifted), in the score's weight unit. The logger enters every member's value.
 *
 * @param userId The member.
 * @param value Their value.
 */
public record MemberValueRequest(
    @NotNull(message = "{validation.value.required}") Long userId,
    @NotNull(message = "{validation.value.required}")
        @DecimalMin(value = "0.0", message = "{validation.value.positive}")
        Double value) {}
