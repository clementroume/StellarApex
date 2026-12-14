package apex.stellar.rigel.demo;

import apex.stellar.rigel.client.AntaresClient.GymFacts;
import apex.stellar.rigel.model.entities.Booking;
import apex.stellar.rigel.model.entities.GymPlanningSettings;
import apex.stellar.rigel.model.entities.MemberPlan;
import apex.stellar.rigel.model.entities.Plan;
import apex.stellar.rigel.model.entities.RecurringSlot;
import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.rigel.model.entities.Track;
import apex.stellar.rigel.model.enums.Attendance;
import apex.stellar.rigel.model.enums.BookingSource;
import apex.stellar.rigel.model.enums.BookingStatus;
import apex.stellar.rigel.model.enums.CancelReason;
import apex.stellar.rigel.model.enums.Discipline;
import apex.stellar.rigel.model.enums.PlanKind;
import apex.stellar.rigel.model.enums.SessionType;
import apex.stellar.rigel.model.enums.SlotStatus;
import apex.stellar.rigel.model.enums.TrackColor;
import apex.stellar.rigel.repository.BookingRepository;
import apex.stellar.rigel.repository.GymPlanningSettingsRepository;
import apex.stellar.rigel.repository.MemberPlanRepository;
import apex.stellar.rigel.repository.PlanRepository;
import apex.stellar.rigel.repository.RecurringSlotRepository;
import apex.stellar.rigel.repository.SessionRefRepository;
import apex.stellar.rigel.repository.SlotRepository;
import apex.stellar.rigel.repository.TrackRepository;
import apex.stellar.rigel.service.GymFactsService;
import apex.stellar.rigel.service.MemberNoticeService;
import apex.stellar.rigel.service.ParticipationService;
import apex.stellar.rigel.service.Recurrence;
import apex.stellar.rigel.service.ScheduleService;
import apex.stellar.rigel.service.SessionLinkService;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Planning of the demo box "Spartacus CrossFit" (D278, profile {@code demo}; delete this package to
 * retire the demo): tracks WOD and Haltéro, the recurring week, the classes of the last three weeks
 * with bookings and attendance of the demo athletes, and bookings in the coming days.
 *
 * <p>Gyms and users come from Antares (read by name in its schema, allowed in {@code demo} only).
 * The past classes link to the sessions of the Sparta program Rigel already knows (Aldebaran announces
 * them at each demo start, so the others link when their event arrives); their journals come through
 * the events once Rigel opens them: nothing is written in Aldebaran.
 * Seeds once: a box that already has tracks is left as is.
 */
@Slf4j
@Component
@Profile("demo")
public class DemoPlanningSeeder implements ApplicationRunner {

  static final String SPARTA_GYM = "Spartacus CrossFit";
  static final String OWNER = "owner.sparta@demo.test";
  static final String COACH = "coach.sparta@demo.test";
  static final List<String> ATHLETES =
      List.of("athlete.sparta@demo.test", "multi@demo.test", "hybrid.sparta@demo.test");

  /** Weeks of past classes written (with bookings and attendance). */
  static final int PAST_WEEKS = 3;

  /** Why the demo box cancelled a class (also marks the step as done). */
  static final String CANCEL_NOTE = "Box fermée pour travaux / Box closed for works";

  private final JdbcTemplate jdbcTemplate;
  private final TrackRepository trackRepository;
  private final RecurringSlotRepository recurringSlotRepository;
  private final SlotRepository slotRepository;
  private final BookingRepository bookingRepository;
  private final GymPlanningSettingsRepository settingsRepository;
  private final PlanRepository planRepository;
  private final MemberPlanRepository memberPlanRepository;
  private final GymFactsService gymFactsService;
  private final ScheduleService scheduleService;
  private final SessionRefRepository sessionRefRepository;
  private final SessionLinkService sessionLinkService;
  private final ParticipationService participationService;
  private final MemberNoticeService memberNoticeService;
  private final TransactionTemplate transactionTemplate;
  private final Clock clock;
  private final int maxAttempts;
  private final Duration retryDelay;

