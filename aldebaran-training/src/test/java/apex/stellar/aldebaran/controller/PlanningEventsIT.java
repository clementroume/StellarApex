package apex.stellar.aldebaran.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import apex.stellar.aldebaran.config.BaseIntegrationTest;
import apex.stellar.aldebaran.model.entities.Session;
import apex.stellar.aldebaran.model.entities.Session.Discipline;
import apex.stellar.aldebaran.model.entities.Session.SessionType;
import apex.stellar.aldebaran.model.entities.Session.VisibilityPolicy;
import apex.stellar.aldebaran.model.entities.SessionLog;
import apex.stellar.aldebaran.repository.SessionLogRepository;
import apex.stellar.aldebaran.repository.SessionRepository;
import apex.stellar.sol.events.EventPublisher;
import apex.stellar.sol.events.contract.EventTypes;
import apex.stellar.sol.events.contract.ParticipationConfirmed;
import apex.stellar.sol.events.contract.ParticipationRevoked;
import apex.stellar.sol.events.contract.SessionSlotsChanged;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Events of the planning (Rigel) through the broker (D268, D270): the "after" opening follows the
 * last class, a presence creates the athlete's journal, an absence withdraws it.
 */
class PlanningEventsIT extends BaseIntegrationTest {

  private static final long GYM = 10L;
  private static final long ATHLETE = 3L;
  private static final long COACH = 2L;

  @Autowired private SessionRepository sessionRepository;
  @Autowired private SessionLogRepository sessionLogRepository;
  @Autowired private EventPublisher eventPublisher;
  @Autowired private TransactionTemplate transactionTemplate;

  private void publish(String type, Object payload) {
    transactionTemplate.executeWithoutResult(tx -> eventPublisher.publish(type, payload));
  }

  @Test
  void planningEventsReachTheSession() {
    LocalDate today = LocalDate.now(ZoneId.of("Europe/Paris"));
    Session session =
        sessionRepository.save(
            Session.builder()
                .type(SessionType.WOD)
                .discipline(Discipline.CROSSFIT)
                .date(today)
                .endDate(today)
                .gymId(GYM)
                .authorId(1L)
                .visibilityPolicy(VisibilityPolicy.AFTER)
                .build());
    long id = session.getId();

    Instant lastEnd = Instant.now().plus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
    publish(EventTypes.SESSION_SLOTS_CHANGED, new SessionSlotsChanged(id, GYM, lastEnd));
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(
            () ->
                assertThat(sessionRepository.findById(id).orElseThrow().getPlannedUntil())
                    .isEqualTo(lastEnd));

    publish(
        EventTypes.PARTICIPATION_CONFIRMED,
        new ParticipationConfirmed(id, GYM, ATHLETE, today, 42L, COACH));
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(
            () ->
                assertThat(sessionLogRepository.findByUserIdAndSessionId(ATHLETE, id))
                    .get()
                    .extracting(SessionLog::getSource)
                    .isEqualTo(SessionLog.Source.PLANNING));

    publish(EventTypes.PARTICIPATION_REVOKED, new ParticipationRevoked(id, ATHLETE, 42L));
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(
            () -> assertThat(sessionLogRepository.findByUserIdAndSessionId(ATHLETE, id)).isEmpty());
  }
}
