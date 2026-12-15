package apex.stellar.aldebaran.config;

import apex.stellar.aldebaran.service.GymDeletionService;
import apex.stellar.aldebaran.service.GymFactsService;
import apex.stellar.aldebaran.service.PlanningParticipationService;
import apex.stellar.aldebaran.service.SessionService;
import apex.stellar.sol.events.EventHandler;
import apex.stellar.sol.events.contract.EventTypes;
import apex.stellar.sol.events.contract.GymDeleted;
import apex.stellar.sol.events.contract.GymZoneChanged;
import apex.stellar.sol.events.contract.ParticipationConfirmed;
import apex.stellar.sol.events.contract.ParticipationRevoked;
import apex.stellar.sol.events.contract.SessionSlotsChanged;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/**
 * Events Aldebaran consumes (queue {@code aldebaran.events}, sol-commons, D268): the planning's
 * classes and participations (Rigel), the gym time zone (Antares). Each runs once, in a
 * transaction.
 */
@Configuration
public class PlanningEventsConfig {

  /**
   * @param sessions Session service.
   * @param mapper JSON mapper.
   * @return Handler of {@code rigel.session.slots-changed}: opening of {@code AFTER} content.
   */
  @Bean
  public EventHandler slotsChangedHandler(SessionService sessions, JsonMapper mapper) {
    return EventHandler.of(
        EventTypes.SESSION_SLOTS_CHANGED,
        event -> {
          SessionSlotsChanged payload = event.payloadAs(SessionSlotsChanged.class, mapper);
          sessions.applyPlannedUntil(payload.sessionId(), payload.lastSlotEndsAt());
        });
  }

  /**
   * @param participations Planning journals.
   * @param mapper JSON mapper.
   * @return Handler of {@code rigel.participation.confirmed}: journal created if missing.
   */
  @Bean
  public EventHandler participationConfirmedHandler(
      PlanningParticipationService participations, JsonMapper mapper) {
    return EventHandler.of(
        EventTypes.PARTICIPATION_CONFIRMED,
        event -> participations.confirmed(event.payloadAs(ParticipationConfirmed.class, mapper)));
  }

  /**
   * @param participations Planning journals.
   * @param mapper JSON mapper.
   * @return Handler of {@code rigel.participation.revoked}: planning journal withdrawn.
   */
  @Bean
  public EventHandler participationRevokedHandler(
      PlanningParticipationService participations, JsonMapper mapper) {
    return EventHandler.of(
        EventTypes.PARTICIPATION_REVOKED,
        event -> participations.revoked(event.payloadAs(ParticipationRevoked.class, mapper)));
  }

  /**
   * @param gymFacts Cached gym facts.
   * @param mapper JSON mapper.
   * @return Handler of {@code antares.gym.zone-changed}: cached zone forgotten.
   */
  @Bean
  public EventHandler gymZoneChangedHandler(GymFactsService gymFacts, JsonMapper mapper) {
    return EventHandler.of(
        EventTypes.GYM_ZONE_CHANGED,
        event -> gymFacts.evict(event.payloadAs(GymZoneChanged.class, mapper).gymId()));
  }

  /**
   * @param deletions Gym deletion effects.
   * @param mapper JSON mapper.
   * @return Handler of {@code antares.gym.deleted}: the gym's training data deleted (D315).
   */
  @Bean
  public EventHandler gymDeletedHandler(GymDeletionService deletions, JsonMapper mapper) {
    return EventHandler.of(
        EventTypes.GYM_DELETED,
        event -> deletions.gymDeleted(event.payloadAs(GymDeleted.class, mapper).gymId()));
  }
}
