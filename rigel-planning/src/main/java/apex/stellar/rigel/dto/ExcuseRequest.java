package apex.stellar.rigel.dto;

import jakarta.validation.constraints.NotNull;

/**
 * Excuses a missed class, or counts it again (D293).
 *
 * @param excused Whether it no longer counts.
 */
public record ExcuseRequest(@NotNull(message = "{validation.excuse.required}") Boolean excused) {}
