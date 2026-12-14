package apex.stellar.rigel.dto;

import jakarta.validation.constraints.Size;

/**
 * Cancels a class.
 *
 * @param note Why, shown on the crossed-out class (200 characters at most), or null.
 */
public record SlotCancelRequest(
    @Size(max = 200, message = "{validation.slot.note.size}") String note) {}
