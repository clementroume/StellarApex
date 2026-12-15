package apex.stellar.aldebaran.dto;

import java.time.Instant;

/**
 * A validated exclusion of the balance control (D316).
 *
 * @param note Why the line counts nothing on purpose.
 * @param at When it was validated.
 */
public record BalanceExclusionResponse(String note, Instant at) {}
