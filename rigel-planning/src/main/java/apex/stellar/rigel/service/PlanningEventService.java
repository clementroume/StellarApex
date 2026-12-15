package apex.stellar.rigel.service;

import apex.stellar.rigel.model.entities.Booking;
import apex.stellar.rigel.model.entities.RecurringSlot;
import apex.stellar.rigel.model.entities.SessionRef;
import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.rigel.model.enums.BookingStatus;
import apex.stellar.rigel.model.enums.CancelReason;
import apex.stellar.rigel.model.enums.Discipline;
import apex.stellar.rigel.model.enums.SessionLink;
import apex.stellar.rigel.model.enums.SessionType;
import apex.stellar.rigel.repository.BookingRepository;
import apex.stellar.rigel.repository.GymPlanningSettingsRepository;
import apex.stellar.rigel.repository.MemberPlanRepository;
import apex.stellar.rigel.repository.PlanRepository;
import apex.stellar.rigel.repository.RecurringSlotRepository;
import apex.stellar.rigel.repository.SessionRefRepository;
import apex.stellar.rigel.repository.SlotRepository;
import apex.stellar.rigel.repository.TrackRepository;
import apex.stellar.sol.events.contract.GymDeleted;
import apex.stellar.sol.events.contract.GymZoneChanged;
import apex.stellar.sol.events.contract.MembershipEnded;
import apex.stellar.sol.events.contract.SessionDeleted;
import apex.stellar.sol.events.contract.SessionUpserted;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What Rigel does with the events of Aldebaran and Antares (D268), inside the transaction of the
 * sol-commons dispatcher (deduplicated, redelivered on failure).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class PlanningEventService {

  private final SessionRefRepository sessionRefRepository;
  private final SlotRepository slotRepository;
  private final BookingRepository bookingRepository;
  private final RecurringSlotRepository recurringSlotRepository;
  private final SessionLinkService sessionLinkService;
  private final ParticipationService participationService;
  private final ApplicationEventPublisher events;
  private final GymFactsService gymFactsService;
  private final PlanService planService;
  private final TrackRepository trackRepository;
  private final PlanRepository planRepository;
  private final MemberPlanRepository memberPlanRepository;
  private final GymPlanningSettingsRepository settingsRepository;
  private final Clock clock;

  /**
   * A box session was created or changed: the projection follows, and the links of the classes of
   * its old and new days are recomputed (a manual link stays while the session still covers the
   * class's day).
   *
   * @param event The session.
   */
  public void sessionUpserted(SessionUpserted event) {
    SessionType type = parse(SessionType.class, event.sessionType());
    Discipline discipline = parse(Discipline.class, event.discipline());
    SessionRef ref = sessionRefRepository.findById(event.sessionId()).orElse(null);
    LocalDate from = event.date();
    LocalDate to = event.endDate();
    if (ref == null) {
      ref = SessionRef.builder().sessionId(event.sessionId()).build();
    } else {
      from = min(from, ref.getDate());
      to = max(to, ref.getEndDate());
    }
    ref.setGymId(event.gymId());
    ref.setSessionType(type);
    ref.setDiscipline(discipline);
    ref.setDate(event.date());
    ref.setEndDate(event.endDate());
    ref.setTitle(event.title());
    sessionRefRepository.saveAndFlush(ref);

    Map<Long, Slot> slots = new LinkedHashMap<>();
    slotRepository.findForLinking(event.gymId(), from, to).forEach(s -> slots.put(s.getId(), s));
    slotRepository.findBySessionId(event.sessionId()).forEach(s -> slots.put(s.getId(), s));
    LocalDate first = from;
    LocalDate last = to;
    for (Slot s : slots.values()) {
      first = min(first, s.getLocalDate());
      last = max(last, s.getLocalDate());
    }
    List<SessionRef> refs = sessionRefRepository.findCovering(event.gymId(), first, last);
    Set<Long> affected = new HashSet<>();
    affected.add(event.sessionId());
    List<Slot> auto = new ArrayList<>();
    for (Slot slot : slots.values()) {
      if (slot.getSessionLink() == SessionLink.MANUAL) {
        if (Objects.equals(slot.getSessionId(), event.sessionId())
            && !ref.covers(slot.getLocalDate())) {
          sessionLinkService.relink(slot, null, SessionLink.NONE, true, affected);
        }
      } else {
        auto.add(slot);
      }
    }
    sessionLinkService.recomputeAuto(auto, refs, affected);
    slotRepository.flush();
    participationService.slotsChanged(event.gymId(), affected);
  }

  /**
   * A box session was deleted: its classes are unlinked (manual links included) and linked again
   * automatically when another session is now the single candidate.
   *
   * @param event The session.
   */
  public void sessionDeleted(SessionDeleted event) {
    sessionRefRepository.deleteById(event.sessionId());
    sessionRefRepository.flush();
    List<Slot> slots = slotRepository.findBySessionId(event.sessionId());
    Set<Long> affected = new HashSet<>();
    for (Slot slot : slots) {
      sessionLinkService.relink(slot, null, SessionLink.NONE, false, affected);
    }
    if (!slots.isEmpty()) {
      LocalDate from = slots.stream().map(Slot::getLocalDate).min(LocalDate::compareTo).orElseThrow();
      LocalDate to = slots.stream().map(Slot::getLocalDate).max(LocalDate::compareTo).orElseThrow();
      sessionLinkService.recomputeAuto(
          slots, sessionRefRepository.findCovering(event.gymId(), from, to), affected);
    }
    affected.remove(event.sessionId());
    slotRepository.flush();
    participationService.slotsChanged(event.gymId(), affected);
  }

  /**
   * A membership ended (inactive, banned, box deleted): the member's places and waitlist entries
   * in the classes not begun are cancelled (a freed place goes to the waitlist), and they no longer coach any class not begun nor the recurring week.
   *
   * @param event The membership.
   */
  public void membershipEnded(MembershipEnded event) {
    Instant now = clock.instant();
    // A deleted box frees no place: no promotion nor notice for classes about to go (D315)
    boolean boxDeleted = "DELETED".equals(event.status());
    for (Booking booking :
        bookingRepository.findUpcomingBooked(event.gymId(), event.userId(), now)) {
      if (booking.isBooked() && !boxDeleted) {
        events.publishEvent(PlaceFreed.mark(booking.getSlot(), now));
      }
      booking.setStatus(BookingStatus.CANCELLED);
      booking.setCancelReason(CancelReason.MEMBERSHIP_ENDED);
      booking.setUpdatedAt(now);
    }
    for (Slot slot : slotRepository.findUpcomingOfGym(event.gymId(), now)) {
      if (Objects.equals(slot.getCoachId(), event.userId())) {
        slot.setCoachId(null);
      }
    }
    for (RecurringSlot row :
        recurringSlotRepository.findByGymIdAndCoachId(event.gymId(), event.userId())) {
      row.setCoachId(null);
    }
    // The member's plans end (UTC day: the box may be gone, its zone unknown)
    planService.endMemberPlans(
        event.gymId(), event.userId(), LocalDate.now(clock.withZone(ZoneOffset.UTC)));
    log.info(
        "Membership ended (gym {}, user {}, {}): planning cleaned",
        event.gymId(),
        event.userId(),
        event.status());
  }

  /**
   * A box changed its zone (D267): the cache is emptied and the classes not begun keep their local
   * time in the new zone.
   *
   * @param event The box and its zone.
   */
  public void gymZoneChanged(GymZoneChanged event) {
    gymFactsService.evict(event.gymId());
    ZoneId zone = ZoneId.of(event.timeZone());
    Set<Long> affected = new HashSet<>();
    for (Slot slot : slotRepository.findUpcomingOfGym(event.gymId(), clock.instant())) {
      Duration duration = Duration.between(slot.getStartsAt(), slot.getEndsAt());
      Instant startsAt = Recurrence.instantOf(slot.getLocalDate(), slot.getStartTime(), zone);
      slot.setStartsAt(startsAt);
      slot.setEndsAt(startsAt.plus(duration));
      if (slot.getSessionId() != null) {
        affected.add(slot.getSessionId());
      }
    }
    slotRepository.flush();
    participationService.slotsChanged(event.gymId(), affected);
  }

  /**
   * A box was deleted (D315): its planning goes with it, past classes and attendance included. The
   * {@code membership.ended} of its members may arrive before or after: either way they find
   * nothing left to cancel.
   *
   * @param event The box.
   */
  public void gymDeleted(GymDeleted event) {
    Long gymId = event.gymId();
    memberPlanRepository.deleteAllOfGym(gymId);
    planRepository.deleteAllOfGym(gymId);
    slotRepository.deleteAllOfGym(gymId);
    recurringSlotRepository.deleteAllOfGym(gymId);
    trackRepository.deleteAllOfGym(gymId);
    settingsRepository.deleteAllOfGym(gymId);
    sessionRefRepository.deleteAllOfGym(gymId);
    gymFactsService.evict(gymId);
    log.info("Planning of deleted box {} removed", gymId);
  }

  private static <E extends Enum<E>> E parse(Class<E> type, String value) {
    return Enum.valueOf(type, value);
  }

  private static LocalDate min(LocalDate a, LocalDate b) {
    return a.isBefore(b) ? a : b;
  }

  private static LocalDate max(LocalDate a, LocalDate b) {
    return a.isAfter(b) ? a : b;
  }
}
