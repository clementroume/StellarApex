package apex.stellar.sol.events;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * An event a consumer has already handled: delivery is "at least once", so the handler runs only
 * when this row could be inserted, in the handler's own transaction (D268). Table in each
 * consumer's schema.
 */
@Entity
@Table(name = "processed_events")
public class ProcessedEvent {

  @Id
  @Column(name = "event_id")
  private UUID eventId;

  @Column(nullable = false, length = 100)
  private String type;

  @Column(name = "processed_at", nullable = false)
  private Instant processedAt;

  /** For JPA. */
  protected ProcessedEvent() {}

  /**
   * @param eventId Id of the handled event.
   * @param type Its type.
   * @param processedAt When it was handled.
   */
  public ProcessedEvent(UUID eventId, String type, Instant processedAt) {
    this.eventId = eventId;
    this.type = type;
    this.processedAt = processedAt;
  }

  public UUID getEventId() {
    return eventId;
  }

  public String getType() {
    return type;
  }

  public Instant getProcessedAt() {
    return processedAt;
  }
}
