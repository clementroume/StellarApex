package apex.stellar.sol.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

class EventDispatcherTest {

  private final JsonMapper mapper = JsonMapper.builder().build();
  private final EntityManager entityManager = mock(EntityManager.class);
  private final List<EventEnvelope> handled = new ArrayList<>();
  private EventDispatcher dispatcher;

  @BeforeEach
  void setUp() {
    PlatformTransactionManager tm = mock(PlatformTransactionManager.class);
    when(tm.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    EventHandler handler =
        new EventHandler() {
          @Override
          public String type() {
            return "rigel.thing.happened";
          }

          @Override
          public void handle(EventEnvelope event) {
            handled.add(event);
          }
        };
    dispatcher =
        new EventDispatcher(
            List.of(handler),
            new TransactionTemplate(tm),
            mapper,
            Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC),
            5);
    ReflectionTestUtils.setField(dispatcher, "entityManager", entityManager);
  }

  private Message message(UUID id, String type) {
    EventEnvelope envelope =
        new EventEnvelope(
            id,
            type,
            1,
            Instant.parse("2026-12-13T09:59:00Z"),
            "rigel",
            mapper.readTree("{\"slotId\":7}"));
    return new Message(mapper.writeValueAsBytes(envelope), new MessageProperties());
  }

  @Test
  void handlesANewEventOnceAndRecordsIt() {
    UUID id = UUID.randomUUID();

    dispatcher.onMessage(message(id, "rigel.thing.happened"));

    assertThat(handled).singleElement().satisfies(e -> {
      assertThat(e.id()).isEqualTo(id);
      assertThat(e.payload().get("slotId").asInt()).isEqualTo(7);
    });
    verify(entityManager).persist(any(ProcessedEvent.class));
  }

  @Test
  void skipsADuplicate() {
    UUID id = UUID.randomUUID();
    when(entityManager.find(eq(ProcessedEvent.class), eq(id))).thenReturn(mock(ProcessedEvent.class));

    dispatcher.onMessage(message(id, "rigel.thing.happened"));

    assertThat(handled).isEmpty();
    verify(entityManager, never()).persist(any());
  }

  @Test
  void acknowledgesAnUnknownTypeWithoutHandling() {
    dispatcher.onMessage(message(UUID.randomUUID(), "rigel.other.thing"));

    assertThat(handled).isEmpty();
  }

  @Test
  void deadLettersAnUnreadableMessage() {
    Message garbage = new Message("not json".getBytes(), new MessageProperties());

    assertThatThrownBy(() -> dispatcher.onMessage(garbage))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);
  }

  @Test
  void refusesTwoHandlersForOneType() {
    EventHandler a = mock(EventHandler.class);
    EventHandler b = mock(EventHandler.class);
    when(a.type()).thenReturn("x");
    when(b.type()).thenReturn("x");

    assertThatThrownBy(
            () ->
                new EventDispatcher(
                    List.of(a, b), mock(TransactionTemplate.class), mapper, Clock.systemUTC(), 5))
        .isInstanceOf(IllegalStateException.class);
  }
}
