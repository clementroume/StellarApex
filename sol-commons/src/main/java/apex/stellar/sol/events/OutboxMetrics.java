package apex.stellar.sol.events;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Lag of the outbox (D280): events not yet confirmed by the broker and the age of the oldest one.
 * The outbox is read every {@code sol.events.metrics-interval-ms} (default 15 s) in a read-only
 * transaction, never on the metrics export thread; the gauges serve the last reading, the age
 * growing with the clock in between. When the outbox cannot be read (database down) both gauges are
 * NaN, never an invented lag, and the failure is logged once, not at every pass.
 *
 * <ul>
 *   <li>{@code sol.outbox.pending}: unpublished events of this producer;
 *   <li>{@code sol.outbox.oldest.age}: seconds since the oldest unpublished event was written, 0
 *       when the outbox is empty.
 * </ul>
 *
 * <p>Both carry the tag {@code producer}. Every instance of a service reads the same table: take
 * the maximum across instances, never the sum.
 */
public class OutboxMetrics implements MeterBinder {

  /** Unpublished events. */
  public static final String PENDING = "sol.outbox.pending";

  /** Age of the oldest unpublished event, in seconds. */
  public static final String OLDEST_AGE = "sol.outbox.oldest.age";

  private static final Logger log = LoggerFactory.getLogger(OutboxMetrics.class);

  @PersistenceContext EntityManager entityManager;

  private final TransactionTemplate transactions;
  private final Clock clock;
  private final String producer;
  /** Last reading; null until the first one and while the outbox cannot be read. */
  private final AtomicReference<Reading> reading = new AtomicReference<>();

  /**
   * @param transactions Transactions of the service's data source (set read-only here).
   * @param clock Application clock.
   * @param producer Name of this service, the {@code producer} tag.
   */
  public OutboxMetrics(TransactionTemplate transactions, Clock clock, String producer) {
    this.transactions = transactions;
    this.transactions.setReadOnly(true);
    this.clock = clock;
    this.producer = producer;
  }

  @Override
  public void bindTo(MeterRegistry registry) {
    Gauge.builder(PENDING, this, OutboxMetrics::pendingEvents)
        .description("Outbox events not yet confirmed by the broker")
        .baseUnit("events")
        .tag("producer", producer)
        .register(registry);
    Gauge.builder(OLDEST_AGE, this, OutboxMetrics::oldestAgeSeconds)
        .description("Age of the oldest outbox event not yet confirmed by the broker (0 when none)")
        .baseUnit("seconds")
        .tag("producer", producer)
        .register(registry);
  }

  /** Reads the outbox: count of unpublished events and creation time of the oldest. */
  @Scheduled(
      initialDelayString = "${sol.events.metrics-interval-ms:15000}",
      fixedDelayString = "${sol.events.metrics-interval-ms:15000}")
  public void refresh() {
    Reading next;
    try {
      Object[] row =
          transactions.execute(
              _ ->
                  entityManager
                      .createQuery(
                          "select count(e), min(e.createdAt) from OutboxEvent e"
                              + " where e.publishedAt is null",
                          Object[].class)
                      .getSingleResult());
      next = row == null ? null : new Reading(((Number) row[0]).longValue(), (Instant) row[1]);
    } catch (RuntimeException e) {
      next = null;
      if (reading.get() != null) {
        log.warn("Outbox lag unknown, the outbox cannot be read: {}", e.toString());
      }
    }
    reading.set(next);
  }

  /**
   * @return Unpublished events, NaN when unknown.
   */
  double pendingEvents() {
    Reading last = reading.get();
    return last == null ? Double.NaN : last.pending();
  }

  /**
   * @return Seconds since the oldest unpublished event was written, 0 when there is none, NaN when
   *     unknown.
   */
  double oldestAgeSeconds() {
    Reading last = reading.get();
    if (last == null) {
      return Double.NaN;
    }
    if (last.oldest() == null) {
      return 0;
    }
    return Math.max(0, Duration.between(last.oldest(), clock.instant()).toMillis() / 1000.0);
  }

  /**
   * One reading of the outbox.
   *
   * @param pending Unpublished events.
   * @param oldest Creation time of the oldest, null when there is none.
   */
  private record Reading(long pending, Instant oldest) {}
}
