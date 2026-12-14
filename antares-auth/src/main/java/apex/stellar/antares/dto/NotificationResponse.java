package apex.stellar.antares.dto;

import apex.stellar.antares.model.NotificationKind;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;

/**
 * One in-app notification. Facts only: Sirius writes the text in the language shown from the kind
 * and the data.
 *
 * @param id Its id (also the page cursor).
 * @param kind What it tells.
 * @param gymId The box, or null.
 * @param gymName The box's current name, or null.
 * @param data The facts (slotId, date, startTime, trackName, note, cancelUntil, withdrawn...).
 * @param link Sirius path to open, or null.
 * @param createdAt When.
 * @param read Whether it was read.
 */
@Schema(description = "In-app notification (text composed by Sirius from kind and data)")
public record NotificationResponse(
    Long id,
    NotificationKind kind,
    @Schema(nullable = true) Long gymId,
    @Schema(nullable = true) String gymName,
    Map<String, Object> data,
    @Schema(nullable = true, example = "/box/schedule/classes/42") String link,
    Instant createdAt,
    boolean read) {}
