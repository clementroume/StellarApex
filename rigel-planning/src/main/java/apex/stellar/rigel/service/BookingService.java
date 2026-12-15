package apex.stellar.rigel.service;

import apex.stellar.rigel.client.AntaresClient.GymFacts;
import apex.stellar.rigel.dto.SlotDetailResponse;
import apex.stellar.rigel.dto.SlotResponse;
import apex.stellar.rigel.exception.BookingRefusedException;
import apex.stellar.rigel.model.entities.Booking;
import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.rigel.model.enums.Attendance;
import apex.stellar.rigel.model.enums.BookingSource;
import apex.stellar.rigel.model.enums.BookingStatus;
import apex.stellar.rigel.model.enums.CancelReason;
import apex.stellar.rigel.repository.BookingRepository;
import apex.stellar.rigel.repository.SlotRepository;
import apex.stellar.rigel.security.PlanningSecurity;
import apex.stellar.rigel.service.BookingRules.Refusal;
import apex.stellar.sol.identity.StellarPrincipal;
import apex.stellar.sol.problem.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import apex.stellar.rigel.dto.MissedClassesResponse;
import apex.stellar.rigel.mapper.PlanningMapper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import apex.stellar.rigel.exception.InvalidPlanningException;

/**
 * Bookings and attendance (D265, D266). A member books for themselves within the window, with a
 * free place and no overlapping class; staff add any member of the box (full or started class
 * included: a walk-in), remove them and take attendance.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class BookingService {

  /** Days of missed classes shown to a member. */
  static final int MISSED_DAYS = 90;

  private final BookingRepository bookingRepository;
  private final SlotRepository slotRepository;
  private final GymFactsService gymFactsService;
  private final PlanningSettingsService settingsService;
  private final MemberCheckService memberCheckService;
  private final ParticipationService participationService;
  private final SlotService slotService;
  private final SlotViewService slotViewService;
  private final StrikeService strikeService;
  private final PlanService planService;
  private final ApplicationEventPublisher events;
  private final PlanningSecurity security;
  private final Clock clock;

  /**
   * Books a class: for oneself, or for a member when the caller is staff.
   *
   * @param slotId The class.
   * @param userId The member booked by staff, or null for oneself.
   * @param principal The caller.
   * @return The class, with who is booked for staff.
   */
  public SlotDetailResponse book(Long slotId, Long userId, StellarPrincipal principal) {
    Long gymId = gymOf(slotId);
    if (userId == null || userId.equals(principal.getId())) {
      bookSelf(slotId, gymId, principal);
    } else {
      bookForMember(slotId, gymId, userId, principal);
    }
    return slotService.detail(slotId, principal);
  }

  private void bookSelf(Long slotId, Long gymId, StellarPrincipal principal) {
    if (!principal.isMemberOf(gymId)) {
      throw new AccessDeniedException("Not a member of the box");
    }
    Long userId = principal.getId();
    bookingRepository.lockMember(userId);
    Slot slot = lockSlot(slotId);
    Booking existing = bookingRepository.findBySlotIdAndUserId(slotId, userId).orElse(null);
    if (existing != null && existing.isBooked()) {
      return;
    }
    GymFacts facts = gymFactsService.factsOf(gymId);
    BookingSettings settings = settingsService.settingsOf(gymId);
    Instant now = clock.instant();
    LocalDate today = GymFactsService.today(facts, clock);
    Refusal refusal =
        BookingRules.checkSelf(
            slot.getStatus(),
            slot.getStartsAt(),
            slot.getLocalDate(),
            now,
            today,
            settings.bookingWindowDays(),
            bookingRepository.countBooked(slotId),
            slot.getCapacity());
    if (refusal != null) {
      throw refused(refusal);
    }
    if (WaitlistRules.placeHeld(
        slot.getPromotionDueAt(),
        othersWaiting(slotId, userId),
        now,
        slot.getStartsAt(),
        settings.cancellationDeadlineMinutes(),
        settings.promotionMarginMinutes())) {
      throw new BookingRefusedException("WAITLIST_PRIORITY", "error.booking.waitlist.priority");
    }
    strikeService.requireNotBlocked(gymId, userId, settings, today);
    planService.requireAllowed(slot, userId, settings, security.isStaff(gymId, principal));
    if (bookingRepository.existsOverlapping(
        userId, slot.getStartsAt(), slot.getEndsAt(), slotId)) {
      throw new BookingRefusedException("CLASS_OVERLAP", "error.booking.overlap");
    }
    save(existing, slot, userId, BookingSource.ATHLETE, null, userId, now);
  }

  private void bookForMember(Long slotId, Long gymId, Long userId, StellarPrincipal principal) {
    if (!security.isStaff(gymId, principal)) {
      throw new AccessDeniedException("Only staff book for a member");
    }
    memberCheckService.requireMember(gymId, userId);
    Slot slot = lockSlot(slotId);
    if (!slot.isScheduled()) {
      throw new BookingRefusedException("CLASS_CANCELLED", "error.booking.cancelled");
    }
    Booking existing = bookingRepository.findBySlotIdAndUserId(slotId, userId).orElse(null);
    if (existing != null && existing.isBooked()) {
      return;
    }
    Instant now = clock.instant();
    boolean started = slot.hasStarted(now);
    save(
        existing,
        slot,
        userId,
        started ? BookingSource.WALK_IN : BookingSource.STAFF,
        started ? Attendance.PRESENT : null,
        principal.getId(),
        now);
    if (slot.getStartedAt() != null) {
      participationService.confirm(slot, userId, principal.getId());
    }
  }

  /**
   * Cancels a booking: one's own before the class starts, anyone's for staff (at any time).
   *
   * @param slotId The class.
   * @param userId The member.
   * @param principal The caller.
   * @return The class.
   */
  public SlotDetailResponse cancel(Long slotId, Long userId, StellarPrincipal principal) {
    Long gymId = gymOf(slotId);
    boolean self = userId.equals(principal.getId());
    boolean staff = security.isStaff(gymId, principal);
    if (!self && !staff) {
      throw new AccessDeniedException("Only staff cancel a member's booking");
    }
    Slot slot = lockSlot(slotId);
    Instant now = clock.instant();
    if (!staff && slot.hasStarted(now)) {
      throw new BookingRefusedException("CLASS_STARTED", "error.booking.started");
    }
    Booking booking =
        bookingRepository
            .findBySlotIdAndUserId(slotId, userId)
            .filter(Booking::isBooked)
            .orElseThrow(() -> new ResourceNotFoundException("error.booking.not.found", slotId));
    boolean wasParticipant = slot.getStartedAt() != null && booking.isParticipant();
    booking.setStatus(BookingStatus.CANCELLED);
    booking.setCancelReason(self ? CancelReason.ATHLETE : CancelReason.STAFF);
    // A member's own cancellation after the deadline is a missed class; staff's never (D291).
    booking.setLateCancel(
        self
            && BookingRules.isLateCancel(
                now,
                slot.getStartsAt(),
                settingsService.settingsOf(gymId).cancellationDeadlineMinutes()));
    booking.setUpdatedBy(principal.getId());
    booking.setUpdatedAt(now);
    bookingRepository.flush();
    if (wasParticipant) {
      participationService.revoke(slot, slot.getSessionId(), userId);
    }
    if (!slot.hasStarted(now)) {
      events.publishEvent(PlaceFreed.mark(slot, now));
    }
    return slotService.detail(slotId, principal);
  }

  /**
   * Takes attendance of a started class (staff): absent withdraws the journal pushed at the start,
   * present confirms it (D266).
   *
   * @param slotId The class.
   * @param userId The member.
   * @param attendance PRESENT or ABSENT.
   * @param principal The caller.
   * @return The class.
   */
  public SlotDetailResponse attendance(
      Long slotId, Long userId, Attendance attendance, StellarPrincipal principal) {
    Long gymId = gymOf(slotId);
    if (!security.isStaff(gymId, principal)) {
      throw new AccessDeniedException("Only staff take attendance");
    }
    Slot slot = lockSlot(slotId);
    if (!slot.isScheduled()) {
      throw new BookingRefusedException("CLASS_CANCELLED", "error.booking.cancelled");
    }
    if (!slot.hasStarted(clock.instant())) {
      throw new BookingRefusedException("CLASS_NOT_STARTED", "error.attendance.not.started");
    }
    Booking booking =
        bookingRepository
            .findBySlotIdAndUserId(slotId, userId)
            .filter(Booking::isBooked)
            .orElseThrow(() -> new ResourceNotFoundException("error.booking.not.found", slotId));
    boolean wasParticipant = booking.isParticipant();
    booking.setAttendance(attendance);
    booking.setUpdatedBy(principal.getId());
    booking.setUpdatedAt(clock.instant());
    bookingRepository.flush();
    if (slot.getStartedAt() != null) {
      if (attendance == Attendance.PRESENT) {
        participationService.confirm(slot, userId, principal.getId());
      } else if (wasParticipant) {
        participationService.revoke(slot, slot.getSessionId(), userId);
      }
    }
    return slotService.detail(slotId, principal);
  }

  /**
   * Excuses a missed class, or counts it again (staff, D293): an absence or a late cancellation.
   *
   * @param slotId The class.
   * @param userId The member.
   * @param excused Whether it no longer counts.
   * @param principal The caller.
   * @return The class.
   */
  public SlotDetailResponse excuse(
      Long slotId, Long userId, boolean excused, StellarPrincipal principal) {
    Long gymId = gymOf(slotId);
    if (!security.isStaff(gymId, principal)) {
      throw new AccessDeniedException("Only staff excuse a missed class");
    }
    Booking booking =
        bookingRepository
            .findBySlotIdAndUserId(slotId, userId)
            .orElseThrow(() -> new ResourceNotFoundException("error.booking.not.found", slotId));
    boolean missed =
        (booking.isBooked() && booking.getAttendance() == Attendance.ABSENT)
            || (booking.getStatus() == BookingStatus.CANCELLED && booking.isLateCancel());
    if (!missed) {
      throw new InvalidPlanningException("error.booking.not.missed");
    }
    booking.setExcused(excused);
    booking.setUpdatedBy(principal.getId());
    booking.setUpdatedAt(clock.instant());
    return slotService.detail(slotId, principal);
  }

  /**
   * The caller's next class, every box (D300): the first one booked and not over, else the first
   * one they wait for.
   *
   * @param principal The caller.
   * @return The class, or null.
   */
  @Transactional(readOnly = true)
  public SlotResponse next(StellarPrincipal principal) {
    Instant now = clock.instant();
    List<Booking> next =
        bookingRepository.findNext(principal.getId(), BookingStatus.BOOKED, now, Limit.of(1));
    if (next.isEmpty()) {
      next =
          bookingRepository.findNext(
              principal.getId(), BookingStatus.WAITLISTED, now, Limit.of(1));
    }
    return next.isEmpty() ? null : slotViewService.toResponse(next.getFirst().getSlot(), principal);
  }

  /**
   * The caller's missed classes of the last {@value #MISSED_DAYS} days per box, with whether they
   * are blocked (D293).
   *
   * @param principal The caller.
   * @return One entry per box with missed classes.
   */
  @Transactional(readOnly = true)
  public List<MissedClassesResponse> missed(StellarPrincipal principal) {
    LocalDate from = LocalDate.now(clock.withZone(ZoneOffset.UTC)).minusDays(MISSED_DAYS);
    Map<Long, List<Booking>> byGym =
        bookingRepository.findMissed(principal.getId(), from).stream()
            .collect(
                Collectors.groupingBy(
                    b -> b.getSlot().getGymId(), LinkedHashMap::new, Collectors.toList()));
    return byGym.entrySet().stream().map(e -> missedOf(e.getKey(), e.getValue())).toList();
  }

  /**
   * A member's missed classes of the last {@value #MISSED_DAYS} days in one box (staff sheet).
   *
   * @param gymId The box.
   * @param userId The member.
   * @return Their missed classes and whether they are blocked.
   */
  @Transactional(readOnly = true)
  public MissedClassesResponse missedInGym(Long gymId, Long userId) {
    LocalDate from = LocalDate.now(clock.withZone(ZoneOffset.UTC)).minusDays(MISSED_DAYS);
    return missedOf(
        gymId,
        bookingRepository.findMissed(userId, from).stream()
            .filter(b -> b.getSlot().getGymId().equals(gymId))
            .toList());
  }

  private MissedClassesResponse missedOf(Long gymId, List<Booking> rows) {
    BookingSettings settings = settingsService.settingsOf(gymId);
    LocalDate today = GymFactsService.today(gymFactsService.factsOf(gymId), clock);
    LocalDate windowStart = PenaltyRules.windowStart(today, settings.noShowPeriodDays());
    List<LocalDate> counted =
        rows.stream().filter(b -> !b.isExcused()).map(b -> b.getSlot().getLocalDate()).toList();
    return new MissedClassesResponse(
        gymId,
        settings.noShowLimit(),
        settings.noShowPeriodDays(),
        counted.stream().filter(d -> !d.isBefore(windowStart)).count(),
        PenaltyRules.blockedUntil(
            counted, settings.noShowLimit(), settings.noShowPeriodDays(), today),
        rows.stream().map(PlanningMapper::toMissed).toList());
  }

  /**
   * The caller's bookings over a period, every box.
   *
   * @param from First day (UTC).
   * @param to Last day (UTC), 31 days at most after the first.
   * @param principal The caller.
   * @return Their classes, with {@code myBooking}.
   */
  @Transactional(readOnly = true)
  public List<SlotResponse> mine(LocalDate from, LocalDate to, StellarPrincipal principal) {
    if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= SlotService.MAX_LIST_DAYS) {
      throw new InvalidPlanningException("error.slot.period.invalid", SlotService.MAX_LIST_DAYS);
    }
    Instant start = from.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    Instant end = to.plusDays(2).atStartOfDay(ZoneOffset.UTC).toInstant();
    List<Slot> slots =
        bookingRepository.findMine(principal.getId(), start, end).stream()
            .map(Booking::getSlot)
            .filter(s -> !s.getLocalDate().isBefore(from) && !s.getLocalDate().isAfter(to))
            .toList();
    return slotViewService.toResponses(slots, principal);
  }

  private Long gymOf(Long slotId) {
    Long gymId = slotService.gymOfSlot(slotId);
    if (gymId == null) {
      throw new ResourceNotFoundException("error.slot.not.found", slotId);
    }
    return gymId;
  }

  private Slot lockSlot(Long slotId) {
    return slotRepository
        .findByIdForUpdate(slotId)
        .orElseThrow(() -> new ResourceNotFoundException("error.slot.not.found", slotId));
  }

  private void save(
      Booking existing,
      Slot slot,
      Long userId,
      BookingSource source,
      Attendance attendance,
      Long by,
      Instant now) {
    Booking booking =
        existing != null
            ? existing
            : Booking.builder().slot(slot).userId(userId).createdBy(by).createdAt(now).build();
    booking.setStatus(BookingStatus.BOOKED);
    booking.setCancelReason(null);
    booking.setSource(source);
    booking.setAttendance(attendance);
    booking.setLateCancel(false);
    booking.setExcused(false);
    booking.setPromotedAt(null);
    // A place booked directly is no longer a waitlist entry (D312)
    booking.setWaitlistedAt(null);
    booking.setUpdatedBy(by);
    booking.setUpdatedAt(now);
    bookingRepository.save(booking);
  }

  /** Whether a member other than this one waits for the class (D311). */
  boolean othersWaiting(Long slotId, Long userId) {
    return bookingRepository.findWaitlist(slotId).stream()
        .anyMatch(waiting -> !waiting.getUserId().equals(userId));
  }

  static BookingRefusedException refused(Refusal refusal) {
    return switch (refusal) {
      case CANCELLED -> new BookingRefusedException("CLASS_CANCELLED", "error.booking.cancelled");
      case STARTED -> new BookingRefusedException("CLASS_STARTED", "error.booking.started");
      case NOT_OPEN -> new BookingRefusedException("BOOKING_NOT_OPEN", "error.booking.not.open");
      case FULL -> new BookingRefusedException("CLASS_FULL", "error.booking.full");
    };
  }
}
