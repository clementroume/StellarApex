package apex.stellar.rigel.service;

import apex.stellar.rigel.model.entities.Slot;
import java.time.Instant;

/**
 * A place of a class may have been freed (cancellation, removal, more capacity): once the
 * transaction commits, the waitlist is offered it (D292). An application event, never published
 * outside Rigel. Always built with {@link #mark}, so the place stays the waitlist's until a
 * promotion pass has run (D311).
 *
 * @param slotId The class.
 */
public record PlaceFreed(Long slotId) {

  /**
   * Marks the class as owing its waitlist a promotion pass, in the transaction that frees the
   * place, and builds the event to publish.
   *
   * @param slot The class, managed by the current transaction.
   * @param now The current instant.
   * @return The event.
   */
  public static PlaceFreed mark(Slot slot, Instant now) {
    slot.setPromotionDueAt(now);
    return new PlaceFreed(slot.getId());
  }
}
