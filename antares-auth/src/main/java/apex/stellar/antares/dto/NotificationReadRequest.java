package apex.stellar.antares.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Notifications to mark read: some of them, or all.
 *
 * @param ids The notifications (the caller's only), ignored when {@code all}.
 * @param all Marks every notification of the caller read.
 */
public record NotificationReadRequest(
    @Schema(description = "Notifications to mark read", nullable = true)
        @Size(max = 100, message = "{validation.notifications.ids.size}")
        List<Long> ids,
    @Schema(description = "Mark every notification read", nullable = true) Boolean all) {}
