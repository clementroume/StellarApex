package apex.stellar.aldebaran.demo;

import apex.stellar.aldebaran.model.entities.Session;
import apex.stellar.aldebaran.repository.SessionRepository;
import apex.stellar.sol.events.EventPublisher;
import apex.stellar.sol.events.contract.EventTypes;
import apex.stellar.sol.events.contract.SessionUpserted;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Announces the demo box's program sessions to the planning (Rigel) at each start: a program seeded
 * before the planning existed, or skipped because it is already there, never sent its events. Rigel
 * upserts its projection, so replaying them is harmless (profile {@code demo} only).
 */
@Slf4j
@Component
@Profile("demo")
@RequiredArgsConstructor
class DemoPlanningAnnouncer {

  /** Far bound that PostgreSQL accepts ({@code LocalDate.MAX} is out of its range). */
  private static final LocalDate NO_END = LocalDate.of(9999, 12, 31);

  private final SessionRepository sessionRepository;
  private final EventPublisher eventPublisher;

  /**
   * Publishes {@code aldebaran.session.upserted} for every session of a program in a box.
   *
   * @param gymId The physical box.
   * @param titlePrefix The program's title prefix.
   */
  @Transactional
  public void announce(Long gymId, String titlePrefix) {
    List<Session> sessions =
        sessionRepository.findByGymIdAndTitleStartingWithAndDateBeforeOrderByDateAscIdAsc(
            gymId, titlePrefix, NO_END);
    for (Session session : sessions) {
      eventPublisher.publish(
          EventTypes.SESSION_UPSERTED,
          new SessionUpserted(
              session.getId(),
              session.getGymId(),
              session.getType().name(),
              session.getDiscipline().name(),
              session.getDate(),
              session.getEndDate(),
              session.getTitle()));
    }
    log.info("Demo planning: {} sessions of '{}' announced", sessions.size(), titlePrefix);
  }
}
