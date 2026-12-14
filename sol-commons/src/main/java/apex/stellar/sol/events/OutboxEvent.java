package apex.stellar.sol.events;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * An event written in the same transaction as the business change (D268), relayed to RabbitMQ
 * afterwards by {@link OutboxRelay}. The table lives in each producer's own schema (Hibernate's
 * default schema), created by that service's Flyway migration.
 */
@Entity
@Table(name = "outbox_events")
public class OutboxEvent {

  @Id private UUID id;

  @Column(nullable = false, length = 100)
  private String type;

  @Column(nullable = false)
  private int version;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false, columnDefinition = "jsonb")
  private String payload;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "published_at")
  private Instant publishedAt;

  @Column(nullable = false)
  private int attempts;

  /** For JPA. */
  protected OutboxEvent() {}

  /**
   * A new, unpublished event.
   *
   * @param id Event id.
   * @param type Event type.
   * @param version Contract version.
   * @param payload Payload as JSON.
   * @param createdAt Commit time of the fact (the transaction's clock).
   */
  public OutboxEvent(UUID id, String type, int version, String payload, Instant createdAt) {
    this.id = id;
    this.type = type;
    this.version = version;
    this.payload = payload;
    this.createdAt = createdAt;
  }

  public UUID getId() {
    return id;
  }

  public String getType() {
    return type;
  }

  public int getVersion() {
    return version;
  }

  public String getPayload() {
    return payload;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getPublishedAt() {
    return publishedAt;
  }

  public int getAttempts() {
    return attempts;
  }

  /**
   * Marks the event as confirmed by the broker.
   *
   * @param at Confirmation time.
   */
  public void markPublished(Instant at) {
    this.publishedAt = at;
  }

  /** Counts a failed publication attempt; the next relay pass tries again. */
  public void countFailedAttempt() {
    this.attempts++;
  }
}
