package apex.stellar.sol.events.contract;

/**
 * A session of a physical box was deleted: its classes are unlinked.
 *
 * @param sessionId Aldebaran session id.
 * @param gymId Its box.
 */
public record SessionDeleted(long sessionId, long gymId) {}
