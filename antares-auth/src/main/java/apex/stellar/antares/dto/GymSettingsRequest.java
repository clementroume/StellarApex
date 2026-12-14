package apex.stellar.antares.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Data Transfer Object (DTO) for submitting gym settings configuration requests.
 *
 * <p>This record serves as the request body for endpoints that update or configure gym-specific
 * settings, such as enrollment and subscription preferences. Validation annotations are included to
 * enforce the required structure of the input data.
 *
 * @param enrollmentCode The code required to configure or verify enrollment for the gym. This field
 *     is mandatory and must not be blank.
 * @param isAutoSubscription Indicates whether the gym allows automatic subscription for users. This
 *     field is mandatory and must not be null.
 * @param timeZone IANA time zone placing the gym's local days and class times (D267); null keeps
 *     the current one.
 */
public record GymSettingsRequest(
    @Schema(description = "Code required to join the gym", example = "JOIN-9988")
        @NotBlank(message = "{validation.gym.enrollmentCode.required}")
        @Size(min = 4, max = 50, message = "{validation.gym.enrollmentCode.size}")
        String enrollmentCode,
    @Schema(description = "Automatically approve new members", example = "false")
        @NotNull(message = "{validation.gym.isAutoSubscription.required}")
        Boolean isAutoSubscription,
    @Schema(
            description = "IANA time zone of the gym; omitted = unchanged",
            example = "Europe/Paris")
        @Size(max = 64, message = "{validation.gym.timeZone.invalid}")
        String timeZone) {}
