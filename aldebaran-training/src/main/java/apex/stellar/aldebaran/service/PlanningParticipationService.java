package apex.stellar.aldebaran.service;

import apex.stellar.aldebaran.model.entities.SessionLog.Source;
import apex.stellar.aldebaran.repository.SessionRepository;
import apex.stellar.aldebaran.security.SessionSecurity;
import apex.stellar.sol.events.contract.ParticipationConfirmed;
import apex.stellar.sol.events.contract.ParticipationRevoked;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Journals pushed by the planning (Rigel, D266 / D270): an athlete present in a class linked to a
 * session gets a {@code PLANNING} journal (participant of the session, D30), withdrawn when they no
 * longer take part. Events are replayed safely: creation finds an existing journal, withdrawal
 * keeps what the athlete made theirs.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlanningParticipationService {

  private final SessionRepository sessionRepository;
  private final SessionLogService sessionLogService;
  private final SessionSecurity sessionSecurity;

  /**
   * Creates the athlete's journal if missing (event {@code rigel.participation.confirmed}).
   *
   * @param event The participation.
   */
  @Transactional
  public void confirmed(ParticipationConfirmed event) {
    sessionRepository
        .findById(event.sessionId())
        .ifPresentOrElse(
            session -> {
              if (!session.covers(event.date())
                  || event.date().isAfter(sessionSecurity.today(session))) {
                log.warn(
                    "Participation in session id={} on {} ignored: outside the session's days",
                    event.sessionId(),
                    event.date());
                return;
              }
              sessionLogService.findOrCreate(
                  session,
                  event.userId(),
                  event.date(),
                  session.getGymId(),
                  event.by(),
                  Source.PLANNING);
            },
            () ->
                log.info(
                    "Participation in deleted session id={} ignored", event.sessionId()));
  }

  /**
   * Withdraws the athlete's planning journal (event {@code rigel.participation.revoked}).
   *
   * @param event The withdrawal.
   */
  @Transactional
  public void revoked(ParticipationRevoked event) {
    sessionLogService.deletePlanningLog(event.userId(), event.sessionId());
  }
}
