package apex.stellar.sol.events.contract;

/**
 * A membership stopped being usable: Rigel cancels the member's future bookings in that box and
 * removes them as coach of its future classes.
 *
 * @param gymId The box.
 * @param userId The member.
 * @param status {@code INACTIVE} | {@code BANNED} | {@code DELETED} (box deleted).
 */
public record MembershipEnded(long gymId, long userId, String status) {}
