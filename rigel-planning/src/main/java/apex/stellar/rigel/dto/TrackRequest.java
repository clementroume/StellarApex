package apex.stellar.rigel.dto;

import apex.stellar.rigel.model.enums.Discipline;
import apex.stellar.rigel.model.enums.SessionType;
import apex.stellar.rigel.model.enums.TrackColor;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * A track to create or update.
 *
 * @param name Name in the box's words (40 characters at most).
 * @param sessionType Type of the sessions its classes follow.
 * @param discipline Discipline of those sessions.
 * @param color Color key.
 * @param sortOrder Display order (0 when omitted).
 */
public record TrackRequest(
    @NotBlank(message = "{validation.track.name.required}")
        @Size(max = 40, message = "{validation.track.name.size}")
        String name,
    @NotNull(message = "{validation.track.sessionType.required}") SessionType sessionType,
    @NotNull(message = "{validation.track.discipline.required}") Discipline discipline,
    @NotNull(message = "{validation.track.color.required}") TrackColor color,
    @Min(value = 0, message = "{validation.track.sortOrder.range}")
        @Max(value = 99, message = "{validation.track.sortOrder.range}")
        Integer sortOrder) {}
