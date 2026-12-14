package apex.stellar.sol.events;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the event mechanics ({@code sol.events.*}). The relay interval is read by the
 * scheduler itself: {@code sol.events.relay-interval-ms} (default 1000).
 *
 * @param enabled Turns the outbox, the relay and the consumer on.
 * @param producer Name of this service, written in every envelope (e.g. {@code rigel}).
 * @param queue Queue of this service when it consumes events; default {@code <producer>.events}.
 * @param batchSize Events relayed per transaction.
 * @param confirmTimeout How long the relay waits for the broker's confirmation of one event.
 * @param retention How long published outbox rows are kept.
 * @param processedRetention How long processed-event ids are kept for deduplication.
 * @param deliveryLimit Deliveries of a failing event before it goes to the dead-letter queue.
 */
@ConfigurationProperties("sol.events")
public record SolEventsProperties(
    boolean enabled,
    String producer,
    String queue,
    @DefaultValue("100") int batchSize,
    @DefaultValue("5s") Duration confirmTimeout,
    @DefaultValue("7d") Duration retention,
    @DefaultValue("30d") Duration processedRetention,
    @DefaultValue("5") int deliveryLimit) {

  /**
   * @return The consumer queue of this service.
   */
  public String queueName() {
    return queue != null && !queue.isBlank() ? queue : producer + ".events";
  }
}
