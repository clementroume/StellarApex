package apex.stellar.sol.events.contract;

/**
 * A gym was deleted (D315): Aldebaran and Rigel delete what belonged to it. Published once, after
 * the {@link MembershipEnded} of its members.
 *
 * @param gymId The gym.
 */
public record GymDeleted(long gymId) {}
