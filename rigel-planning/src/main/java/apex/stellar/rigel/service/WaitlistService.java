package apex.stellar.rigel.service;

import apex.stellar.rigel.client.AntaresClient.GymFacts;
import apex.stellar.rigel.dto.SlotDetailResponse;
import apex.stellar.rigel.exception.BookingRefusedException;
import apex.stellar.rigel.model.entities.Booking;
import apex.stellar.rigel.model.entities.Slot;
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
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Waitlist of the full classes (D292). A member joins a full class they could otherwise book;
 * a freed place goes to the first member waiting who passes the checks of the moment (missed
 * classes, overlap), until the promotion ends ({@link WaitlistRules#promotionEnd}). After that a
 * freed place is booked normally; at the start of the class the remaining entries expire.
 *
 * <p>Locks (D280): a booking locks the member, then the class. A promotion keeps that order: it
 * runs after the commit that freed the place, one candidate per transaction (member, then class),
 * never inside the transaction that holds the class.
 */
@Slf4j
@Service
@Transactional
public class WaitlistService {

  private final BookingRepository bookingRepository;
  private final SlotRepository slotRepository;
  private final GymFactsService gymFactsService;
  private final PlanningSettingsService settingsService;
  private final StrikeService strikeService;
  private final PlanService planService;
  private final MemberCheckService memberCheckService;
  private final SlotService slotService;
  private final MemberNoticeService memberNoticeService;
  private final PlanningSecurity security;
  private final Clock clock;
  private final TransactionTemplate newTransaction;

  /**
   * Creates the service.
   *
   * @param bookingRepository Bookings.
   * @param slotRepository Classes.
   * @param gymFactsService Zone of the boxes.
   * @param settingsService Rules of the boxes.
   * @param strikeService Missed classes.
   * @param planService Plans of the members.
   * @param memberCheckService Roles of the members (Antares).
   * @param slotService Class responses.
   * @param memberNoticeService Notices to the members (Antares).
   * @param security Rights.
   * @param clock Clock.
   * @param transactionManager For the promotions, one transaction per candidate.
   */
  public WaitlistService(
      BookingRepository bookingRepository,
      SlotRepository slotRepository,
      GymFactsService gymFactsService,
      PlanningSettingsService settingsService,
      StrikeService strikeService,
      PlanService planService,
      MemberCheckService memberCheckService,
      SlotService slotService,
      MemberNoticeService memberNoticeService,
      PlanningSecurity security,
      Clock clock,
      PlatformTransactionManager transactionManager) {
    this.bookingRepository = bookingRepository;
    this.slotRepository = slotRepository;
    this.gymFactsService = gymFactsService;
    this.settingsService = settingsService;
    this.strikeService = strikeService;
    this.planService = planService;
    this.memberCheckService = memberCheckService;
    this.slotService = slotService;
    this.memberNoticeService = memberNoticeService;
    this.security = security;
    this.clock = clock;
    this.newTransaction = new TransactionTemplate(transactionManager);
    this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  /**
   * Joins the waitlist of a full class, for oneself: every booking check but the capacity, the
   * plan's track and a quota not already reached included (D292, D294).
   *
   * @param slotId The class.
   * @param principal The caller.
   * @return The class.
   */
  public SlotDetailResponse join(Long slotId, StellarPrincipal principal) {
    Long gymId = gymOf(slotId);
    if (!principal.isMemberOf(gymId)) {
      throw new AccessDeniedException("Not a member of the box");
    }
    Long userId = principal.getId();
    bookingRepository.lockMember(userId);
    Slot slot = lockSlot(slotId);
    Booking existing = bookingRepository.findBySlotIdAndUserId(slotId, userId).orElse(null);
    if (existing != null && (existing.isBooked() || existing.isWaitlisted())) {
      return slotService.detail(slotId, principal);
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
    boolean held =
        refusal == null
            && WaitlistRules.placeHeld(
                slot.getPromotionDueAt(),
                bookingRepository.findWaitlist(slotId).stream()
                    .anyMatch(waiting -> !waiting.getUserId().equals(userId)),
                now,
                slot.getStartsAt(),
                settings.cancellationDeadlineMinutes(),
                settings.promotionMarginMinutes());
    if (refusal == null && !held) {
      throw new BookingRefusedException("CLASS_NOT_FULL", "error.waitlist.not.full");
    }
    if (refusal != null && refusal != Refusal.FULL) {
      throw BookingService.refused(refusal);
    }
    strikeService.requireNotBlocked(gymId, userId, settings, today);
    planService.requireAllowed(slot, userId, settings, security.isStaff(gymId, principal));
    if (bookingRepository.existsOverlapping(
        userId, slot.getStartsAt(), slot.getEndsAt(), slotId)) {
      throw new BookingRefusedException("CLASS_OVERLAP", "error.booking.overlap");
    }
    Booking booking =
        existing != null
            ? existing
            : Booking.builder().slot(slot).userId(userId).createdBy(userId).createdAt(now).build();
    booking.setStatus(BookingStatus.WAITLISTED);
    booking.setCancelReason(null);
    booking.setSource(BookingSource.ATHLETE);
    booking.setAttendance(null);
    // A late cancellation of this class stays a missed class while the member only waits: leaving
    // the waitlist must not erase it (only a place booked again does, BookingService.save).
    booking.setWaitlistedAt(now);
    booking.setPromotedAt(null);
    booking.setUpdatedBy(userId);
    booking.setUpdatedAt(now);
    bookingRepository.save(booking);
    return slotService.detail(slotId, principal);
  }

  /**
   * Leaves the waitlist: oneself at any time, never a missed class; staff for anyone.
   *
   * @param slotId The class.
   * @param userId The member.
   * @param principal The caller.
   * @return The class.
   */
  public SlotDetailResponse leave(Long slotId, Long userId, StellarPrincipal principal) {
    Long gymId = gymOf(slotId);
    boolean self = userId.equals(principal.getId());
    if (!self && !security.isStaff(gymId, principal)) {
      throw new AccessDeniedException("Only staff remove a member from the waitlist");
    }
    lockSlot(slotId);
    Booking booking =
        bookingRepository
            .findBySlotIdAndUserId(slotId, userId)
            .filter(Booking::isWaitlisted)
            .orElseThrow(() -> new ResourceNotFoundException("error.waitlist.not.found", slotId));
    booking.setStatus(BookingStatus.CANCELLED);
    booking.setCancelReason(self ? CancelReason.ATHLETE : CancelReason.STAFF);
    booking.setUpdatedBy(principal.getId());
    booking.setUpdatedAt(clock.instant());
    return slotService.detail(slotId, principal);
  }

  /**
   * Offers the freed places of a class to its waitlist once the transaction that freed them has
   * committed.
   *
   * @param event The class.
   */
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public void onPlaceFreed(PlaceFreed event) {
    try {
      if (promote(event.slotId()) == 0) {
        newTransaction.executeWithoutResult(status -> alertWaitlist(event.slotId()));
      }
    } catch (RuntimeException e) {
      // The catch-up of the opening task gives the place a minute later.
      log.warn("Waitlist of class {} not promoted now", event.slotId(), e);
    }
  }

  /**
   * Catch-up (every minute, with the opening task): offers the free places of every class with a
   * waitlist, e.g. after a restart between a commit and its promotion.
   *
   * @return Members given a place.
   */
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public int promoteAll() {
    int promoted = 0;
    Instant now = clock.instant();
    Set<Long> slotIds = new LinkedHashSet<>(bookingRepository.findSlotIdsWithWaitlist(now));
    slotIds.addAll(slotRepository.findIdsWithPromotionDue(now));
    for (Long slotId : slotIds) {
      try {
        promoted += promote(slotId);
      } catch (RuntimeException e) {
        log.warn("Waitlist of class {} not promoted this time", slotId, e);
      }
    }
    return promoted;
  }

  /**
   * Gives the free places of a class to the first eligible members waiting, while the promotion
   * runs. One transaction per candidate; a candidate not eligible now keeps their rank. A complete
   * pass ends the waitlist's priority on the place (D311); a failed one keeps it for the catch-up.
   *
   * @param slotId The class.
   * @return Members given a place.
   */
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public int promote(Long slotId) {
    Instant passStart = clock.instant();
    List<Long> candidates =
        newTransaction.execute(
            status -> {
              Slot slot = slotRepository.findById(slotId).orElse(null);
              if (slot == null || !promoting(slot, clock.instant())
                  || bookingRepository.countBooked(slotId) >= slot.getCapacity()) {
                return List.<Long>of();
              }
              return bookingRepository.findWaitlist(slotId).stream().map(Booking::getId).toList();
            });
    int promoted = 0;
    for (Long bookingId : candidates == null ? List.<Long>of() : candidates) {
      Outcome outcome = newTransaction.execute(status -> tryPromote(slotId, bookingId));
      if (outcome == Outcome.STOP) {
        break;
      }
      if (outcome == Outcome.PROMOTED) {
        promoted++;
      }
    }
    newTransaction.executeWithoutResult(
        status -> slotRepository.clearPromotionDue(slotId, passStart));
    return promoted;
  }

  private Outcome tryPromote(Long slotId, Long bookingId) {
    Long userId = bookingRepository.findUserIdById(bookingId).orElse(null);
    if (userId == null) {
      return Outcome.SKIPPED;
    }
    bookingRepository.lockMember(userId);
    Slot slot = slotRepository.findByIdForUpdate(slotId).orElse(null);
    Instant now = clock.instant();
    if (slot == null || !promoting(slot, now)
        || bookingRepository.countBooked(slotId) >= slot.getCapacity()) {
      return Outcome.STOP;
    }
    Booking candidate = bookingRepository.findById(bookingId).orElse(null);
    if (candidate == null || !candidate.isWaitlisted()) {
      return Outcome.SKIPPED;
    }
    GymFacts facts = gymFactsService.factsOf(slot.getGymId());
    LocalDate today = GymFactsService.today(facts, clock);
    BookingSettings settings = settingsService.settingsOf(slot.getGymId());
    if (strikeService.blockedUntil(slot.getGymId(), userId, settings, today) != null
        || !planAllows(slot, userId, settings)
        || bookingRepository.existsOverlapping(
            userId, slot.getStartsAt(), slot.getEndsAt(), slotId)) {
      return Outcome.SKIPPED;
    }
    candidate.setStatus(BookingStatus.BOOKED);
    candidate.setSource(BookingSource.WAITLIST);
    candidate.setPromotedAt(now);
    candidate.setUpdatedBy(userId);
    candidate.setUpdatedAt(now);
    List<Booking> withdrawn =
        bookingRepository.findWaitlistedOverlapping(
            userId, slot.getStartsAt(), slot.getEndsAt(), slotId);
    for (Booking other : withdrawn) {
      other.setStatus(BookingStatus.CANCELLED);
      other.setCancelReason(CancelReason.PROMOTED_ELSEWHERE);
      other.setUpdatedBy(userId);
      other.setUpdatedAt(now);
    }
    memberNoticeService.promoted(
        slot, userId, cancelUntil(slot, facts, settings), withdrawn);
    log.debug("Class {}: member {} given a place from the waitlist", slotId, userId);
    return Outcome.PROMOTED;
  }

  /**
   * A place is free after the promotion ended and before the start: anyone may book it, and every
   * member still waiting is told so (D292 §3.4). Nothing while the promotion runs (the place is
   * kept for the waitlist) or once the class is full again.
   */
  private void alertWaitlist(Long slotId) {
    Slot slot = slotRepository.findById(slotId).orElse(null);
    Instant now = clock.instant();
    if (slot == null
        || !slot.isScheduled()
        || slot.hasStarted(now)
        || promoting(slot, now)
        || bookingRepository.countBooked(slotId) >= slot.getCapacity()) {
      return;
    }
    List<Long> waiting =
        bookingRepository.findWaitlist(slotId).stream().map(Booking::getUserId).toList();
    memberNoticeService.placeFreed(slot, waiting);
  }

  /** Box-local end of the free cancellation of a class, null without a deadline. */
  private static LocalDateTime cancelUntil(Slot slot, GymFacts facts, BookingSettings settings) {
    if (settings.cancellationDeadlineMinutes() <= 0) {
      return null;
    }
    return LocalDateTime.ofInstant(
        slot.getStartsAt().minus(Duration.ofMinutes(settings.cancellationDeadlineMinutes())),
        ZoneId.of(facts.timeZone()));
  }

  /** The plan check of a promotion; staff need no plan (their role is asked only then). */
  private boolean planAllows(Slot slot, Long userId, BookingSettings settings) {
    PlanRules.Refusal refusal =
        planService.checker(slot.getGymId(), userId, settings, false).refusal(slot);
    return refusal == null
        || (refusal == PlanRules.Refusal.NO_PLAN
            && memberCheckService.isStaff(slot.getGymId(), userId));
  }

  private boolean promoting(Slot slot, Instant now) {
    BookingSettings settings = settingsService.settingsOf(slot.getGymId());
    return slot.isScheduled()
        && WaitlistRules.promotes(
            now,
            slot.getStartsAt(),
            settings.cancellationDeadlineMinutes(),
            settings.promotionMarginMinutes());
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

  private enum Outcome {
    PROMOTED,
    SKIPPED,
    STOP
  }
}
