package apex.stellar.rigel.service;

import apex.stellar.rigel.client.AntaresClient.GymFacts;
import apex.stellar.rigel.dto.RecurringSlotRequest;
import apex.stellar.rigel.dto.RecurringSlotResponse;
import apex.stellar.rigel.dto.TrackRequest;
import apex.stellar.rigel.dto.TrackResponse;
import apex.stellar.rigel.exception.InvalidPlanningException;
import apex.stellar.rigel.mapper.PlanningMapper;
import apex.stellar.rigel.model.entities.RecurringSlot;
import apex.stellar.rigel.model.entities.SessionRef;
import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.rigel.model.entities.Track;
import apex.stellar.rigel.repository.BookingRepository;
import apex.stellar.rigel.repository.RecurringSlotRepository;
import apex.stellar.rigel.repository.SessionRefRepository;
import apex.stellar.rigel.repository.SlotRepository;
import apex.stellar.rigel.repository.TrackRepository;
import apex.stellar.rigel.security.PlanningSecurity;
import apex.stellar.sol.identity.StellarPrincipal;
import apex.stellar.sol.problem.DataConflictException;
import apex.stellar.sol.problem.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tracks and the recurring week of the boxes (D263, D265), and the classes written from it over a
 * sliding horizon (D262): at each write of the week and by a daily task.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class ScheduleService {

  private final TrackRepository trackRepository;
  private final RecurringSlotRepository recurringSlotRepository;
  private final SlotRepository slotRepository;
  private final BookingRepository bookingRepository;
  private final SessionRefRepository sessionRefRepository;
  private final GymFactsService gymFactsService;
  private final PlanningSettingsService settingsService;
  private final MemberCheckService memberCheckService;
  private final SessionLinkService sessionLinkService;
  private final SlotService slotService;
  private final ParticipationService participationService;
  private final ApplicationEventPublisher events;
  private final PlanningSecurity security;
  private final Clock clock;

  @Value("${application.planning.horizon-margin-days:7}")
  private int horizonMarginDays;

  // --- Tracks ---

  /**
   * @param gymId The box.
   * @param principal The caller.
   * @return Its tracks not archived.
   */
  @Transactional(readOnly = true)
  public List<TrackResponse> listTracks(Long gymId, StellarPrincipal principal) {
    boolean manage = security.canManage(gymId, principal);
    return trackRepository.findByGymIdAndArchivedAtIsNullOrderBySortOrderAscNameAsc(gymId).stream()
        .map(t -> PlanningMapper.toResponse(t, manage))
        .toList();
  }

  /**
   * @param gymId The box.
   * @param request The track.
   * @return The track created.
   */
  public TrackResponse createTrack(Long gymId, TrackRequest request) {
    GymFactsService.requirePhysical(gymFactsService.factsOf(gymId));
    Track track = Track.builder().gymId(gymId).build();
    apply(track, request);
    return PlanningMapper.toResponse(trackRepository.save(track), true);
  }

  /**
   * Updates a track; a new type or discipline moves the automatic links of its classes not begun.
   *
   * @param id The track.
   * @param request Its values.
   * @return The track.
   */
  public TrackResponse updateTrack(Long id, TrackRequest request) {
    Track track = findTrack(id);
    boolean relink =
        track.getSessionType() != request.sessionType()
            || track.getDiscipline() != request.discipline();
    apply(track, request);
    if (relink) {
      List<Slot> slots = slotRepository.findUpcomingOfTrack(id, clock.instant());
      relinkAuto(track.getGymId(), slots);
    }
    return PlanningMapper.toResponse(track, true);
  }

  /**
   * Archives a track with no recurring class left from today (its classes are kept).
   *
   * @param id The track.
   */
  public void archiveTrack(Long id) {
    Track track = findTrack(id);
    LocalDate today = GymFactsService.today(gymFactsService.factsOf(track.getGymId()), clock);
    if (recurringSlotRepository.existsValidForTrack(id, today)) {
      throw new DataConflictException("error.track.in.use");
    }
    track.setArchivedAt(clock.instant());
  }

  /**
   * The box of a track, for the rights (null when it does not exist: the service answers 404).
   *
   * @param id The track.
   * @return Its box, or null.
   */
  @Transactional(readOnly = true)
  public Long gymOfTrack(Long id) {
    return trackRepository.findById(id).map(Track::getGymId).orElse(null);
  }

  // --- Recurring week ---

  /**
   * @param gymId The box.
   * @param principal The caller.
   * @return Its recurring week, rows still valid from today.
   */
  @Transactional(readOnly = true)
  public List<RecurringSlotResponse> listRecurring(Long gymId, StellarPrincipal principal) {
    boolean manage = security.canManage(gymId, principal);
    LocalDate today = GymFactsService.today(gymFactsService.factsOf(gymId), clock);
    return recurringSlotRepository.findValidFrom(gymId, today).stream()
        .map(r -> PlanningMapper.toResponse(r, manage))
        .toList();
  }

  /**
   * Adds a class to the recurring week from a day (today by default) and writes its classes.
   *
   * @param gymId The box.
   * @param request The class.
   * @return The row created.
   */
  public RecurringSlotResponse createRecurring(Long gymId, RecurringSlotRequest request) {
    GymFacts facts = gymFactsService.factsOf(gymId);
    GymFactsService.requirePhysical(facts);
    LocalDate today = GymFactsService.today(facts, clock);
    LocalDate from = request.validFrom() == null ? today : request.validFrom();
    if (from.isBefore(today)) {
      throw new InvalidPlanningException("error.recurring.from.past");
    }
    Track track = slotService.activeTrack(gymId, request.trackId());
    memberCheckService.requireCoach(gymId, request.coachId());
    RecurringSlot row = RecurringSlot.builder().gymId(gymId).validFrom(from).build();
    apply(row, track, request);
    recurringSlotRepository.save(row);
    generate(gymId);
    return PlanningMapper.toResponse(row, true);
  }

  /**
   * Changes a class of the recurring week from a day (D265): the row is closed the day before and a
   * new one starts (or it is changed in place from its first day). Classes from that day without
   * bookings are written again; booked ones keep their members and take the new time, duration,
   * capacity, coach and track (on another day of week they stay as one-off classes, unchanged).
   *
   * @param id The row.
   * @param request Its new values.
   * @param from First day of the change (today by default).
   * @return The row valid from that day.
   */
  public RecurringSlotResponse updateRecurring(
      Long id, RecurringSlotRequest request, LocalDate from) {
    RecurringSlot row = findRecurring(id);
    Long gymId = row.getGymId();
    slotRepository.lockGeneration(gymId);
    GymFacts facts = gymFactsService.factsOf(gymId);
    LocalDate day = changeDay(row, from, GymFactsService.today(facts, clock));
    Track track = slotService.activeTrack(gymId, request.trackId());
    memberCheckService.requireCoach(gymId, request.coachId());

    RecurringSlot target;
    if (day.equals(row.getValidFrom())) {
      target = row;
    } else {
      target =
          RecurringSlot.builder()
              .gymId(gymId)
              .validFrom(day)
              .validUntil(row.getValidUntil())
              .build();
      row.setValidUntil(day.minusDays(1));
    }
    apply(target, track, request);
    recurringSlotRepository.save(target);

    ZoneId zone = ZoneId.of(facts.timeZone());
    Instant now = clock.instant();
    Set<Long> affected = new HashSet<>();
    List<Slot> toRelink = new java.util.ArrayList<>();
    for (Slot slot : slotRepository.findUpcomingOfRecurring(row.getId(), day, now)) {
      if (bookingRepository.countBooked(slot.getId()) == 0) {
        affected.add(slot.getSessionId());
        slotRepository.delete(slot);
      } else if (slot.getLocalDate().getDayOfWeek().getValue() == target.getDayOfWeek()) {
        Instant startsAt = Recurrence.instantOf(slot.getLocalDate(), target.getStartTime(), zone);
        if (!startsAt.isAfter(now)) {
          throw new InvalidPlanningException("error.recurring.booked.past");
        }
        slot.setRecurringSlot(target);
        slot.setTrack(track);
        slot.setStartTime(target.getStartTime());
        slot.setStartsAt(startsAt);
        slot.setEndsAt(startsAt.plusSeconds(60L * target.getDurationMinutes()));
        if (target.getCapacity() > slot.getCapacity()) {
          events.publishEvent(new PlaceFreed(slot.getId()));
        }
        slot.setCapacity(target.getCapacity());
        slot.setCoachId(target.getCoachId());
        affected.add(slot.getSessionId());
        toRelink.add(slot);
      } else {
        slot.setRecurringSlot(null);
      }
    }
    slotRepository.flush();
    relinkAuto(gymId, toRelink, affected);
    participationService.slotsChanged(gymId, affected);
    generate(gymId);
    return PlanningMapper.toResponse(target, true);
  }

  /**
   * Removes a class from the recurring week from a day (D265): the row is closed the day before (or
   * deleted when it had not started yet); its classes from that day are deleted, or cancelled when
   * booked.
   *
   * @param id The row.
   * @param from First day without the class (today by default).
   */
  public void deleteRecurring(Long id, LocalDate from) {
    RecurringSlot row = findRecurring(id);
    Long gymId = row.getGymId();
    slotRepository.lockGeneration(gymId);
    LocalDate day =
        changeDay(row, from, GymFactsService.today(gymFactsService.factsOf(gymId), clock));
    Set<Long> affected = new HashSet<>();
    for (Slot slot : slotRepository.findUpcomingOfRecurring(id, day, clock.instant())) {
      affected.add(slot.getSessionId());
      if (bookingRepository.countBooked(slot.getId()) == 0) {
        slotRepository.delete(slot);
      } else {
        slotService.cancelSlot(slot, null);
      }
    }
    slotRepository.flush();
    if (day.equals(row.getValidFrom())) {
      slotRepository.detachFromRecurring(id);
      recurringSlotRepository.delete(row);
    } else {
      row.setValidUntil(day.minusDays(1));
    }
    participationService.slotsChanged(gymId, affected);
  }

  /**
   * The box of a recurring row, for the rights (null when it does not exist).
   *
   * @param id The row.
   * @return Its box, or null.
   */
  @Transactional(readOnly = true)
  public Long gymOfRecurring(Long id) {
    return recurringSlotRepository.findById(id).map(RecurringSlot::getGymId).orElse(null);
  }

  // --- Generation (D262) ---

  /**
   * Writes the missing classes of a box's recurring week up to the horizon (booking window plus a
   * margin), linked automatically to their session. Idempotent; serialized per box.
   *
   * @param gymId The box.
   * @return Classes written.
   */
  public int generate(Long gymId) {
    slotRepository.lockGeneration(gymId);
    GymFacts facts = gymFactsService.factsOf(gymId);
    if (facts.programming()) {
      return 0;
    }
    ZoneId zone = ZoneId.of(facts.timeZone());
    LocalDate today = GymFactsService.today(facts, clock);
    LocalDate end =
        Recurrence.horizonEnd(today, settingsService.bookingWindowDays(gymId), horizonMarginDays);
    List<SessionRef> refs = sessionRefRepository.findCovering(gymId, today, end);
    Instant now = clock.instant();
    Set<Long> affected = new HashSet<>();
    int written = 0;
    for (RecurringSlot row : recurringSlotRepository.findValidFrom(gymId, today)) {
      Set<LocalDate> existing =
          new HashSet<>(slotRepository.findDatesOfRecurring(row.getId(), today, end));
      for (LocalDate day :
          Recurrence.days(row.getDayOfWeek(), row.getValidFrom(), row.getValidUntil(), today, end)) {
        Instant startsAt = Recurrence.instantOf(day, row.getStartTime(), zone);
        if (existing.contains(day) || !startsAt.isAfter(now)) {
          continue;
        }
        Slot slot =
            Slot.builder()
                .gymId(gymId)
                .track(row.getTrack())
                .recurringSlot(row)
                .localDate(day)
                .startTime(row.getStartTime())
                .startsAt(startsAt)
                .endsAt(startsAt.plusSeconds(60L * row.getDurationMinutes()))
                .capacity(row.getCapacity())
                .coachId(row.getCoachId())
                .build();
        sessionLinkService.recomputeAuto(List.of(slot), refs, affected);
        slotRepository.save(slot);
        written++;
      }
    }
    participationService.slotsChanged(gymId, affected);
    return written;
  }

  // --- Helpers ---

  private void relinkAuto(Long gymId, List<Slot> slots) {
    Set<Long> affected = new HashSet<>();
    relinkAuto(gymId, slots, affected);
    participationService.slotsChanged(gymId, affected);
  }

  private void relinkAuto(Long gymId, List<Slot> slots, Set<Long> affected) {
    if (slots.isEmpty()) {
      return;
    }
    LocalDate from = slots.stream().map(Slot::getLocalDate).min(LocalDate::compareTo).orElseThrow();
    LocalDate to = slots.stream().map(Slot::getLocalDate).max(LocalDate::compareTo).orElseThrow();
    sessionLinkService.recomputeAuto(
        slots, sessionRefRepository.findCovering(gymId, from, to), affected);
  }

  private static LocalDate changeDay(RecurringSlot row, LocalDate from, LocalDate today) {
    LocalDate day = from == null ? today : from;
    if (day.isBefore(today)) {
      throw new InvalidPlanningException("error.recurring.from.past");
    }
    if (row.getValidUntil() != null && day.isAfter(row.getValidUntil())) {
      throw new InvalidPlanningException("error.recurring.closed");
    }
    return day.isBefore(row.getValidFrom()) ? row.getValidFrom() : day;
  }

  private Track findTrack(Long id) {
    return trackRepository
        .findById(id)
        .orElseThrow(() -> new ResourceNotFoundException("error.track.not.found", id));
  }

  private RecurringSlot findRecurring(Long id) {
    return recurringSlotRepository
        .findById(id)
        .orElseThrow(() -> new ResourceNotFoundException("error.recurring.not.found", id));
  }

  private static void apply(Track track, TrackRequest request) {
    track.setName(request.name().strip());
    track.setSessionType(request.sessionType());
    track.setDiscipline(request.discipline());
    track.setColor(request.color());
    track.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
  }

  private static void apply(RecurringSlot row, Track track, RecurringSlotRequest request) {
    row.setTrack(track);
    row.setDayOfWeek(request.dayOfWeek().shortValue());
    row.setStartTime(request.startTime());
    row.setDurationMinutes(request.durationMinutes());
    row.setCapacity(request.capacity());
    row.setCoachId(request.coachId());
  }
}
