package apex.stellar.rigel.service;

import apex.stellar.rigel.client.AntaresClient.GymFacts;
import apex.stellar.rigel.dto.BookingResponse;
import apex.stellar.rigel.dto.SessionLinkRequest;
import apex.stellar.rigel.dto.SlotDetailResponse;
import apex.stellar.rigel.dto.SlotRequest;
import apex.stellar.rigel.dto.SlotResponse;
import apex.stellar.rigel.dto.SlotUpdateRequest;
import apex.stellar.rigel.exception.InvalidPlanningException;
import apex.stellar.rigel.mapper.PlanningMapper;
import apex.stellar.rigel.model.entities.Booking;
import apex.stellar.rigel.model.entities.SessionRef;
import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.rigel.model.entities.Track;
import apex.stellar.rigel.model.enums.BookingStatus;
import apex.stellar.rigel.model.enums.CancelReason;
import apex.stellar.rigel.model.enums.SessionLink;
import apex.stellar.rigel.model.enums.SlotStatus;
import apex.stellar.rigel.repository.BookingRepository;
import apex.stellar.rigel.repository.SessionRefRepository;
import apex.stellar.rigel.repository.SlotRepository;
import apex.stellar.rigel.repository.TrackRepository;
import apex.stellar.rigel.security.PlanningSecurity;
import apex.stellar.sol.identity.StellarPrincipal;
import apex.stellar.sol.problem.DataConflictException;
import apex.stellar.sol.problem.ResourceNotFoundException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dated classes (D265): lists, one-off classes, exceptions (time, coach, capacity, note),
 * cancellation, deletion of an unbooked one-off, and the link to a session (D276).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SlotService {

  /** Longest period a list of classes covers. */
  public static final int MAX_LIST_DAYS = 31;

  private final SlotRepository slotRepository;
  private final TrackRepository trackRepository;
  private final BookingRepository bookingRepository;
  private final SessionRefRepository sessionRefRepository;
  private final GymFactsService gymFactsService;
  private final MemberCheckService memberCheckService;
  private final SessionLinkService sessionLinkService;
  private final ParticipationService participationService;
  private final MemberNoticeService memberNoticeService;
  private final SlotViewService slotViewService;
  private final ApplicationEventPublisher events;
  private final PlanningSecurity security;
  private final Clock clock;

  /**
   * Classes of a box over local days (31 at most).
   *
   * @param gymId The box.
   * @param from First day.
   * @param to Last day.
   * @param principal The caller.
   * @return The classes in time order.
   */
  @Transactional(readOnly = true)
  public List<SlotResponse> list(
      Long gymId, LocalDate from, LocalDate to, StellarPrincipal principal) {
    if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= MAX_LIST_DAYS) {
      throw new InvalidPlanningException("error.slot.period.invalid", MAX_LIST_DAYS);
    }
    return slotViewService.toResponses(
        slotRepository.findByGymBetween(gymId, from, to), principal);
  }

  /**
   * A class, with who is booked for staff only (D282).
   *
   * @param id The class.
   * @param principal The caller.
   * @return Its detail.
   */
  @Transactional(readOnly = true)
  public SlotDetailResponse detail(Long id, StellarPrincipal principal) {
    Slot slot = findSlot(id);
    SlotResponse response = slotViewService.toResponse(slot, principal);
    if (!security.isStaff(slot.getGymId(), principal)) {
      return new SlotDetailResponse(response, null);
    }
    Instant now = clock.instant();
    Map<Long, Integer> positions = new HashMap<>();
    List<Booking> waitlist = bookingRepository.findWaitlist(id);
    for (int i = 0; i < waitlist.size(); i++) {
      positions.put(waitlist.get(i).getId(), i + 1);
    }
    List<BookingResponse> bookings =
        bookingRepository.findBySlotIdOrderByCreatedAtAsc(id).stream()
            .map(b -> PlanningMapper.toResponse(b, slot, now, positions.get(b.getId())))
            .toList();
    return new SlotDetailResponse(response, bookings);
  }

  /**
   * Adds a one-off class.
   *
   * @param gymId The box.
   * @param request The class.
   * @param principal The caller.
   * @return The class.
   */
  public SlotResponse create(Long gymId, SlotRequest request, StellarPrincipal principal) {
    GymFacts facts = gymFactsService.factsOf(gymId);
    GymFactsService.requirePhysical(facts);
    Track track = activeTrack(gymId, request.trackId());
    memberCheckService.requireCoach(gymId, request.coachId());
    Instant startsAt =
        Recurrence.instantOf(request.date(), request.startTime(), ZoneId.of(facts.timeZone()));
    if (!startsAt.isAfter(clock.instant())) {
      throw new InvalidPlanningException("error.slot.past");
    }
    Slot slot =
        Slot.builder()
            .gymId(gymId)
            .track(track)
            .localDate(request.date())
            .startTime(request.startTime())
            .startsAt(startsAt)
            .endsAt(startsAt.plusSeconds(60L * request.durationMinutes()))
            .capacity(request.capacity())
            .coachId(request.coachId())
            .build();
    Set<Long> affected = new HashSet<>();
    sessionLinkService.recomputeAuto(
        List.of(slot), sessionRefRepository.findCovering(gymId, request.date(), request.date()),
        affected);
    slotRepository.save(slot);
    participationService.slotsChanged(gymId, affected);
    return slotViewService.toResponse(slot, principal);
  }

  /**
   * Changes one class. Time, duration and capacity only before it starts (409 afterwards); the
   * coach and the note at any time.
   *
   * @param id The class.
   * @param request The changes.
   * @param principal The caller.
   * @return The class.
   */
  public SlotResponse update(Long id, SlotUpdateRequest request, StellarPrincipal principal) {
    Slot slot = findSlot(id);
    if (!slot.isScheduled()) {
      throw new DataConflictException("error.slot.cancelled");
    }
    Instant now = clock.instant();
    boolean timing =
        request.startTime() != null || request.durationMinutes() != null || request.capacity() != null;
    if (timing && slot.hasStarted(now)) {
      throw new DataConflictException("error.slot.started");
    }
    if (request.startTime() != null || request.durationMinutes() != null) {
      ZoneId zone = ZoneId.of(gymFactsService.factsOf(slot.getGymId()).timeZone());
      long minutes =
          request.durationMinutes() != null
              ? request.durationMinutes()
              : Duration.between(slot.getStartsAt(), slot.getEndsAt()).toMinutes();
      if (request.startTime() != null) {
        Instant startsAt = Recurrence.instantOf(slot.getLocalDate(), request.startTime(), zone);
        if (!startsAt.isAfter(now)) {
          throw new InvalidPlanningException("error.slot.past");
        }
        slot.setStartTime(request.startTime());
        slot.setStartsAt(startsAt);
      }
      slot.setEndsAt(slot.getStartsAt().plusSeconds(60L * minutes));
    }
    if (request.capacity() != null) {
      if (request.capacity() > slot.getCapacity()) {
        events.publishEvent(new PlaceFreed(slot.getId()));
      }
      slot.setCapacity(request.capacity());
    }
    if (request.removeCoach()) {
      slot.setCoachId(null);
    } else if (request.coachId() != null) {
      memberCheckService.requireCoach(slot.getGymId(), request.coachId());
      slot.setCoachId(request.coachId());
    }
    if (request.note() != null) {
      slot.setCancelNote(request.note().isBlank() ? null : request.note().strip());
    }
    slotRepository.flush();
    participationService.slotsChanged(slot.getGymId(), sessionOf(slot));
    return slotViewService.toResponse(slot, principal);
  }

  /**
   * Cancels a class before it starts; its bookings are cancelled with it.
   *
   * @param id The class.
   * @param note Why, or null.
   * @param principal The caller.
   * @return The class.
   */
  public SlotResponse cancel(Long id, String note, StellarPrincipal principal) {
    Slot slot = findSlot(id);
    if (!slot.isScheduled()) {
      throw new DataConflictException("error.slot.cancelled");
    }
    if (slot.hasStarted(clock.instant())) {
      throw new DataConflictException("error.slot.started");
    }
    cancelSlot(slot, note);
    slotRepository.flush();
    participationService.slotsChanged(slot.getGymId(), sessionOf(slot));
    return slotViewService.toResponse(slot, principal);
  }

  /**
   * Marks a class, its bookings and its waitlist cancelled and tells each of those members (the
   * caller publishes the session change).
   *
   * @param slot The class (not begun).
   * @param note Why, or null.
   */
  void cancelSlot(Slot slot, String note) {
    slot.setStatus(SlotStatus.CANCELLED);
    slot.setCancelNote(note == null || note.isBlank() ? null : note.strip());
    Instant now = clock.instant();
    for (Booking booking : bookingRepository.findBySlotIdOrderByCreatedAtAsc(slot.getId())) {
      if (booking.isBooked() || booking.isWaitlisted()) {
        memberNoticeService.slotCancelled(slot, booking.getUserId(), booking.isWaitlisted());
        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelReason(CancelReason.SLOT_CANCELLED);
        booking.setUpdatedAt(now);
      }
    }
  }

  /**
   * Deletes a one-off class nobody booked, waits for or cancelled late; any other class is cancelled
   * instead (409).
   *
   * @param id The class.
   */
  public void delete(Long id) {
    Slot slot = findSlot(id);
    if (slot.getRecurringSlot() != null) {
      throw new DataConflictException("error.slot.recurring");
    }
    // A late cancellation is a missed class (D293): deleting the class would erase it
    if (bookingRepository.countKept(id) > 0) {
      throw new DataConflictException("error.slot.booked");
    }
    if (slot.hasStarted(clock.instant())) {
      throw new DataConflictException("error.slot.started");
    }
    Set<Long> affected = sessionOf(slot);
    slotRepository.delete(slot);
    slotRepository.flush();
    participationService.slotsChanged(slot.getGymId(), affected);
  }

  /**
   * Links a class to a session by hand, or back to the automatic link (D276). A started class moves
   * its participants' journals.
   *
   * @param id The class.
   * @param request The session, none, or automatic.
   * @param principal The caller.
   * @return The class.
   */
  public SlotResponse link(Long id, SessionLinkRequest request, StellarPrincipal principal) {
    Slot slot = findSlot(id);
    if (!slot.isScheduled()) {
      throw new DataConflictException("error.slot.cancelled");
    }
    Set<Long> affected = new HashSet<>();
    List<SessionRef> refs =
        sessionRefRepository.findCovering(slot.getGymId(), slot.getLocalDate(), slot.getLocalDate());
    if (request.automatic()) {
      slot.setSessionLink(SessionLink.AUTO);
      sessionLinkService.recomputeAuto(List.of(slot), refs, affected);
    } else if (request.sessionId() == null) {
      sessionLinkService.relink(slot, null, SessionLink.MANUAL, true, affected);
    } else {
      boolean known =
          refs.stream().anyMatch(r -> r.getSessionId().equals(request.sessionId()));
      if (!known) {
        throw new InvalidPlanningException("error.slot.session.invalid");
      }
      sessionLinkService.relink(slot, request.sessionId(), SessionLink.MANUAL, true, affected);
    }
    slotRepository.flush();
    participationService.slotsChanged(slot.getGymId(), affected);
    return slotViewService.toResponse(slot, principal);
  }

  /**
   * The box of a class, for the rights (null when it does not exist: the service answers 404).
   *
   * @param id The class.
   * @return Its box, or null.
   */
  @Transactional(readOnly = true)
  public Long gymOfSlot(Long id) {
    return slotRepository.findById(id).map(Slot::getGymId).orElse(null);
  }

  /**
   * A track of the box, not archived, for a new class.
   *
   * @param gymId The box.
   * @param trackId The track.
   * @return The track.
   */
  @Transactional(readOnly = true)
  public Track activeTrack(Long gymId, Long trackId) {
    return trackRepository
        .findById(trackId)
        .filter(t -> t.getGymId().equals(gymId) && t.getArchivedAt() == null)
        .orElseThrow(() -> new InvalidPlanningException("error.slot.track.invalid"));
  }

  private Slot findSlot(Long id) {
    return slotRepository
        .findById(id)
        .orElseThrow(() -> new ResourceNotFoundException("error.slot.not.found", id));
  }

  private static Set<Long> sessionOf(Slot slot) {
    Set<Long> ids = new HashSet<>();
    if (slot.getSessionId() != null) {
      ids.add(slot.getSessionId());
    }
    return ids;
  }
}