  /**
   * Creates the seeder.
   *
   * @param jdbcTemplate Access to the Antares tables.
   * @param trackRepository Tracks.
   * @param recurringSlotRepository Recurring week.
   * @param slotRepository Classes.
   * @param bookingRepository Bookings.
   * @param settingsRepository Booking settings of the boxes.
   * @param planRepository Plans of the boxes.
   * @param memberPlanRepository Plans given to the members.
   * @param gymFactsService The box's zone.
   * @param scheduleService Writes the coming classes.
   * @param sessionRefRepository Sessions known from Aldebaran.
   * @param sessionLinkService Links the past classes.
   * @param participationService Tells Aldebaran when the linked sessions end.
   * @param transactionManager Transactions of the background seeding.
   * @param clock The application clock.
   * @param maxAttempts Lookups before giving up.
   * @param retryDelay Delay between two lookups.
   */
  @SuppressWarnings("java:S107") // Spring wiring of the demo seeder
  public DemoPlanningSeeder(
      JdbcTemplate jdbcTemplate,
      TrackRepository trackRepository,
      RecurringSlotRepository recurringSlotRepository,
      SlotRepository slotRepository,
      BookingRepository bookingRepository,
      GymPlanningSettingsRepository settingsRepository,
      PlanRepository planRepository,
      MemberPlanRepository memberPlanRepository,
      GymFactsService gymFactsService,
      ScheduleService scheduleService,
      SessionRefRepository sessionRefRepository,
      SessionLinkService sessionLinkService,
      ParticipationService participationService,
      MemberNoticeService memberNoticeService,
      PlatformTransactionManager transactionManager,
      Clock clock,
      @Value("${rigel.demo-seeder.max-attempts:24}") int maxAttempts,
      @Value("${rigel.demo-seeder.retry-delay:5s}") Duration retryDelay) {
    this.jdbcTemplate = jdbcTemplate;
    this.trackRepository = trackRepository;
    this.recurringSlotRepository = recurringSlotRepository;
    this.slotRepository = slotRepository;
    this.bookingRepository = bookingRepository;
    this.settingsRepository = settingsRepository;
    this.planRepository = planRepository;
    this.memberPlanRepository = memberPlanRepository;
    this.gymFactsService = gymFactsService;
    this.scheduleService = scheduleService;
    this.sessionRefRepository = sessionRefRepository;
    this.sessionLinkService = sessionLinkService;
    this.participationService = participationService;
    this.memberNoticeService = memberNoticeService;
    this.transactionTemplate = new TransactionTemplate(transactionManager);
    this.clock = clock;
    this.maxAttempts = maxAttempts;
    this.retryDelay = retryDelay;
  }

  @Override
  public void run(ApplicationArguments args) {
    Thread.ofVirtual().name("demo-planning-seeder").start(this::seedWhenReady);
  }

  /** Retries until Antares' demo box and accounts exist and its internal API answers. */
  void seedWhenReady() {
    for (int attempt = 1; attempt <= maxAttempts; attempt++) {
      try {
        Ids ids = lookupIds();
        if (ids != null) {
          GymFacts facts = gymFactsService.factsOf(ids.gym());
          transactionTemplate.executeWithoutResult(
              tx -> {
                seed(ids, facts);
                seedBookingRules(ids, facts);
                seedPlans(ids, facts);
                seedNotices(ids, facts);
              });
          return;
        }
      } catch (RuntimeException e) {
        log.debug("Demo planning: Antares not ready yet ({})", e.getMessage());
      }
      try {
        Thread.sleep(retryDelay);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return;
      }
    }
    log.warn("Demo planning skipped: '{}' or its accounts not found", SPARTA_GYM);
  }

