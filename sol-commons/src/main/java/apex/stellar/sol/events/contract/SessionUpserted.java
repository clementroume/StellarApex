package apex.stellar.sol.events.contract;

import java.time.LocalDate;

/**
 * A session of a physical box, as Rigel needs it to link classes (projection {@code
 * session_refs}).
 *
 * @param sessionId Aldebaran session id.
 * @param gymId Its box.
 * @param sessionType {@code WOD} | {@code SPECIALTY}.
 * @param discipline Aldebaran discipline name.
 * @param date First day.
 * @param endDate Last day (a specialty session spans a week).
 * @param title Title shown to staff when they choose a session, or null.
 */
public record SessionUpserted(
    long sessionId,
    long gymId,
    String sessionType,
    String discipline,
    LocalDate date,
    LocalDate endDate,
    String title) {}
