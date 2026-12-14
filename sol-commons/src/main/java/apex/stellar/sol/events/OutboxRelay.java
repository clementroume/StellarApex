package apex.stellar.sol.events;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes the outbox to RabbitMQ (D268, D280). One relay at a time per service (PostgreSQL
 * advisory lock keyed by the producer, since services share one database), oldest first; an event
 * is marked published only after the broker's confirmation. A failure stops the pass (order kept)
 * and the next pass tries again.
 */
public class OutboxRelay {

  private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

  @PersistenceContext private EntityManager entityManager;

  private final RabbitTemplate rabbit;
  private final TransactionTemplate transactions;
  private final JsonMapper mapper;
  private final Clock clock;
  private final SolEventsProperties properties;

  /**
   * @param rabbit Template on a connection factory with correlated publisher confirms.
   * @param transactions Transactions of the service's data source.
   * @param mapper JSON mapper.
   * @param clock Application clock.
   * @param properties Event settings.
   */
  public OutboxRelay(
      RabbitTemplate rabbit,
      TransactionTemplate transactions,
      JsonMapper mapper,
      Clock clock,
      SolEventsProperties properties) {
    if (!rabbit.getConnectionFactory().isPublisherConfirms()) {
      throw new IllegalStateException(
          "The outbox relay needs spring.rabbitmq.publisher-confirm-type=correlated");
    }
    this.rabbit = rabbit;
    this.transactions = transactions;
    this.mapper = mapper;
    this.clock = clock;
    this.properties = properties;
  }

  /** Relays batches until the outbox is empty or a publication fails. */
  @Scheduled(
      initialDelayString = "${sol.events.relay-interval-ms:1000}",
      fixedDelayString = "${sol.events.relay-interval-ms:1000}")
  public void relay() {
    Integer published;
    do {
      published = transactions.execute(_ -> relayBatch());
    } while (published != null && published == properties.batchSize());
  }

  /**
   * Relays one batch in the current transaction.
   *
   * @return Events published; less than the batch size when the outbox is empty, another relay
   *     holds the lock, or a publication failed.
   */
  int relayBatch() {
    Object locked =
        entityManager
            .createNativeQuery("SELECT pg_try_advisory_xact_lock(hashtextextended(:key, 0))")
            .setParameter("key", "sol.outbox.relay." + properties.producer())
            .getSingleResult();
    if (!Boolean.TRUE.equals(locked)) {
      return 0;
    }
    List<OutboxEvent> batch =
        entityManager
            .createQuery(
                "select e from OutboxEvent e where e.publishedAt is null"
                    + " order by e.createdAt, e.id",
                OutboxEvent.class)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .setMaxResults(properties.batchSize())
            .getResultList();
    int published = 0;
    for (OutboxEvent event : batch) {
      if (!send(event)) {
        event.countFailedAttempt();
        break;
      }
      event.markPublished(clock.instant());
      published++;
    }
    return published;
  }

  private boolean send(OutboxEvent event) {
    try {
      EventEnvelope envelope =
          new EventEnvelope(
              event.getId(),
              event.getType(),
              event.getVersion(),
              event.getCreatedAt(),
              properties.producer(),
              mapper.readTree(event.getPayload()));
      MessageProperties headers = new MessageProperties();
      headers.setContentType(MessageProperties.CONTENT_TYPE_JSON);
      headers.setMessageId(event.getId().toString());
      headers.setType(event.getType());
      headers.setTimestamp(Date.from(event.getCreatedAt()));
      headers.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
      CorrelationData correlation = new CorrelationData(event.getId().toString());
      rabbit.send(
          EventTopology.EXCHANGE,
          event.getType(),
          new Message(mapper.writeValueAsBytes(envelope), headers),
          correlation);
      CorrelationData.Confirm confirm =
          correlation
              .getFuture()
              .get(properties.confirmTimeout().toMillis(), TimeUnit.MILLISECONDS);
      if (confirm.ack()) {
        return true;
      }
      warn(event, "refused by the broker: " + confirm.reason());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      warn(event, "interrupted");
    } catch (Exception e) {
      warn(event, e.getClass().getSimpleName() + ": " + e.getMessage());
    }
    return false;
  }

  private void warn(OutboxEvent event, String reason) {
    // Once, then every 60 attempts: a broker outage must not flood the logs.
    if (event.getAttempts() % 60 == 0) {
      log.warn(
          "Outbox event {} ({}) not published after {} attempt(s), retrying: {}",
          event.getId(),
          event.getType(),
          event.getAttempts() + 1,
          reason);
    }
  }

  /** Deletes published events past the retention and old processed-event ids. */
  @Scheduled(cron = "${sol.events.purge-cron:0 17 3 * * *}")
  public void purge() {
    Instant now = clock.instant();
    transactions.executeWithoutResult(
        _ -> {
          int outbox =
              entityManager
                  .createQuery("delete from OutboxEvent e where e.publishedAt < :limit")
                  .setParameter("limit", now.minus(properties.retention()))
                  .executeUpdate();
          int processed =
              entityManager
                  .createQuery("delete from ProcessedEvent p where p.processedAt < :limit")
                  .setParameter("limit", now.minus(properties.processedRetention()))
                  .executeUpdate();
          log.debug("Purged {} published and {} processed events", outbox, processed);
        });
  }
}
