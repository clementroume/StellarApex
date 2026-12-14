package apex.stellar.sol.events;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Exchange;
import org.springframework.amqp.core.Queue;

class EventTopologyTest {

  @Test
  void producerDeclaresOnlyTheExchanges() {
    Declarables declarables = EventTopology.declarables(null, List.of(), 5);

    assertThat(declarables.getDeclarablesByType(Queue.class))
        .extracting(Queue::getName)
        .containsExactly(EventTopology.UNROUTED);
    Exchange events =
        declarables.getDeclarablesByType(Exchange.class).stream()
            .filter(e -> e.getName().equals(EventTopology.EXCHANGE))
            .findFirst()
            .orElseThrow();
    assertThat(events.getType()).isEqualTo("topic");
    assertThat(events.getArguments()).containsEntry("alternate-exchange", EventTopology.UNROUTED);
  }

  @Test
  void consumerQueueIsQuorumWithDeliveryLimitDeadLettersAndOneBindingPerType() {
    Declarables declarables =
        EventTopology.declarables("rigel.events", List.of("b.type", "a.type", "a.type"), 5);

    Queue main =
        declarables.getDeclarablesByType(Queue.class).stream()
            .filter(q -> q.getName().equals("rigel.events"))
            .findFirst()
            .orElseThrow();
    assertThat(main.getArguments())
        .containsEntry("x-queue-type", "quorum")
        .containsEntry("x-delivery-limit", 5)
        .containsEntry("x-dead-letter-exchange", EventTopology.DEAD_LETTERS)
        .containsEntry("x-dead-letter-routing-key", "rigel.events");
    assertThat(declarables.getDeclarablesByType(Queue.class))
        .extracting(Queue::getName)
        .contains("rigel.events.dlq");
    assertThat(declarables.getDeclarablesByType(Binding.class))
        .filteredOn(b -> b.getExchange().equals(EventTopology.EXCHANGE))
        .extracting(Binding::getRoutingKey)
        .containsExactly("a.type", "b.type");
    assertThat(declarables.getDeclarablesByType(Binding.class))
        .filteredOn(b -> b.getExchange().equals(EventTopology.DEAD_LETTERS))
        .extracting(Binding::getDestination, Binding::getRoutingKey)
        .containsExactly(org.assertj.core.groups.Tuple.tuple("rigel.events.dlq", "rigel.events"));
  }
}
