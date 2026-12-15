package apex.stellar.rigel.config;

import apex.stellar.rigel.service.PlanningEventService;
import apex.stellar.sol.events.EventHandler;
import apex.stellar.sol.events.contract.EventTypes;
import apex.stellar.sol.events.contract.GymDeleted;
import apex.stellar.sol.events.contract.GymZoneChanged;
import apex.stellar.sol.events.contract.MembershipEnded;
import apex.stellar.sol.events.contract.SessionDeleted;
import apex.stellar.sol.events.contract.SessionUpserted;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/**
 * Events Rigel consumes (D268): Aldebaran's box sessions, Antares' ended memberships and zone
 * changes. Each handler runs in the transaction of the sol-commons dispatcher.
 */
@Configuration
public class PlanningEventsConfig {

  /**
   * @param service The event effects.
   * @param mapper The JSON mapper.
   * @return Handler of {@code aldebaran.session.upserted}.
   */
  @Bean
  EventHandler sessionUpsertedHandler(PlanningEventService service, JsonMapper mapper) {
    return EventHandler.of(
        EventTypes.SESSION_UPSERTED,
        e -> service.sessionUpserted(e.payloadAs(SessionUpserted.class, mapper)));
  }

  /**
   * @param service The event effects.
   * @param mapper The JSON mapper.
   * @return Handler of {@code aldebaran.session.deleted}.
   */
  @Bean
  EventHandler sessionDeletedHandler(PlanningEventService service, JsonMapper mapper) {
    return EventHandler.of(
        EventTypes.SESSION_DELETED,
        e -> service.sessionDeleted(e.payloadAs(SessionDeleted.class, mapper)));
  }

  /**
   * @param service The event effects.
   * @param mapper The JSON mapper.
   * @return Handler of {@code antares.membership.ended}.
   */
  @Bean
  EventHandler membershipEndedHandler(PlanningEventService service, JsonMapper mapper) {
    return EventHandler.of(
        EventTypes.MEMBERSHIP_ENDED,
        e -> service.membershipEnded(e.payloadAs(MembershipEnded.class, mapper)));
  }

  /**
   * @param service The event effects.
   * @param mapper The JSON mapper.
   * @return Handler of {@code antares.gym.zone-changed}.
   */
  @Bean
  EventHandler gymZoneChangedHandler(PlanningEventService service, JsonMapper mapper) {
    return EventHandler.of(
        EventTypes.GYM_ZONE_CHANGED,
        e -> service.gymZoneChanged(e.payloadAs(GymZoneChanged.class, mapper)));
  }

  /**
   * @param service The event effects.
   * @param mapper The JSON mapper.
   * @return Handler of {@code antares.gym.deleted}.
   */
  @Bean
  EventHandler gymDeletedHandler(PlanningEventService service, JsonMapper mapper) {
    return EventHandler.of(
        EventTypes.GYM_DELETED, e -> service.gymDeleted(e.payloadAs(GymDeleted.class, mapper)));
  }
}
