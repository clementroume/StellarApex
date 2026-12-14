package apex.stellar.antares.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Data Transfer Object (DTO) for handling a user's preference update request.
 *
 * <p>This record is used as the request body for the preference update endpoint. Validation
 * messages are sourced from {@code messages.properties}.
 *
 * @param locale The user's preferred locale (e.g., "en" or "en-US").
 * @param theme The user's preferred theme ("light" or "dark").
 * @param palette UI colour palette (ocean, chalk, volt, rig); null keeps it.
 * @param unitSystem Display unit for loads (METRIC, IMPERIAL), or null to follow the language.
 * @param publicLeaderboardName Whether to show the name on public leaderboards; null keeps it.
 */
public record PreferencesUpdateRequest(
    @Schema(description = "Preferred language (locale)", example = "fr")
        @NotBlank(message = "{validation.locale.required}")
        @Pattern(regexp = "^[a-z]{2}(-[A-Z]{2})?$", message = "{validation.locale.pattern}")
        String locale,
    @Schema(
            description = "UI Theme preference",
            example = "dark",
            allowableValues = {"light", "dark"})
        @NotBlank(message = "{validation.theme.required}")
        @Pattern(regexp = "^(light|dark)$", message = "{validation.theme.pattern}")
        String theme,
    @Schema(
            description = "UI colour palette, combined with the theme; null keeps it",
            example = "ocean",
            nullable = true,
            allowableValues = {"ocean", "chalk", "volt", "rig"})
        @Pattern(regexp = "^(ocean|chalk|volt|rig)$", message = "{validation.palette.pattern}")
        String palette,
    @Schema(
            description = "Display unit for loads; null follows the language (fr: kg)",
            example = "METRIC",
            nullable = true,
            allowableValues = {"METRIC", "IMPERIAL"})
        @Pattern(regexp = "^(METRIC|IMPERIAL)$", message = "{validation.unitSystem.pattern}")
        String unitSystem,
    @Schema(
            description = "Show the name on public leaderboards (gym mates always see it); null keeps it",
            example = "false",
            nullable = true)
        Boolean publicLeaderboardName,
    @Schema(
            description =
                "Mail the planning notifications (place obtained, class cancelled, place freed);"
                    + " null keeps it. The in-app notifications are always kept.",
            example = "true",
            nullable = true)
        Boolean planningEmails) {}
