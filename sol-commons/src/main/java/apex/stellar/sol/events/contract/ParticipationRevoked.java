package apex.stellar.sol.events.contract;

/**
 * An athlete no longer takes part in any class of the session (absent, removed, class unlinked):
 * Aldebaran deletes their {@code PLANNING} journal unless it holds scores or checks the athlete
 * changed. Never a {@code MANUAL} journal.
 *
 * @param sessionId Aldebaran session id.
 * @param userId The athlete.
 * @param slotId Rigel class id.
 */
public record ParticipationRevoked(long sessionId, long userId, long slotId) {}
