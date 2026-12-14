package apex.stellar.rigel.service;

import apex.stellar.rigel.model.entities.Booking;
import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.rigel.repository.BookingRepository;
import apex.stellar.rigel.repository.SlotRepository;
import apex.stellar.sol.events.EventPublisher;
import apex.stellar.sol.events.contract.EventTypes;
import apex.stellar.sol.events.contract.ParticipationConfirmed;
import apex.stellar.sol.events.contract.ParticipationRevoked;
import apex.stellar.sol.events.contract.SessionSlotsChanged;
import java.util.Collection;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The events Rigel sends Aldebaran (D268), written in the caller's transaction: who takes part in a
 * session (its journal, D266) and when its last class ends (its "after" visibility, D271).
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class ParticipationService {

  private final BookingRepository bookingRepository;
  private final SlotRepository slotRepository;
  private final EventPublisher eventPublisher;

  /**
   * A member takes part in the session of a started class: Aldebaran creates their journal if it
   * is missing.
   *
   * @param slot The class (linked).
   * @param userId The member.
   * @param by Who made it so (the member for a presumed presence, the staff member otherwise).
   */
  public void confirm(Slot slot, Long userId, Long by) {
    if (slot.getSessionId() == null) {
      return;
    }
    eventPublisher.publish(
        EventTypes.PARTICIPATION_CONFIRMED,
        new ParticipationConfirmed(
            slot.getSessionId(),
            slot.getGymId(),
            userId,
            slot.getLocalDate(),
            slot.getId(),
            by));
  }

  /**
   * A member no longer takes part in a class of a session: Aldebaran withdraws the journal it
   * created, unless the member still takes part in another started class of the session.
   *
   * @param slot The class they left.
   * @param sessionId The session the class was linked to.
   * @param userId The member.
   */
  public void revoke(Slot slot, Long sessionId, Long userId) {
    if (sessionId == null
        || bookingRepository.isParticipantElsewhere(sessionId, userId, slot.getId())) {
      return;
    }
    eventPublisher.publish(
        EventTypes.PARTICIPATION_REVOKED, new ParticipationRevoked(sessionId, userId, slot.getId()));
  }

  /**
   * Confirms every participant of a started class (it was just opened or linked).
   *
   * @param slot The class.
   */
  public void confirmAll(Slot slot) {
    if (slot.getSessionId() == null) {
      return;
    }
    for (Booking booking : bookingRepository.findBySlotIdOrderByCreatedAtAsc(slot.getId())) {
      if (booking.isParticipant()) {
        confirm(slot, booking.getUserId(), booking.getUserId());
      }
    }
  }

  /**
   * Revokes every participant of a started class from a session (the class was unlinked).
   *
   * @param slot The class.
   * @param sessionId The session it was linked to.
   */
  public void revokeAll(Slot slot, Long sessionId) {
    if (sessionId == null) {
      return;
    }
    for (Booking booking : bookingRepository.findBySlotIdOrderByCreatedAtAsc(slot.getId())) {
      if (booking.isParticipant()) {
        revoke(slot, sessionId, booking.getUserId());
      }
    }
  }

  /**
   * Tells Aldebaran when the last scheduled class of each session ends (null: none left).
   *
   * @param gymId The box.
   * @param sessionIds The sessions whose classes changed.
   */
  public void slotsChanged(Long gymId, Collection<Long> sessionIds) {
    sessionIds.stream()
        .filter(Objects::nonNull)
        .distinct()
        .forEach(
            sessionId ->
                eventPublisher.publish(
                    EventTypes.SESSION_SLOTS_CHANGED,
                    new SessionSlotsChanged(
                        sessionId, gymId, slotRepository.findLastEndOfSession(sessionId))));
  }
}
