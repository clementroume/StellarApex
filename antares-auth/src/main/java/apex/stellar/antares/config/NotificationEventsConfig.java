package apex.stellar.antares.config;

import apex.stellar.antares.model.NotificationKind;
import apex.stellar.antares.service.NotificationService;
import apex.stellar.sol.events.EventEnvelope;
import apex.stellar.sol.events.EventHandler;
import apex.stellar.sol.events.contract.BookingPromoted;
import apex.stellar.sol.events.contract.EventTypes;
import apex.stellar.sol.events.contract.PlaceFreedForMember;
import apex.stellar.sol.events.contract.SlotCancelledForMember;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Events Antares consumes (D304): Rigel's notices to its members, turned into notifications
 * (D307). Each handler runs in the transaction of the sol-commons dispatcher, which binds the queue
 * {@code antares.events} to these types.
 */
@Configuration
public class NotificationEventsConfig {

  private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {};

  /**
   * @param service The notification centre.
   * @param mapper The JSON mapper.
   * @return Handler of {@code rigel.booking.promoted}.
   */
  @Bean
  EventHandler bookingPromotedHandler(NotificationService service, JsonMapper mapper) {
    return EventHandler.of(
        EventTypes.BOOKING_PROMOTED,
        e -> {
          BookingPromoted p = e.payloadAs(BookingPromoted.class, mapper);
          record(service, mapper, e, p.userId(), p.gymId(), p.slotId(),
              NotificationKind.BOOKING_PROMOTED);
        });
  }

  /**
   * @param service The notification centre.
   * @param mapper The JSON mapper.
   * @return Handler of {@code rigel.slot.cancelled-for-member}.
   */
  @Bean
  EventHandler slotCancelledHandler(NotificationService service, JsonMapper mapper) {
    return EventHandler.of(
        EventTypes.SLOT_CANCELLED_FOR_MEMBER,
        e -> {
          SlotCancelledForMember p = e.payloadAs(SlotCancelledForMember.class, mapper);
          record(service, mapper, e, p.userId(), p.gymId(), p.slotId(),
              NotificationKind.SLOT_CANCELLED);
        });
  }

  /**
   * @param service The notification centre.
   * @param mapper The JSON mapper.
   * @return Handler of {@code rigel.slot.place-freed}.
   */
  @Bean
  EventHandler placeFreedHandler(NotificationService service, JsonMapper mapper) {
    return EventHandler.of(
        EventTypes.PLACE_FREED,
        e -> {
          PlaceFreedForMember p = e.payloadAs(PlaceFreedForMember.class, mapper);
          record(service, mapper, e, p.userId(), p.gymId(), p.slotId(),
              NotificationKind.PLACE_FREED);
        });
  }

  /** The payload, checked against its contract above, is kept as the notification's data. */
  private static void record(
      NotificationService service,
      JsonMapper mapper,
      EventEnvelope event,
      long userId,
      long gymId,
      long slotId,
      NotificationKind kind) {
    service.record(
        event.id(),
        userId,
        kind,
        gymId,
        NotificationService.dataOf(mapper.convertValue(event.payload(), MAP)),
        "/box/schedule/classes/" + slotId);
  }
}
