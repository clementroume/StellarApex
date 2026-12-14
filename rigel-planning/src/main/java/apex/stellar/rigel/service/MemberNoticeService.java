package apex.stellar.rigel.service;

import apex.stellar.rigel.model.entities.Booking;
import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.sol.events.EventPublisher;
import apex.stellar.sol.events.contract.BookingPromoted;
import apex.stellar.sol.events.contract.EventTypes;
import apex.stellar.sol.events.contract.PlaceFreedForMember;
import apex.stellar.sol.events.contract.SlotCancelledForMember;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The facts Rigel tells its members through Antares (D296, D304), one event per recipient, written
 * in the caller's transaction: a place obtained from the waitlist, a class cancelled, a place freed
 * after the promotion ended. Ids and the box's own texts only, never personal data.
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class MemberNoticeService {

  private final EventPublisher eventPublisher;

  /**
   * A member waiting was given a place.
   *
   * @param slot The class.
   * @param userId The member.
   * @param cancelUntil Box-local end of the free cancellation, null without a deadline.
   * @param withdrawn Their other waitlist entries withdrawn because they overlap.
   */
  public void promoted(Slot slot, Long userId, LocalDateTime cancelUntil, List<Booking> withdrawn) {
    eventPublisher.publish(
        EventTypes.BOOKING_PROMOTED,
        new BookingPromoted(
            userId,
            slot.getGymId(),
            slot.getId(),
            slot.getLocalDate(),
            slot.getStartTime(),
            slot.getTrack().getName(),
            cancelUntil,
            withdrawn.stream()
                .map(Booking::getSlot)
                .map(
                    other ->
                        new BookingPromoted.ClassRef(
                            other.getId(),
                            other.getLocalDate(),
                            other.getStartTime(),
                            other.getTrack().getName()))
                .toList()));
  }

  /**
   * A class was cancelled: tells a member who was booked or waiting.
   *
   * @param slot The class (its note set).
   * @param userId The member.
   * @param waitlisted Whether they were only waiting.
   */
  public void slotCancelled(Slot slot, Long userId, boolean waitlisted) {
    eventPublisher.publish(
        EventTypes.SLOT_CANCELLED_FOR_MEMBER,
        new SlotCancelledForMember(
            userId,
            slot.getGymId(),
            slot.getId(),
            slot.getLocalDate(),
            slot.getStartTime(),
            slot.getTrack().getName(),
            slot.getCancelNote(),
            waitlisted));
  }

  /**
   * A place freed after the promotion ended: tells every member still waiting.
   *
   * @param slot The class.
   * @param waiting The members waiting.
   */
  public void placeFreed(Slot slot, Collection<Long> waiting) {
    for (Long userId : waiting) {
      eventPublisher.publish(
          EventTypes.PLACE_FREED,
          new PlaceFreedForMember(
              userId,
              slot.getGymId(),
              slot.getId(),
              slot.getLocalDate(),
              slot.getStartTime(),
              slot.getTrack().getName()));
    }
  }
}