  private void seed(Ids ids, GymFacts facts) {
    if (!trackRepository.findByGymIdAndArchivedAtIsNullOrderBySortOrderAscNameAsc(ids.gym())
        .isEmpty()) {
      log.info("Demo planning: already seeded");
      return;
    }
    ZoneId zone = ZoneId.of(facts.timeZone());
    LocalDate today = GymFactsService.today(facts, clock);
    LocalDate from =
        today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(PAST_WEEKS);

    Track wod = track(ids.gym(), "WOD", SessionType.WOD, Discipline.CROSSFIT, TrackColor.BLUE, 0);
    Track halt =
        track(
            ids.gym(),
            "Haltéro",
            SessionType.SPECIALTY,
            Discipline.WEIGHTLIFTING,
            TrackColor.AMBER,
            1);
    List<RecurringSlot> rows = new ArrayList<>();
    String[] weekday = {"07:00", "12:15", "18:00", "19:00", "20:00"};
    for (int day = 1; day <= 5; day++) {
      for (int i = 0; i < weekday.length; i++) {
        rows.add(row(ids.gym(), wod, day, weekday[i], 60, 14, i % 2 == 0 ? ids.coach() : ids.owner(), from));
      }
    }
    rows.add(row(ids.gym(), wod, 6, "10:00", 90, 20, ids.coach(), from));
    rows.add(row(ids.gym(), halt, 2, "19:00", 75, 8, ids.owner(), from));
    rows.add(row(ids.gym(), halt, 4, "19:00", 75, 8, ids.owner(), from));
    recurringSlotRepository.saveAll(rows);

    // Past classes (started; opened by Rigel's task, which pushes the journals once linked)
    Instant now = clock.instant();
    int booked = 0;
    List<Slot> past = new ArrayList<>();
    for (RecurringSlot row : rows) {
      for (LocalDate day : Recurrence.days(row.getDayOfWeek(), from, null, from, today)) {
        Instant startsAt = Recurrence.instantOf(day, row.getStartTime(), zone);
        if (startsAt.isAfter(now)) {
          continue;
        }
        Slot slot = slotRepository.save(slot(row, day, startsAt));
        past.add(slot);
        booked += bookPast(slot, ids, now);
      }
    }
    Set<Long> affected = new HashSet<>();
    sessionLinkService.recomputeAuto(
        past, sessionRefRepository.findCovering(ids.gym(), from, today), affected);
    slotRepository.flush();
    participationService.slotsChanged(ids.gym(), affected);
    scheduleService.generate(ids.gym());

    // Coming bookings: the 18:00 WOD of the next three weekdays, and the next Haltéro class
    List<Slot> coming = slotRepository.findByGymBetween(ids.gym(), today, today.plusDays(7));
    int upcoming = 0;
    int halteroClasses = 0;
    for (Slot slot : coming) {
      boolean wodEvening =
          slot.getTrack().getId().equals(wod.getId())
              && slot.getStartTime().equals(LocalTime.of(18, 0))
              && slot.getLocalDate().isBefore(today.plusDays(4));
      boolean haltero = slot.getTrack().getId().equals(halt.getId()) && halteroClasses < 2;
      if (slot.getStartsAt().isAfter(now) && (wodEvening || haltero)) {
        if (haltero) {
          halteroClasses++;
        }
        for (Long athlete : ids.athletes()) {
          bookingRepository.save(booking(slot, athlete, null, now));
          upcoming++;
        }
      }
    }
    log.info(
        "Demo planning: {} recurring classes, {} past and {} coming bookings for '{}'",
        rows.size(),
        booked,
        upcoming,
        SPARTA_GYM);
  }

