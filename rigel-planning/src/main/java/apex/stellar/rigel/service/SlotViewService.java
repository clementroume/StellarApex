package apex.stellar.rigel.service;

import apex.stellar.rigel.client.AntaresClient.GymFacts;
import apex.stellar.rigel.dto.BookingResponse;
import apex.stellar.rigel.dto.SlotResponse;
import apex.stellar.rigel.mapper.PlanningMapper;
import apex.stellar.rigel.model.entities.Booking;
import apex.stellar.rigel.model.entities.SessionRef;
import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.rigel.repository.BookingRepository;
import apex.stellar.rigel.repository.SessionRefRepository;
import apex.stellar.rigel.security.PlanningSecurity;
import apex.stellar.sol.identity.StellarPrincipal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import apex.stellar.rigel.service.BookingRules.Refusal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds the responses of classes for a caller: places taken, the caller's booking, the linked
 * session's title and the capabilities (D264), in a few queries for a whole list.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SlotViewService {

  private final BookingRepository bookingRepository;
  private final SessionRefRepository sessionRefRepository;
  private final PlanningSettingsService settingsService;
  private final GymFactsService gymFactsService;
  private final StrikeService strikeService;
  private final PlanService planService;
  private final PlanningSecurity security;
  private final Clock clock;

  /**
   * @param slot A class (with its track).
   * @param principal The caller.
   * @return Its response.
   */
  public SlotResponse toResponse(Slot slot, StellarPrincipal principal) {
    return toResponses(List.of(slot), principal).getFirst();
  }

  /**
   * @param slots Classes (with their track).
   * @param principal The caller.
   * @return Their responses, in the same order.
   */
  public List<SlotResponse> toResponses(List<Slot> slots, StellarPrincipal principal) {
    if (slots.isEmpty()) {
      return List.of();
    }
    List<Long> ids = slots.stream().map(Slot::getId).toList();
    Map<Long, Long> booked = new HashMap<>();
    for (Object[] row : bookingRepository.countBookedBySlot(ids)) {
      booked.put((Long) row[0], (Long) row[1]);
    }
    Map<Long, Long> waitlisted = new HashMap<>();
    for (Object[] row : bookingRepository.countWaitlistedBySlot(ids)) {
      waitlisted.put((Long) row[0], (Long) row[1]);
    }
    Map<Long, Booking> mine =
        bookingRepository.findByUserAndSlots(principal.getId(), ids).stream()
            .collect(Collectors.toMap(b -> b.getSlot().getId(), Function.identity()));
    Map<Long, String> titles =
        sessionRefRepository
            .findAllById(
                slots.stream().map(Slot::getSessionId).filter(Objects::nonNull).distinct().toList())
            .stream()
            .filter(r -> r.getTitle() != null)
            .collect(Collectors.toMap(SessionRef::getSessionId, SessionRef::getTitle));
    Map<Long, GymContext> contexts = new HashMap<>();
    Instant now = clock.instant();
    return slots.stream()
        .map(
            slot -> {
              GymContext ctx =
                  contexts.computeIfAbsent(slot.getGymId(), id -> context(id, principal));
              return toResponse(
                  slot,
                  booked.getOrDefault(slot.getId(), 0L),
                  waitlisted.getOrDefault(slot.getId(), 0L),
                  mine.get(slot.getId()),
                  titles.get(slot.getSessionId()),
                  ctx,
                  now,
                  principal);
            })
        .toList();
  }

  private GymContext context(Long gymId, StellarPrincipal principal) {
    GymFacts facts = gymFactsService.factsOf(gymId);
    LocalDate today = GymFactsService.today(facts, clock);
    BookingSettings settings = settingsService.settingsOf(gymId);
    boolean member = principal.isMemberOf(gymId);
    boolean staff = security.isStaff(gymId, principal);
    return new GymContext(
        today,
        ZoneId.of(facts.timeZone()),
        settings,
        member && strikeService.blockedUntil(gymId, principal.getId(), settings, today) != null,
        member,
        staff,
        security.canManage(gymId, principal),
        security.canLink(gymId, principal),
        member ? planService.checker(gymId, principal.getId(), settings, staff) : null);
  }

  private SlotResponse toResponse(
      Slot slot,
      long booked,
      long waitlisted,
      Booking mine,
      String sessionTitle,
      GymContext ctx,
      Instant now,
      StellarPrincipal principal) {
    boolean started = slot.hasStarted(now);
    boolean myBooked = mine != null && mine.isBooked();
    boolean myWaiting = mine != null && mine.isWaitlisted();
    Refusal refusal =
        BookingRules.checkSelf(
            slot.getStatus(),
            slot.getStartsAt(),
            slot.getLocalDate(),
            now,
            ctx.today(),
            ctx.settings().bookingWindowDays(),
            booked,
            slot.getCapacity());
    // A place freed while the waitlist promotes is the waitlist's until a pass ran (D311)
    boolean held =
        refusal == null
            && WaitlistRules.placeHeld(
                slot.getPromotionDueAt(),
                waitlisted > (myWaiting ? 1 : 0),
                now,
                slot.getStartsAt(),
                ctx.settings().cancellationDeadlineMinutes(),
                ctx.settings().promotionMarginMinutes());
    String bookingRefusal = null;
    // The plan's refusal (D294), counted once per period for the whole list
    PlanRules.Refusal planRefusal =
        ctx.member() && !myBooked && !myWaiting && slot.isScheduled() && !started
            ? ctx.plans().refusal(slot)
            : null;
    if (ctx.member() && !myBooked && !myWaiting) {
      if (refusal != null && refusal != Refusal.FULL) {
        bookingRefusal = BookingService.refused(refusal).getCode();
      } else if (ctx.blocked()) {
        bookingRefusal = "BOOKING_BLOCKED";
      } else if (planRefusal != null) {
        bookingRefusal = planRefusal.code();
      } else if (refusal == Refusal.FULL) {
        bookingRefusal = "CLASS_FULL";
      } else if (held) {
        bookingRefusal = "WAITLIST_PRIORITY";
      }
    }
    boolean free =
        ctx.member() && !myBooked && !myWaiting && !ctx.blocked() && planRefusal == null;
    boolean canBook = free && refusal == null && !held;
    boolean canJoinWaitlist = free && (refusal == Refusal.FULL || held);
    boolean canCancelBooking = myBooked && (!started || ctx.staff());
    int deadline = ctx.settings().cancellationDeadlineMinutes();
    Integer position =
        myWaiting
            ? (int) bookingRepository.countAhead(slot.getId(), mine.getWaitlistedAt(), mine.getId())
                + 1
            : null;
    BookingResponse myBooking =
        mine == null ? null : PlanningMapper.toResponse(mine, slot, now, position);
    LocalDate opensOn = BookingRules.opensOn(slot.getLocalDate(), ctx.settings().bookingWindowDays());
    return new SlotResponse(
        slot.getId(),
        slot.getGymId(),
        PlanningMapper.toResponse(slot.getTrack(), ctx.manage()),
        slot.getRecurringSlot() == null ? null : slot.getRecurringSlot().getId(),
        slot.getLocalDate(),
        slot.getStartTime(),
        slot.getStartsAt(),
        slot.getEndsAt(),
        (int) Duration.between(slot.getStartsAt(), slot.getEndsAt()).toMinutes(),
        slot.getCapacity(),
        booked,
        slot.getCoachId(),
        slot.getStatus(),
        slot.getCancelNote(),
        slot.getSessionId(),
        slot.getSessionLink(),
        sessionTitle,
        started,
        opensOn,
        BookingRules.opensAt(opensOn, ctx.zone()),
        BookingRules.cancellationDeadline(slot.getStartsAt(), deadline),
        waitlisted,
        bookingRefusal,
        myBooking,
        new SlotResponse.Capabilities(
            canBook,
            canCancelBooking,
            ctx.manage() && slot.isScheduled(),
            ctx.staff() && slot.isScheduled(),
            ctx.link() && slot.isScheduled(),
            canJoinWaitlist,
            myWaiting && !started,
            myBooked && !started && BookingRules.isLateCancel(now, slot.getStartsAt(), deadline)));
  }

  private record GymContext(
      LocalDate today,
      ZoneId zone,
      BookingSettings settings,
      boolean blocked,
      boolean member,
      boolean staff,
      boolean manage,
      boolean link,
      PlanService.Checker plans) {}
}
