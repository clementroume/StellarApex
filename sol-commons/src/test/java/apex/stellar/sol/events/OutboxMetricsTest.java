package apex.stellar.sol.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class OutboxMetricsTest {

  private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private TypedQuery<Object[]> query;
  private OutboxMetrics metrics;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void setUp() {
    EntityManager entityManager = mock(EntityManager.class);
    query = mock(TypedQuery.class);
    when(entityManager.createQuery(anyString(), eq(Object[].class))).thenReturn(query);
    metrics =
        new OutboxMetrics(
            new TransactionTemplate(mock(PlatformTransactionManager.class)),
            Clock.fixed(NOW, ZoneOffset.UTC),
            "rigel");
    metrics.entityManager = entityManager;
    metrics.bindTo(registry);
  }

  @Test
  void anEmptyOutboxReportsNothingPendingAndNoAge() {
    when(query.getSingleResult()).thenReturn(new Object[] {0L, null});

    metrics.refresh();

    assertThat(gauge(OutboxMetrics.PENDING)).isZero();
    assertThat(gauge(OutboxMetrics.OLDEST_AGE)).isZero();
  }

  @Test
  void pendingEventsReportTheirCountAndTheAgeOfTheOldest() {
    when(query.getSingleResult()).thenReturn(new Object[] {3L, NOW.minusSeconds(90)});

    metrics.refresh();

    assertThat(gauge(OutboxMetrics.PENDING)).isEqualTo(3);
    assertThat(gauge(OutboxMetrics.OLDEST_AGE)).isEqualTo(90);
  }

  @Test
  void gaugesAreTaggedWithTheProducer() {
    assertThat(registry.get(OutboxMetrics.PENDING).tag("producer", "rigel").gauge()).isNotNull();
    assertThat(registry.get(OutboxMetrics.OLDEST_AGE).tag("producer", "rigel").gauge())
        .isNotNull();
  }

  @Test
  void beforeTheFirstReadingTheLagIsUnknown() {
    assertThat(gauge(OutboxMetrics.PENDING)).isNaN();
    assertThat(gauge(OutboxMetrics.OLDEST_AGE)).isNaN();
  }

  @Test
  void aFailedReadingMakesTheLagUnknownInsteadOfGrowing() {
    when(query.getSingleResult()).thenReturn(new Object[] {2L, NOW.minusSeconds(10)});
    metrics.refresh();
    when(query.getSingleResult()).thenThrow(new IllegalStateException("database down"));

    metrics.refresh();

    assertThat(gauge(OutboxMetrics.PENDING)).isNaN();
    assertThat(gauge(OutboxMetrics.OLDEST_AGE)).isNaN();
  }

  @Test
  void theNextReadingRecovers() {
    when(query.getSingleResult())
        .thenThrow(new IllegalStateException("database down"))
        .thenReturn(new Object[] {1L, NOW.minusSeconds(5)});

    metrics.refresh();
    metrics.refresh();

    assertThat(gauge(OutboxMetrics.PENDING)).isEqualTo(1);
    assertThat(gauge(OutboxMetrics.OLDEST_AGE)).isEqualTo(5);
  }

  private double gauge(String name) {
    return registry.get(name).gauge().value();
  }
}
