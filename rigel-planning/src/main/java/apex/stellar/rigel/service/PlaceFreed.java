package apex.stellar.rigel.service;

/**
 * A place of a class may have been freed (cancellation, removal, more capacity): once the
 * transaction commits, the waitlist is offered it (D292). An application event, never published
 * outside Rigel.
 *
 * @param slotId The class.
 */
public record PlaceFreed(Long slotId) {}
