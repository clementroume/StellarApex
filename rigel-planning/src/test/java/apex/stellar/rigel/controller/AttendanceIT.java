package apex.stellar.rigel.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import apex.stellar.rigel.config.BaseIntegrationTest;
import apex.stellar.rigel.model.entities.Booking;
import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.rigel.model.entities.Track;
import apex.stellar.rigel.model.enums.Attendance;
import apex.stellar.rigel.model.enums.BookingSource;
import apex.stellar.rigel.model.enums.BookingStatus;
import apex.stellar.rigel.model.enums.CancelReason;
import apex.stellar.rigel.model.enums.Discipline;
import apex.stellar.rigel.model.enums.SessionType;
import apex.stellar.rigel.model.enums.SlotStatus;
import apex.stellar.rigel.model.enums.TrackColor;
import apex.stellar.rigel.repository.BookingRepository;
import apex.stellar.rigel.repository.SlotRepository;
import apex.stellar.rigel.repository.TrackRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Lot G, PR 4: attendance statistics, member sheet and athlete summary (D298, D299). */
class AttendanceIT extends BaseIntegrationTest {

  // A box of its own: the statistics read every class of the box.
  private static final long GYM = 30L;
  private static final long OWNER = 301L;
  private static final long COACH = 302L;
  private static final long ALICE = 303L;
  private static final long BOB = 304L;
  private static final long CAROL = 305L;
  private static final String COACH_RIGHTS = "30:COACH:";
  private static final String ATHLETE_RIGHTS = "30:ATHLETE:";
  private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

  @Autowired private TrackRepository trackRepository;
  @Autowired private SlotRepository slotRepository;
  @Autowired private BookingRepository bookingRepository;

  private Track track;
  private Slot past;
  private Slot cancelled;
  private Slot coming;

  @BeforeEach
  void data() {
    track =
        trackRepository.save(
            Track.builder()
                .gymId(GYM)
                .name("WOD")
                .sessionType(SessionType.WOD)
                .discipline(Discipline.CROSSFIT)
                .color(TrackColor.BLUE)
                .build());
    Instant yesterday = Instant.now().minus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES);
    past = slot(yesterday, 4, SlotStatus.SCHEDULED);
    cancelled = slot(yesterday.minus(1, ChronoUnit.HOURS), 4, SlotStatus.CANCELLED);
    coming = slot(Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES), 4,
        SlotStatus.SCHEDULED);
    booking(past, ALICE, BookingStatus.BOOKED, null, false);
    booking(past, BOB, BookingStatus.BOOKED, Attendance.ABSENT, false);
    booking(past, CAROL, BookingStatus.CANCELLED, null, true);
    booking(cancelled, ALICE, BookingStatus.CANCELLED, null, false);
    booking(coming, ALICE, BookingStatus.BOOKED, null, false);
    when(antaresClient.memberIds(GYM)).thenReturn(List.of(OWNER, ALICE, BOB, CAROL));
  }

  private Slot slot(Instant start, int capacity, SlotStatus status) {
    Slot slot =
        Slot.builder()
            .gymId(GYM)
            .track(track)
            .localDate(LocalDate.ofInstant(start, PARIS))
            .startTime(LocalTime.ofInstant(start, PARIS))
            .startsAt(start)
            .endsAt(start.plus(Duration.ofHours(1)))
            .capacity(capacity)
            .build();
    slot.setStatus(status);
    return slotRepository.save(slot);
  }

  private void booking(
      Slot slot, long userId, BookingStatus status, Attendance attendance, boolean late) {
    Instant now = Instant.now();
    bookingRepository.save(
        Booking.builder()
            .slot(slot)
            .userId(userId)
            .status(status)
            .cancelReason(
                status == BookingStatus.CANCELLED
                    ? (slot.isScheduled() ? CancelReason.ATHLETE : CancelReason.SLOT_CANCELLED)
                    : null)
            .source(BookingSource.ATHLETE)
            .attendance(attendance)
            .lateCancel(late)
            .createdBy(userId)
            .createdAt(now)
            .updatedBy(userId)
            .updatedAt(now)
            .build());
  }

  private String from() {
    return LocalDate.now(PARIS).minusDays(7).toString();
  }

  private String to() {
    return LocalDate.now(PARIS).plusDays(7).toString();
  }

  @Test
  void staffReadTheAttendanceOfHeldClasses() throws Exception {
    mockMvc
        .perform(
            as(get("/rigel/gyms/{gymId}/stats", GYM), COACH, COACH_RIGHTS)
                .param("from", from())
                .param("to", to()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totals.classes").value(1))
        .andExpect(jsonPath("$.totals.places").value(4))
        .andExpect(jsonPath("$.totals.booked").value(2))
        .andExpect(jsonPath("$.totals.present").value(1))
        .andExpect(jsonPath("$.totals.absent").value(1))
        .andExpect(jsonPath("$.totals.lateCancels").value(1))
        .andExpect(jsonPath("$.totals.fillRate").value(0.5))
        .andExpect(jsonPath("$.totals.presenceRate").value(0.5))
        .andExpect(jsonPath("$.tracks[0].trackName").value("WOD"))
        .andExpect(jsonPath("$.slotTimes[0].figures.booked").value(2))
        .andExpect(jsonPath("$.weeks.length()").value(3));

    mockMvc
        .perform(
            as(get("/rigel/gyms/{gymId}/stats", GYM), ALICE, ATHLETE_RIGHTS)
                .param("from", from())
                .param("to", to()))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            as(get("/rigel/gyms/{gymId}/stats", GYM), COACH, COACH_RIGHTS)
                .param("from", "2026-01-01")
                .param("to", "2026-06-01"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void staffSeeWhoDropsOut() throws Exception {
    mockMvc
        .perform(
            as(get("/rigel/gyms/{gymId}/stats/members", GYM), COACH, COACH_RIGHTS)
                .param("from", from())
                .param("to", to()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(4))
        // Never came first, then the oldest last class
        .andExpect(jsonPath("$[0].lastClass").doesNotExist())
        .andExpect(jsonPath("$[3].userId").value(ALICE))
        .andExpect(jsonPath("$[3].present").value(1))
        .andExpect(jsonPath("$[?(@.userId == " + BOB + ")].absent").value(1))
        .andExpect(jsonPath("$[?(@.userId == " + CAROL + ")].lateCancels").value(1));
  }

  @Test
  void staffReadAMemberSheet() throws Exception {
    mockMvc
        .perform(
            as(get("/rigel/gyms/{gymId}/members/{userId}/planning", GYM, ALICE), COACH,
                COACH_RIGHTS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.classes.length()").value(3))
        .andExpect(jsonPath("$.classes[0].slotId").value(coming.getId()))
        .andExpect(jsonPath("$.classes[0].started").value(false))
        .andExpect(jsonPath("$.missed.gymId").value(GYM));
    mockMvc
        .perform(
            as(get("/rigel/gyms/{gymId}/members/{userId}/planning", GYM, BOB), ALICE,
                ATHLETE_RIGHTS))
        .andExpect(status().isForbidden());
  }

  @Test
  void anAthleteReadsTheirOwnWeeks() throws Exception {
    mockMvc
        .perform(as(get("/rigel/bookings/me/summary"), BOB, ATHLETE_RIGHTS).param("weeks", "2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].gymId").value(GYM))
        .andExpect(jsonPath("$[0].weeks.length()").value(2));
    mockMvc
        .perform(as(get("/rigel/bookings/me/summary"), BOB, ATHLETE_RIGHTS).param("weeks", "40"))
        .andExpect(status().isBadRequest());
  }
}
