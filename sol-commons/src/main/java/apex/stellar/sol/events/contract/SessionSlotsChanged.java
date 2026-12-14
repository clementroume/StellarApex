package apex.stellar.sol.events.contract;

import java.time.Instant;

/**
 * The classes linked to a session changed (D271): Aldebaran stores the end of the last one as
 * {@code sessions.planned_until} and opens {@code AFTER} content then.
 *
 * @param sessionId Aldebaran session id.
 * @param gymId Its box.
 * @param lastSlotEndsAt End of the last scheduled class linked to it, null when none is left.
 */
public record SessionSlotsChanged(long sessionId, long gymId, Instant lastSlotEndsAt) {}