  /**
   * Lot G (D291-D293), once per box (the settings row marks it, so a base seeded before the lot
   * gets it too): a cancellation deadline, the missed-class rule, a full class with two members
   * waiting, and a late cancellation in the past.
   */
  private void seedBookingRules(Ids ids, GymFacts facts) {
    if (settingsRepository.existsById(ids.gym())) {
      return;
    }
    settingsRepository.save(
        GymPlanningSettings.builder()
            .gymId(ids.gym())
            .bookingWindowDays(GymPlanningSettings.DEFAULT_BOOKING_WINDOW_DAYS)
            .cancellationDeadlineMinutes(120)
            .noShowLimit(4)
            .noShowPeriodDays(30)
            .build());
    LocalDate today = GymFactsService.today(facts, clock);
    Instant now = clock.instant();
    List<Slot> week =
        slotRepository.findByGymBetween(ids.gym(), today.minusDays(7), today.plusDays(7));
    LocalTime noon = LocalTime.of(12, 15);
    // A full class in two days: the last athlete holds its only place, the others wait (D292)
    week.stream()
        .filter(s -> s.getStartTime().equals(noon) && s.getLocalDate().isAfter(today.plusDays(1)))
        .filter(s -> bookingRepository.countBooked(s.getId()) == 0)
        .findFirst()
        .ifPresent(
            slot -> {
              slot.setCapacity(1);
              List<Long> athletes = ids.athletes();
              bookingRepository.save(booking(slot, athletes.getLast(), null, now));
              for (int i = 0; i < athletes.size() - 1; i++) {
                Booking waiting = booking(slot, athletes.get(i), null, now);
                waiting.setStatus(BookingStatus.WAITLISTED);
                waiting.setWaitlistedAt(now.plusSeconds(i));
                bookingRepository.save(waiting);
              }
            });
    // A late cancellation last week (a missed class, D291)
    week.stream()
        .filter(s -> s.getStartTime().equals(noon) && s.getStartsAt().isBefore(now))
        .filter(
            s ->
                bookingRepository
                    .findBySlotIdAndUserId(s.getId(), ids.athletes().get(1))
                    .isEmpty())
        .findFirst()
        .ifPresent(
            slot -> {
              Booking late = booking(slot, ids.athletes().get(1), null, now);
              late.setStatus(BookingStatus.CANCELLED);
              late.setCancelReason(CancelReason.ATHLETE);
              late.setLateCancel(true);
              bookingRepository.save(late);
            });
    log.info("Demo planning: booking rules, waitlist and a late cancellation for '{}'", SPARTA_GYM);
  }

  /**
   * Lot G (D294-D295), once per box (no plan yet marks it): four plans, three given. The athlete holds a
   * pack from today (its coming bookings count), the multi-box account an unlimited plan, the hybrid
   * athlete a weekly Haltéro plan (the WOD classes are refused to them). Plans stay optional.
   */
  private void seedPlans(Ids ids, GymFacts facts) {
    if (!planRepository.findByGymIdAndArchivedAtIsNullOrderBySortOrderAscNameAsc(ids.gym()).isEmpty()) {
      return;
    }
    Long halteroTrack =
        trackRepository.findByGymIdAndArchivedAtIsNullOrderBySortOrderAscNameAsc(ids.gym()).stream()
            .filter(t -> t.getSessionType() == SessionType.SPECIALTY)
            .map(Track::getId)
            .findFirst()
            .orElse(null);
    Plan unlimited = plan(ids.gym(), "Illimité", PlanKind.UNLIMITED, null, 0, null);
    plan(ids.gym(), "3 cours / semaine", PlanKind.WEEKLY, 3, 1, null);
    Plan pack = plan(ids.gym(), "Carte 10 cours", PlanKind.PACK, 10, 2, null);
    Plan haltero = plan(ids.gym(), "Haltéro", PlanKind.WEEKLY, 2, 3, halteroTrack);
    LocalDate today = GymFactsService.today(facts, clock);
    Instant now = clock.instant();
    List<Long> athletes = ids.athletes();
    give(ids, athletes.getFirst(), pack, today, today.plusDays(90), now);
    give(ids, athletes.get(1), unlimited, today.minusDays(30), null, now);
    if (halteroTrack != null) {
      give(ids, athletes.getLast(), haltero, today, null, now);
    }
    log.info("Demo planning: plans for '{}'", SPARTA_GYM);
  }

