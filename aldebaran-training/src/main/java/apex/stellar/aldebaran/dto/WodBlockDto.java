package apex.stellar.aldebaran.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * A block of a WOD (lot E, D198): its lines carry its index ({@code LineRulesDto.blockIndex}) and
 * are contiguous.
 *
 * @param blockIndex Order of the block, from 1.
 * @param rounds Rounds of the block, or null.
 * @param timeCapSeconds Time cap of the block, or null.
 * @param restAfterSeconds Rest after the block, or null.
 */
public record WodBlockDto(
    @NotNull(message = "{validation.order.required}")
        @Min(value = 1, message = "{validation.order.positive}")
        Integer blockIndex,
    @Min(value = 1, message = "{validation.wod.rounds.min}") Integer rounds,
    @Min(value = 0, message = "{validation.wod.timeCap.min}") Integer timeCapSeconds,
    @Min(value = 0, message = "{validation.value.positive}") Integer restAfterSeconds) {}
