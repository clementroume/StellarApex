package apex.stellar.antares.dto;

import apex.stellar.antares.model.Division;
import apex.stellar.sol.identity.GymRole;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A usable member of a gym as their gym mates see them: display name and competition division (the
 * division is shared, like on the leaderboards; the rest of the athlete profile stays private).
 *
 * @param id The user ID.
 * @param displayName First name and last-name initial.
 * @param division The competition division, or null when not chosen.
 */
public record GymAthleteResponse(
    @Schema(description = "User ID", example = "12") Long id,
    @Schema(description = "First name and last-name initial", example = "Clément R.")
        String displayName,
    @Schema(description = "Competition division, null when not chosen", example = "WOMEN")
        Division division,
    @Schema(
            description = "Role in the gym (planning: the coach of a class is staff)",
            example = "COACH")
        GymRole role) {}
