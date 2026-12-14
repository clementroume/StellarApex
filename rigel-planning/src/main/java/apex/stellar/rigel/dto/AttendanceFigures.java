package apex.stellar.rigel.dto;

/**
 * Attendance of a set of past classes (D298): planned (booked) against done (present). Facts only.
 *
 * @param classes Classes held (cancelled ones left out).
 * @param places Places offered (sum of the capacities).
 * @param booked Places booked at the start (present or absent).
 * @param present Members who came: marked present, or presumed present (D266).
 * @param absent Members marked absent.
 * @param lateCancels Late cancellations (D291).
 * @param unserved Waits that never got a place (demand not served).
 * @param fillRate Booked over places, null without places.
 * @param presenceRate Present over booked, null without bookings.
 */
public record AttendanceFigures(
    int classes,
    int places,
    int booked,
    int present,
    int absent,
    int lateCancels,
    int unserved,
    Double fillRate,
    Double presenceRate) {}
