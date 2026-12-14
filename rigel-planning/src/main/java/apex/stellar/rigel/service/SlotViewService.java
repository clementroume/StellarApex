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
    return new GymContext(
        GymFactsService.today(facts, clock),
        settingsService.bookingWindowDays(gymId),
        principal.isMemberOf(gymId),
        security.isStaff(gymId, principal),
        security.canManage(gymId, principal),
        security.canLink(gymId, principal));
  }

  private SlotResponse toResponse(
      Slot slot,
      long booked,
      Booking mine,
      String sessionTitle,
      GymContext ctx,
      Instant now,
      StellarPrincipal principal) {
    boolean started = slot.hasStarted(now);
    boolean myBooked = mine != null && mine.isBooked();
    boolean canBook =
        ctx.member()
            && !myBooked
            && BookingRules.checkSelf(
                    slot.getStatus(),
                    slot.getStartsAt(),
                    slot.getLocalDate(),
                    now,
                    ctx.today(),
                    ctx.bookingWindowDays(),
                    booked,
                    slot.getCapacity())
                == null;
    boolean canCancelBooking = myBooked && (!started || ctx.staff());
    BookingResponse myBooking = mine == null ? null : PlanningMapper.toResponse(mine, slot, now);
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
        BookingRules.opensOn(slot.getLocalDate(), ctx.bookingWindowDays()),
        myBooking,
        new SlotResponse.Capabilities(
            canBook,
            canCancelBooking,
            ctx.manage() && slot.isScheduled(),
            ctx.staff() && slot.isScheduled(),
            ctx.link() && slot.isScheduled()));
  }

  private record GymContext(
      LocalDate today,
      int bookingWindowDays,
      boolean member,
      boolean staff,
      boolean manage,
      boolean link) {}
}
