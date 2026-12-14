package apex.stellar.aldebaran.dto;

import apex.stellar.aldebaran.model.entities.Session.VisibilityPolicy;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Session settings of a gym.
 *
 * @param defaultVisibility Visibility policy of new sessions.
 * @param timeZone IANA time zone of the gym (e.g. Europe/Paris), read only: it is a gym setting of
 *     Antares (D267), ignored on update.
 */
public record GymSessionSettingsDto(
    @NotNull(message = "{validation.session.visibility.required}")
        VisibilityPolicy defaultVisibility,
    @Size(max = 64, message = "{validation.session.timezone.required}") String timeZone) {}
