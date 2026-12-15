package apex.stellar.aldebaran.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Validates a line of the balance control as counting nothing on purpose (D316).
 *
 * @param note Why.
 */
public record BalanceExclusionRequest(
    @NotBlank(message = "{validation.balance.exclusion.note.required}")
        @Size(max = 500, message = "{validation.balance.exclusion.note.size}")
        String note) {}
