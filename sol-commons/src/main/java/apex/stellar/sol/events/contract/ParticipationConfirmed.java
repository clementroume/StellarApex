package apex.stellar.sol.events.contract;

import java.time.LocalDate;

/**
 * An athlete took part in a class linked to a session (presumed at the start, marked present, or
 * added as a walk-in, D266): Aldebaran creates their {@code PLANNING} journal if missing.
 *
 * @param sessionId Aldebaran session id.
 * @param gymId Its box.
 * @param userId The athlete.
 * @param date Local day of the class.
 * @param slotId Rigel class id.
 * @param by Who recorded it: the staff member, or the athlete for a presumed presence.
 */
public record ParticipationConfirmed(
    long sessionId, long gymId, long userId, LocalDate date, long slotId, long by) {}
