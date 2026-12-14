package apex.stellar.sol.events;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Clock;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageListener;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Receives this service's queue and runs the handler of each event once (D268): the processed id
 * and the handler's writes commit together, the broker's acknowledgement follows the commit. A
 * duplicate is acknowledged without running the handler; a failure is redelivered, then
 * dead-lettered past the queue's delivery limit; an unreadable message is dead-lettered at once.
 */
public class EventDispatcher implements MessageListener {

  private static final Logger log = LoggerFactory.getLogger(EventDispatcher.class);

  @PersistenceContext private EntityManager entityManager;

  private final Map<String, EventHandler> handlers = new HashMap<>();
  private final TransactionTemplate transactions;
  private final JsonMapper mapper;
  private final Clock clock;
  private final int deliveryLimit;

  /**
   * @param handlers The service's handlers, one per type.
   * @param transactions Transactions of the service's data source.
   * @param mapper JSON mapper.
   * @param clock Application clock.
   * @param deliveryLimit Deliveries before dead-lettering (for the logs).
   */
  public EventDispatcher(
      Collection<EventHandler> handlers,
      TransactionTemplate transactions,
      JsonMapper mapper,
      Clock clock,
      int deliveryLimit) {
    for (EventHandler handler : handlers) {
      if (this.handlers.put(handler.type(), handler) != null) {
        throw new IllegalStateException("Two handlers for event type " + handler.type());
      }
    }
    this.transactions = transactions;
    this.mapper = mapper;
    this.clock = clock;
    this.deliveryLimit = deliveryLimit;
  }

  /**
   * @return The handled types (the queue's bindings).
   */
  public Set<String> types() {
    return Set.copyOf(handlers.keySet());
  }

  @Override
  public void onMessage(Message message) {
    EventEnvelope event;
    try {
      event = mapper.readValue(message.getBody(), EventEnvelope.class);
    } catch (JacksonException e) {
      log.error("Unreadable event {}, dead-lettered", message.getMessageProperties().getMessageId());
      throw new AmqpRejectAndDontRequeueException("Unreadable event", e);
    }
    EventHandler handler = handlers.get(event.type());
    if (handler == null) {
      log.warn("No handler for event {} ({}), acknowledged", event.id(), event.type());
      return;
    }
    try {
      transactions.executeWithoutResult(_ -> handleOnce(event, handler));
    } catch (RuntimeException e) {
      Object deliveries = message.getMessageProperties().getHeader("x-delivery-count");
      long previous = deliveries instanceof Number n ? n.longValue() : 0;
      if (previous + 1 >= deliveryLimit) {
        log.error(
            "Event {} ({}) failed {} time(s), dead-lettered", event.id(), event.type(), previous + 1, e);
      } else {
        log.warn("Event {} ({}) failed, redelivered: {}", event.id(), event.type(), e.toString());
      }
      throw e;
    }
  }

  private void handleOnce(EventEnvelope event, EventHandler handler) {
    if (entityManager.find(ProcessedEvent.class, event.id()) != null) {
      log.debug("Event {} already processed", event.id());
      return;
    }
    entityManager.persist(new ProcessedEvent(event.id(), event.type(), clock.instant()));
    entityManager.flush();
    handler.handle(event);
  }
}
