package apex.stellar.sol.events;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;

/**
 * The broker topology every service declares at startup (idempotent, no manual broker setup,
 * D268): the shared topic exchange, its alternate exchange for events no service listens to, the
 * dead-letter exchange and, for a consumer, its quorum queue bound to the types it handles plus its
 * dead-letter queue.
 */
public final class EventTopology {

  /** Topic exchange of every event; routing key = event type. */
  public static final String EXCHANGE = "stellar.events";

  /** Where the broker puts an event no queue is bound to (kept, visible, never lost silently). */
  public static final String UNROUTED = "stellar.unrouted";

  /** Dead-letter exchange; routing key = the queue the event failed in. */
  public static final String DEAD_LETTERS = "stellar.dead-letters";

  private EventTopology() {}

  /**
   * @param queue This service's queue, or null when it consumes nothing.
   * @param types Event types this service handles.
   * @param deliveryLimit Deliveries before an event is dead-lettered.
   * @return What to declare.
   */
  public static Declarables declarables(String queue, Collection<String> types, int deliveryLimit) {
    List<Declarable> all = new ArrayList<>();
    TopicExchange events =
        new TopicExchange(EXCHANGE, true, false, Map.of("alternate-exchange", UNROUTED));
    FanoutExchange unrouted = new FanoutExchange(UNROUTED, true, false);
    Queue unroutedQueue = QueueBuilder.durable(UNROUTED).quorum().build();
    DirectExchange deadLetters = new DirectExchange(DEAD_LETTERS, true, false);
    all.addAll(List.of(events, unrouted, unroutedQueue, deadLetters));
    all.add(BindingBuilder.bind(unroutedQueue).to(unrouted));
    if (queue != null && !types.isEmpty()) {
      Queue main =
          QueueBuilder.durable(queue)
              .quorum()
              .deliveryLimit(deliveryLimit)
              .deadLetterExchange(DEAD_LETTERS)
              .deadLetterRoutingKey(queue)
              .build();
      Queue dlq = QueueBuilder.durable(queue + ".dlq").quorum().build();
      all.add(main);
      all.add(dlq);
      all.add(BindingBuilder.bind(dlq).to(deadLetters).with(queue));
      for (String type : types.stream().sorted().distinct().toList()) {
        Binding binding = BindingBuilder.bind(main).to(events).with(type);
        all.add(binding);
      }
    }
    return new Declarables(all);
  }
}
