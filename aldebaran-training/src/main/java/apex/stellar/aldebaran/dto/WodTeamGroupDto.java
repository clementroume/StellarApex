package apex.stellar.aldebaran.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * A relay group of a team WOD (lot E, D198); the sizes of the groups add up to the team size.
 *
 * @param groupIndex Order of the group, from 1.
 * @param size Athletes in the group.
 * @param men Men imposed in the group, or null (free).
 * @param women Women imposed in the group, or null (free).
 */
public record WodTeamGroupDto(
    @NotNull(message = "{validation.order.required}")
        @Min(value = 1, message = "{validation.order.positive}")
        Integer groupIndex,
    @NotNull(message = "{validation.wod.team.group.size}")
        @Min(value = 1, message = "{validation.wod.team.group.size}")
        Integer size,
    @Min(value = 0, message = "{validation.value.positive}") Integer men,
    @Min(value = 0, message = "{validation.value.positive}") Integer women) {}
