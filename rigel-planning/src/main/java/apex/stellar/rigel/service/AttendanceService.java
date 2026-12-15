package apex.stellar.rigel.service;

import apex.stellar.rigel.client.AntaresClient;
import apex.stellar.rigel.dto.AttendanceFigures;
import apex.stellar.rigel.dto.AttendanceStatsResponse;
import apex.stellar.rigel.dto.MemberAttendanceResponse;
import apex.stellar.rigel.dto.MemberClassResponse;
import apex.stellar.rigel.dto.MemberPlanningResponse;
import apex.stellar.rigel.dto.MyAttendanceResponse;
import apex.stellar.rigel.dto.SlotTimeAttendance;
import apex.stellar.rigel.dto.TrackAttendance;
import apex.stellar.rigel.dto.WeekAttendance;
import apex.stellar.rigel.exception.InvalidPlanningException;
import apex.stellar.rigel.model.entities.Booking;
import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.rigel.model.entities.Track;
import apex.stellar.rigel.repository.BookingRepository;
import apex.stellar.rigel.repository.MemberPlanRepository;
import apex.stellar.rigel.repository.SlotRepository;
import apex.stellar.rigel.service.AttendanceStats.BookingFact;
import apex.stellar.rigel.service.AttendanceStats.ClassFact;
import apex.stellar.sol.identity.StellarPrincipal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Attendance of a box and of its members (D298, D299), computed when read from the past classes:
 * planned (booked) against done (present, or presumed present, D266). Facts only, nothing stored.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AttendanceService {

  /** Longest period of the staff statistics, in days. */
  public static final int MAX_STATS_DAYS = 92;

  /** Weeks of a member's sheet before today. */
  static final int SHEET_WEEKS_BACK = 8;

  /** Days of a member's sheet after today. */
  static final int SHEET_DAYS_AHEAD = 14;

  /** Most weeks of the athlete's summary. */
  public static final int MAX_SUMMARY_WEEKS = 26;

  private final SlotRepository slotRepository;
  private final BookingRepository bookingRepository;
  private final MemberPlanRepository memberPlanRepository;
  private final BookingService bookingService;
  private final GymFactsService gymFactsService;
  private final AntaresClient antaresClient;
  private final Clock clock;

  /**
   * A box's attendance over a period (staff of any role).
   *
   * @param gymId The box.
   * @param from First day.
   * @param to Last day, {@value #MAX_STATS_DAYS} days at most after the first.
   * @return Totals, per track, per class time of the week and per week.
   */
  public AttendanceStatsResponse stats(Long gymId, LocalDate from, LocalDate to) {
    checkPeriod(from, to);
    GymFactsService.requirePhysical(gymFactsService.factsOf(gymId));
    List<Slot> slots = heldClasses(gymId, from, to);
    List<ClassFact> classes = slots.stream().map(AttendanceService::fact).toList();
    List<BookingFact> bookings = bookingFacts(slots);

    Map<Long, Track> tracks = new LinkedHashMap<>();
    slots.stream()
        .map(Slot::getTrack)
        .sorted(Comparator.comparingInt(Track::getSortOrder).thenComparing(Track::getId))
        .forEach(t -> tracks.putIfAbsent(t.getId(), t));
    List<TrackAttendance> perTrack =
        tracks.values().stream()
            .map(
                t ->
                    new TrackAttendance(
                        t.getId(),
                        t.getName(),
                        t.getColor(),
                        AttendanceStats.figures(
                            classes.stream().filter(c -> c.trackId().equals(t.getId())).toList(),
                            bookings)))
            .toList();

    record TimeKey(DayOfWeek day, LocalTime time, Long trackId) {}
    Map<TimeKey, List<ClassFact>> byTime =
        classes.stream()
            .collect(
                Collectors.groupingBy(
                    c -> new TimeKey(c.date().getDayOfWeek(), c.startTime(), c.trackId())));
    List<SlotTimeAttendance> perTime = new ArrayList<>();
    classes.stream()
        .map(c -> new TimeKey(c.date().getDayOfWeek(), c.startTime(), c.trackId()))
        .distinct()
        .sorted(
            Comparator.comparing(TimeKey::day)
                .thenComparing(TimeKey::time)
                .thenComparing(k -> tracks.get(k.trackId()).getSortOrder()))
        .forEach(
            k ->
                perTime.add(
                    new SlotTimeAttendance(
                        k.day(),
                        k.time(),
                        k.trackId(),
                        tracks.get(k.trackId()).getName(),
                        AttendanceStats.figures(byTime.get(k), bookings))));

    List<WeekAttendance> perWeek = new ArrayList<>();
    for (LocalDate monday = mondayOf(from); !monday.isAfter(to); monday = monday.plusWeeks(1)) {
      LocalDate start = monday;
      LocalDate end = monday.plusDays(6);
      perWeek.add(
          new WeekAttendance(
              monday,
              AttendanceStats.figures(
                  classes.stream()
                      .filter(c -> !c.date().isBefore(start) && !c.date().isAfter(end))
                      .toList(),
                  bookings)));
    }
    return new AttendanceStatsResponse(
        from, to, AttendanceStats.figures(classes, bookings), perTrack, perTime, perWeek);
  }

  /**
   * Each usable member's attendance over a period (staff of any role): members without a class
   * included, so the staff see who drops out.
   *
   * @param gymId The box.
   * @param from First day.
   * @param to Last day.
   * @return One row per member, the longest without a class first.
   */
  public List<MemberAttendanceResponse> members(Long gymId, LocalDate from, LocalDate to) {
    checkPeriod(from, to);
    GymFactsService.requirePhysical(gymFactsService.factsOf(gymId));
    LocalDate today = GymFactsService.today(gymFactsService.factsOf(gymId), clock);
    List<Slot> slots = heldClasses(gymId, from, to);
    List<BookingFact> bookings = bookingFacts(slots);

    Set<Long> userIds = new LinkedHashSet<>(antaresClient.memberIds(gymId));
    Map<Long, int[]> counts = new HashMap<>();
    for (BookingFact b : bookings) {
      int[] c = counts.computeIfAbsent(b.userId(), k -> new int[3]);
      if (b.present()) {
        c[0]++;
      } else if (b.absent()) {
        c[1]++;
      } else if (b.late()) {
        c[2]++;
      }
    }
    Map<Long, LocalDate> last = new HashMap<>();
    for (Object[] row : bookingRepository.findLastClassDays(gymId, clock.instant())) {
      last.put((Long) row[0], (LocalDate) row[1]);
    }
    Map<Long, String> plans = new HashMap<>();
    memberPlanRepository
        .findCoveringInGym(gymId, today)
        .forEach(m -> plans.putIfAbsent(m.getUserId(), m.getPlan().getName()));

    Comparator<MemberAttendanceResponse> longestAway =
        Comparator.comparing(
                MemberAttendanceResponse::lastClass,
                Comparator.nullsFirst(Comparator.<LocalDate>naturalOrder()))
            .thenComparing(MemberAttendanceResponse::userId);
    return userIds.stream()
        .map(
            id -> {
              int[] c = counts.getOrDefault(id, new int[3]);
              return new MemberAttendanceResponse(
                  id, c[0], c[1], c[2], last.get(id), plans.get(id));
            })
        .sorted(longestAway)
        .toList();
  }

  /**
   * A member's planning sheet (staff of any role): classes of the last {@value #SHEET_WEEKS_BACK}
   * weeks and the next {@value #SHEET_DAYS_AHEAD} days, and their missed classes.
   *
   * @param gymId The box.
   * @param userId The member.
   * @return The sheet.
   */
  public MemberPlanningResponse sheet(Long gymId, Long userId) {
    GymFactsService.requirePhysical(gymFactsService.factsOf(gymId));
    LocalDate today = GymFactsService.today(gymFactsService.factsOf(gymId), clock);
    Instant now = clock.instant();
    List<MemberClassResponse> classes =
        bookingRepository
            .findMemberBetween(
                gymId, userId, today.minusWeeks(SHEET_WEEKS_BACK), today.plusDays(SHEET_DAYS_AHEAD))
            .stream()
            .map(b -> toClass(b, now))
            .toList();
    return new MemberPlanningResponse(userId, classes, bookingService.missedInGym(gymId, userId));
  }

  /**
   * The caller's attendance week by week in every box (D299): facts only.
   *
   * @param weeks Weeks shown, the current one included (1 to {@value #MAX_SUMMARY_WEEKS}).
   * @param principal The caller.
   * @return One entry per box where they booked over these weeks.
   */
  public List<MyAttendanceResponse> mySummary(int weeks, StellarPrincipal principal) {
    if (weeks < 1 || weeks > MAX_SUMMARY_WEEKS) {
      throw new InvalidPlanningException("error.attendance.weeks.invalid", MAX_SUMMARY_WEEKS);
    }
    Instant now = clock.instant();
    LocalDate firstMonday =
        mondayOf(LocalDate.now(clock.withZone(ZoneOffset.UTC))).minusWeeks(weeks - 1L);
    // One day of margin on each side: the boxes' zones differ from UTC by less than a day.
    List<Booking> rows =
        bookingRepository.findMineBetween(
            principal.getId(), firstMonday.minusDays(1), firstMonday.plusWeeks(weeks).plusDays(1));
    Map<Long, List<Booking>> byGym =
        rows.stream()
            .collect(
                Collectors.groupingBy(
                    b -> b.getSlot().getGymId(), TreeMap::new, Collectors.toList()));
    List<MyAttendanceResponse> result = new ArrayList<>();
    byGym.forEach(
        (gymId, gymRows) -> {
          LocalDate gymMonday =
              mondayOf(GymFactsService.today(gymFactsService.factsOf(gymId), clock))
                  .minusWeeks(weeks - 1L);
          List<MyAttendanceResponse.Week> list = new ArrayList<>();
          for (int i = 0; i < weeks; i++) {
            LocalDate start = gymMonday.plusWeeks(i);
            LocalDate end = start.plusDays(6);
            int booked = 0;
            int present = 0;
            int absent = 0;
            int late = 0;
            for (Booking b : gymRows) {
              LocalDate day = b.getSlot().getLocalDate();
              if (day.isBefore(start) || day.isAfter(end) || !b.getSlot().isScheduled()) {
                continue;
              }
              if (b.isLateCancel() && !b.isBooked()) {
                late++;
              } else if (b.isBooked() && b.getSlot().hasStarted(now)) {
                booked++;
                if (b.isParticipant()) {
                  present++;
                } else {
                  absent++;
                }
              }
            }
            list.add(new MyAttendanceResponse.Week(start, booked, present, absent, late));
          }
          result.add(new MyAttendanceResponse(gymId, list));
        });
    return result;
  }

  // --- helpers ---

  private List<Slot> heldClasses(Long gymId, LocalDate from, LocalDate to) {
    Instant now = clock.instant();
    return slotRepository.findByGymBetween(gymId, from, to).stream()
        .filter(s -> s.isScheduled() && s.hasStarted(now))
        .toList();
  }

  private List<BookingFact> bookingFacts(List<Slot> slots) {
    if (slots.isEmpty()) {
      return List.of();
    }
    return bookingRepository.findBySlotIds(slots.stream().map(Slot::getId).toList()).stream()
        .map(
            b ->
                new BookingFact(
                    b.getSlot().getId(),
                    b.getUserId(),
                    b.getStatus(),
                    b.getAttendance(),
                    b.isLateCancel()))
        .toList();
  }

  private static ClassFact fact(Slot slot) {
    return new ClassFact(
        slot.getId(),
        slot.getTrack().getId(),
        slot.getLocalDate(),
        slot.getStartTime(),
        slot.getCapacity());
  }

  private static MemberClassResponse toClass(Booking b, Instant now) {
    Slot slot = b.getSlot();
    return new MemberClassResponse(
        slot.getId(),
        slot.getLocalDate(),
        slot.getStartTime(),
        slot.getTrack().getName(),
        b.getStatus(),
        b.getAttendance(),
        b.getCancelReason(),
        b.isLateCancel(),
        b.isExcused(),
        slot.hasStarted(now),
        b.isLeftWaitlist());
  }

  private static void checkPeriod(LocalDate from, LocalDate to) {
    if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= MAX_STATS_DAYS) {
      throw new InvalidPlanningException("error.slot.period.invalid", MAX_STATS_DAYS);
    }
  }

  private static LocalDate mondayOf(LocalDate day) {
    return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
  }
}