  private Plan plan(Long gymId, String name, PlanKind kind, Integer max, int order, Long trackId) {
    return planRepository.save(
        Plan.builder()
            .gymId(gymId)
            .name(name)
            .kind(kind)
            .maxBookings(max)
            .sortOrder(order)
            .trackIds(trackId == null ? new HashSet<>() : new HashSet<>(Set.of(trackId)))
            .build());
  }

  /**
   * Lot G (D296), once per box (a class cancelled with {@link #CANCEL_NOTE}, or any notification of
   * the demo athlete in Antares, marks it): the bell of the demo athletes, through the real notices. The box
   * cancels its last coming class with bookings (its members are told), and the athlete's next
   * booking becomes a place obtained from the waitlist.
   */
  private void seedNotices(Ids ids, GymFacts facts) {
    Long athlete = ids.athletes().getFirst();
    Boolean done =
        jdbcTemplate.queryForObject(
            "select exists(select 1 from rigel.slots s where s.gym_id = ? and s.cancel_note = ?)"
                + " or exists(select 1 from antares.notifications n where n.user_id = ?)",
            Boolean.class,
            ids.gym(),
            CANCEL_NOTE,
            athlete);
    if (Boolean.TRUE.equals(done)) {
      return;
    }
    Instant now = clock.instant();
    LocalDate today = GymFactsService.today(facts, clock);
    List<Slot> coming =
        slotRepository.findByGymBetween(ids.gym(), today, today.plusDays(7)).stream()
            .filter(s -> s.isScheduled() && s.getStartsAt().isAfter(now) && s.getCapacity() > 1)
            .sorted(Comparator.comparing(Slot::getStartsAt))
            .toList();
    Booking next =
        coming.stream()
            .flatMap(s -> bookingRepository.findBySlotIdAndUserId(s.getId(), athlete).stream())
            .filter(Booking::isBooked)
            .findFirst()
            .orElse(null);
    coming.reversed().stream()
        .filter(s -> next == null || !s.getId().equals(next.getSlot().getId()))
        .filter(s -> bookingRepository.countBooked(s.getId()) > 0)
        .findFirst()
        .ifPresent(
            slot -> {
              slot.setStatus(SlotStatus.CANCELLED);
              slot.setCancelNote(CANCEL_NOTE);
              for (Booking booking :
                  bookingRepository.findBySlotIdOrderByCreatedAtAsc(slot.getId())) {
                if (booking.isBooked() || booking.isWaitlisted()) {
                  memberNoticeService.slotCancelled(
                      slot, booking.getUserId(), booking.isWaitlisted());
                  booking.setStatus(BookingStatus.CANCELLED);
                  booking.setCancelReason(CancelReason.SLOT_CANCELLED);
                  booking.setUpdatedAt(now);
                }
              }
              participationService.slotsChanged(
                  ids.gym(), Collections.singleton(slot.getSessionId()));
            });
    if (next != null) {
      Slot slot = next.getSlot();
      next.setSource(BookingSource.WAITLIST);
      next.setWaitlistedAt(now.minus(Duration.ofDays(1)));
      next.setPromotedAt(now.minus(Duration.ofHours(2)));
      int deadline =
          settingsRepository
              .findById(ids.gym())
              .map(GymPlanningSettings::getCancellationDeadlineMinutes)
              .orElse(0);
      LocalDateTime cancelUntil =
          deadline <= 0
              ? null
              : LocalDateTime.ofInstant(
                  slot.getStartsAt().minus(Duration.ofMinutes(deadline)),
                  ZoneId.of(facts.timeZone()));
      memberNoticeService.promoted(slot, athlete, cancelUntil, List.of());
    }
    log.info("Demo planning: notices for '{}'", SPARTA_GYM);
  }

