package apex.stellar.sol.events;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Clock;
import java.util.UUID;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes an event to the outbox inside the caller's transaction: the event exists if and only if
 * the business change is committed (D268). Publication to the broker happens later ({@link
 * OutboxRelay}).
 */
public class EventPublisher {

  @PersistenceContext private EntityManager entityManager;

  private final JsonMapper mapper;
  private final Clock clock;

  /**
   * @param mapper JSON mapper of the service.
   * @param clock Application clock.
   */
  public EventPublisher(JsonMapper mapper, Clock clock) {
    this.mapper = mapper;
    this.clock = clock;
  }

  /**
   * Records an event of contract version 1.
   *
   * @param type Event type ({@code <service>.<aggregate>.<fact>}).
   * @param payload Contract record (identifiers and facts, no personal data).
   * @return The event id.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public UUID publish(String type, Object payload) {
    return publish(type, 1, payload);
  }

  /**
   * Records an event.
   *
   * @param type Event type.
   * @param version Contract version.
   * @param payload Contract record.
   * @return The event id.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public UUID publish(String type, int version, Object payload) {
    UUID id = UUID.randomUUID();
    entityManager.persist(
        new OutboxEvent(id, type, version, mapper.writeValueAsString(payload), clock.instant()));
    return id;
  }
}
