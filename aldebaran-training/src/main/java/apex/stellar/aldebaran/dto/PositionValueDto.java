package apex.stellar.aldebaran.dto;

import apex.stellar.aldebaran.model.enums.PositionField;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * A value of a WOD line that changes with the place in the relay (lot E, D198).
 *
 * @param position Place in the relay, from 1.
 * @param field The value that changes.
 * @param value The value at that place, in the line's unit.
 */
public record PositionValueDto(
    @NotNull(message = "{validation.order.required}")
        @Min(value = 1, message = "{validation.order.positive}")
        Integer position,
    @NotNull(message = "{validation.value.required}") PositionField field,
    @NotNull(message = "{validation.value.required}")
        @DecimalMin(value = "0.0", message = "{validation.value.positive}")
        Double value) {}