  private void give(Ids ids, Long userId, Plan plan, LocalDate from, LocalDate until, Instant now) {
    memberPlanRepository.save(
        MemberPlan.builder()
            .gymId(ids.gym())
            .userId(userId)
            .plan(plan)
            .validFrom(from)
            .validUntil(until)
            .createdBy(ids.owner())
            .createdAt(now)
            .updatedBy(ids.owner())
            .updatedAt(now)
            .build());
  }

  /** Books the demo athletes in some past classes, one of them absent now and then. */
  private int bookPast(Slot slot, Ids ids, Instant now) {
    int count = 0;
    int dayIndex = slot.getLocalDate().getDayOfYear();
    boolean evening = slot.getStartTime().equals(LocalTime.of(18, 0));
    boolean haltero = slot.getTrack().getSessionType() == SessionType.SPECIALTY;
    for (int i = 0; i < ids.athletes().size(); i++) {
      boolean comes = haltero ? i == 0 : evening && (dayIndex + i) % 3 != 0;
      if (comes) {
        Attendance attendance = (dayIndex + i) % 7 == 0 ? Attendance.ABSENT : Attendance.PRESENT;
        bookingRepository.save(booking(slot, ids.athletes().get(i), attendance, now));
        count++;
      }
    }
    return count;
  }

  private Track track(
      Long gymId, String name, SessionType type, Discipline discipline, TrackColor color, int order) {
    return trackRepository.save(
        Track.builder()
            .gymId(gymId)
            .name(name)
            .sessionType(type)
            .discipline(discipline)
            .color(color)
            .sortOrder(order)
            .build());
  }

  private static RecurringSlot row(
      Long gymId,
      Track track,
      int day,
      String time,
      int minutes,
      int capacity,
      Long coachId,
      LocalDate from) {
    return RecurringSlot.builder()
        .gymId(gymId)
        .track(track)
        .dayOfWeek((short) day)
        .startTime(LocalTime.parse(time))
        .durationMinutes(minutes)
        .capacity(capacity)
        .coachId(coachId)
        .validFrom(from)
        .build();
  }

  private static Slot slot(RecurringSlot row, LocalDate day, Instant startsAt) {
    return Slot.builder()
        .gymId(row.getGymId())
        .track(row.getTrack())
        .recurringSlot(row)
        .localDate(day)
        .startTime(row.getStartTime())
        .startsAt(startsAt)
        .endsAt(startsAt.plusSeconds(60L * row.getDurationMinutes()))
        .capacity(row.getCapacity())
        .coachId(row.getCoachId())
        .build();
  }

  private static Booking booking(Slot slot, Long userId, Attendance attendance, Instant now) {
    return Booking.builder()
        .slot(slot)
        .userId(userId)
        .status(BookingStatus.BOOKED)
        .source(BookingSource.ATHLETE)
        .attendance(attendance)
        .createdBy(userId)
        .createdAt(now)
        .updatedBy(userId)
        .updatedAt(now)
        .build();
  }

  private Ids lookupIds() {
    Long gym = findId("SELECT id FROM antares.gyms WHERE name = ?", SPARTA_GYM);
    Long owner = findId("SELECT id FROM antares.users WHERE email = ?", OWNER);
    Long coach = findId("SELECT id FROM antares.users WHERE email = ?", COACH);
    List<Long> athletes = new ArrayList<>();
    for (String email : ATHLETES) {
      Long id = findId("SELECT id FROM antares.users WHERE email = ?", email);
      if (id != null) {
        athletes.add(id);
      }
    }
    if (gym == null || owner == null || coach == null || athletes.isEmpty()) {
      return null;
    }
    return new Ids(gym, owner, coach, athletes);
  }

  private Long findId(String sql, String key) {
    List<Long> ids = jdbcTemplate.queryForList(sql, Long.class, key);
    return ids.isEmpty() ? null : ids.getFirst();
  }

  private record Ids(Long gym, Long owner, Long coach, List<Long> athletes) {}
}
