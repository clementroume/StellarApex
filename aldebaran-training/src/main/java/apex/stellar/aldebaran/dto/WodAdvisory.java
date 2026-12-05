package apex.stellar.aldebaran.dto;

/**
 * A point to check in a WOD being written, never blocking (lot E, audit § 8): Sirius translates the
 * code.
 *
 * @param code What to check ({@code LINE_NO_QUANTITY}, {@code LINE_NO_LOAD}, {@code
 *     PERCENT_NO_RECORD}, {@code SCALED_SAME_AS_RX}, {@code PERFORMED_BY_NO_COMPOSITION}, {@code
 *     ROUNDS_IRREGULAR}).
 * @param line The line concerned, numbered from 1, or null for the whole WOD.
 */
public record WodAdvisory(String code, Integer line) {}
