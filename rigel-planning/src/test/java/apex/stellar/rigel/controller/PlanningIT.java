package apex.stellar.rigel.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import apex.stellar.rigel.config.BaseIntegrationTest;
import apex.stellar.rigel.model.entities.Booking;
import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.rigel.model.entities.Track;
import apex.stellar.rigel.model.enums.BookingSource;
import apex.stellar.rigel.model.enums.BookingStatus;
import apex.stellar.rigel.model.enums.CancelReason;
import apex.stellar.rigel.model.enums.Discipline;
import apex.stellar.rigel.model.enums.SessionLink;
import apex.stellar.rigel.model.enums.SessionType;
import apex.stellar.rigel.model.enums.TrackColor;
import apex.stellar.rigel.repository.BookingRepository;
import apex.stellar.rigel.repository.SlotRepository;
import apex.stellar.rigel.repository.TrackRepository;
import apex.stellar.rigel.service.SlotOpeningService;
import apex.stellar.sol.events.EventPublisher;
import apex.stellar.sol.events.contract.EventTypes;
import apex.stellar.sol.events.contract.MembershipEnded;
import apex.stellar.sol.events.contract.SessionUpserted;
import apex.stellar.sol.identity.GymRole;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/** The planning end to end: week, classes, bookings, attendance and events (lot F). */
class PlanningIT extends BaseIntegrationTest {

  private static final long GYM = 10L;
  private static final long OWNER = 1L;
  private static final long COACH = 2L;
  private static final long ATHLETE = 3L;
  private static final long OTHER = 4L;
  private static final String OWNER_RIGHTS = "10:OWNER:WOD_WRITE+MANAGE_SCHEDULE";
  private static final String COACH_RIGHTS = "10:COACH:";
  private static final String ATHLETE_RIGHTS = "10:ATHLETE:";
  private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

  @Autowired private TrackRepository trackRepository;
  @Autowired private SlotRepository slotRepository;
  @Autowired private BookingRepository bookingRepository;
  @Autowired private SlotOpeningService slotOpeningService;
  @Autowired private EventPublisher eventPublisher;
  @Autowired private TransactionTemplate transactionTemplate;

  private LocalDate inDays(int days) {
    return LocalDate.now(PARIS).plusDays(days);
  }

  private long createTrack(String name) throws Exception {
    String body =
        mockMvc
            .perform(
                as(post("/rigel/gyms/{gymId}/tracks", GYM), OWNER, OWNER_RIGHTS)
                    .content(
                        """
                        {"name": "%s", "sessionType": "WOD", "discipline": "CROSSFIT",
                         "color": "BLUE"}"""
                            .formatted(name)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return objectMapper.readTree(body).get("id").asLong();
  }

  private long createOneOff(long trackId, LocalDate date, String time, int capacity)
      throws Exception {
    String body =
        mockMvc
            .perform(
                as(post("/rigel/gyms/{gymId}/slots", GYM), OWNER, OWNER_RIGHTS)
                    .content(
                        """
                        {"trackId": %d, "date": "%s", "startTime": "%s",
                         "durationMinutes": 60, "capacity": %d}"""
                            .formatted(trackId, date, time, capacity)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return objectMapper.readTree(body).get("id").asLong();
  }

  private List<Map<String, Object>> outbox(String type) {
    return jdbcTemplate.queryForList(
        "select payload::text as payload from rigel.outbox_events where type = ? order by created_at",
        type);
  }

  @Test
  void onlyScheduleManagersWriteTracks() throws Exception {
    mockMvc
        .perform(
            as(post("/rigel/gyms/{gymId}/tracks", GYM), COACH, COACH_RIGHTS)
                .content(
                    "{\"name\": \"WOD\", \"sessionType\": \"WOD\", \"discipline\": \"CROSSFIT\","
                        + " \"color\": \"BLUE\"}"))
        .andExpect(status().isForbidden());
    createTrack("WOD");
    mockMvc
        .perform(as(get("/rigel/gyms/{gymId}/tracks", GYM), ATHLETE, ATHLETE_RIGHTS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].name").value("WOD"))
        .andExpect(jsonPath("$[0].capabilities.canModify").value(false));
    mockMvc
        .perform(as(get("/rigel/gyms/{gymId}/tracks", GYM), ATHLETE, "11:ATHLETE:"))
        .andExpect(status().isForbidden());
  }

  @Test
  void recurringWeekWritesLinkedClassesAndSplitsFromADay() throws Exception {
    LocalDate day = inDays(3);
    jdbcTemplate.update(
        "insert into rigel.session_refs values (500, ?, 'WOD', 'CROSSFIT', ?, ?, 'Fran day')",
        GYM,
        day,
        day);
    long trackId = createTrack("WOD");
    String body =
        mockMvc
            .perform(
                as(post("/rigel/gyms/{gymId}/recurring-slots", GYM), OWNER, OWNER_RIGHTS)
                    .content(
                        """
                        {"trackId": %d, "dayOfWeek": %d, "startTime": "18:00",
                         "durationMinutes": 60, "capacity": 10}"""
                            .formatted(trackId, day.getDayOfWeek().getValue())))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    long rowId = objectMapper.readTree(body).get("id").asLong();

    // Classes written over the horizon (14 + 7 days), the first one linked to its session
    List<Slot> slots = slotRepository.findByGymBetween(GYM, inDays(0), inDays(21));
    assertThat(slots).extracting(Slot::getLocalDate).contains(day, day.plusWeeks(1));
    Slot first = slots.stream().filter(s -> s.getLocalDate().equals(day)).findFirst().orElseThrow();
    assertThat(first.getSessionId()).isEqualTo(500L);
    assertThat(first.getSessionLink()).isEqualTo(SessionLink.AUTO);
    assertThat(outbox(EventTypes.SESSION_SLOTS_CHANGED)).isNotEmpty();

    mockMvc
        .perform(as(post("/rigel/slots/{id}/bookings", first.getId()), ATHLETE, ATHLETE_RIGHTS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.slot.booked").value(1))
        .andExpect(jsonPath("$.slot.sessionTitle").value("Fran day"))
        .andExpect(jsonPath("$.slot.myBooking.status").value("BOOKED"))
        .andExpect(jsonPath("$.bookings").doesNotExist());

    // From tomorrow at 19:00: the booked class keeps its member, the others are written again
    mockMvc
        .perform(
            as(put("/rigel/recurring-slots/{id}", rowId).param("from", inDays(1).toString()),
                    OWNER, OWNER_RIGHTS)
                .content(
                    """
                    {"trackId": %d, "dayOfWeek": %d, "startTime": "19:00",
                     "durationMinutes": 60, "capacity": 12}"""
                        .formatted(trackId, day.getDayOfWeek().getValue())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.validFrom").value(inDays(1).toString()));

    List<Slot> after = slotRepository.findByGymBetween(GYM, day, day.plusWeeks(1));
    assertThat(after).hasSize(2);
    assertThat(after).allMatch(s -> s.getStartTime().equals(LocalTime.of(19, 0)));
    assertThat(after).allMatch(s -> s.getCapacity() == 12);
    assertThat(after.getFirst().getId()).isEqualTo(first.getId());
    assertThat(bookingRepository.countBooked(first.getId())).isEqualTo(1);
  }

  @Test
  void bookingRulesAndWhoSeesTheBooked() throws Exception {
    long trackId = createTrack("WOD");
    LocalDate day = inDays(3);
    long slotId = createOneOff(trackId, day, "10:00", 1);
    long overlapping = createOneOff(trackId, day, "10:30", 5);
    long later = createOneOff(trackId, inDays(20), "10:00", 5);

    mockMvc
        .perform(as(post("/rigel/slots/{id}/bookings", slotId), ATHLETE, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
    mockMvc
        .perform(as(post("/rigel/slots/{id}/bookings", slotId), OTHER, ATHLETE_RIGHTS))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CLASS_FULL"));
    mockMvc
        .perform(as(post("/rigel/slots/{id}/bookings", overlapping), ATHLETE, ATHLETE_RIGHTS))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CLASS_OVERLAP"));
    mockMvc
        .perform(as(post("/rigel/slots/{id}/bookings", later), ATHLETE, ATHLETE_RIGHTS))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("BOOKING_NOT_OPEN"));

    // Staff add a member to a full class
    when(antaresClient.memberRole(GYM, OTHER)).thenReturn(GymRole.ATHLETE);
    mockMvc
        .perform(
            as(post("/rigel/slots/{id}/bookings", slotId), COACH, COACH_RIGHTS)
                .content("{\"userId\": %d}".formatted(OTHER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.slot.booked").value(2))
        .andExpect(jsonPath("$.bookings.length()").value(2));

    // Who is booked: staff only (D282)
    mockMvc
        .perform(as(get("/rigel/slots/{id}", slotId), ATHLETE, ATHLETE_RIGHTS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.bookings").doesNotExist())
        .andExpect(jsonPath("$.slot.capabilities.canCancelBooking").value(true))
        .andExpect(jsonPath("$.slot.capabilities.canTakeAttendance").value(false));
    mockMvc
        .perform(as(get("/rigel/slots/{id}", slotId), COACH, COACH_RIGHTS))
        .andExpect(jsonPath("$.bookings.length()").value(2));

    // An athlete never books for someone else
    mockMvc
        .perform(
            as(post("/rigel/slots/{id}/bookings", overlapping), ATHLETE, ATHLETE_RIGHTS)
                .content("{\"userId\": %d}".formatted(OTHER)))
        .andExpect(status().isForbidden());

    mockMvc
        .perform(
            as(get("/rigel/bookings/me").param("from", day.toString()).param("to", day.toString()),
                ATHLETE, ATHLETE_RIGHTS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].id").value(slotId));
  }

  @Test
  void openingPresumesPresenceAndAttendanceMovesTheJournal() throws Exception {
    Track track =
        trackRepository.save(
            Track.builder()
                .gymId(GYM)
                .name("WOD")
                .sessionType(SessionType.WOD)
                .discipline(Discipline.CROSSFIT)
                .color(TrackColor.BLUE)
                .build());
    Instant start = Instant.now().minus(10, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MINUTES);
    Slot slot =
        slotRepository.save(
            Slot.builder()
                .gymId(GYM)
                .track(track)
                .localDate(LocalDate.ofInstant(start, PARIS))
                .startTime(LocalTime.ofInstant(start, PARIS))
                .startsAt(start)
                .endsAt(start.plus(Duration.ofHours(1)))
                .capacity(10)
                .sessionId(600L)
                .sessionLink(SessionLink.MANUAL)
                .build());
    Instant now = Instant.now();
    bookingRepository.save(
        Booking.builder()
            .slot(slot)
            .userId(ATHLETE)
            .status(BookingStatus.BOOKED)
            .source(BookingSource.ATHLETE)
            .createdBy(ATHLETE)
            .createdAt(now)
            .updatedBy(ATHLETE)
            .updatedAt(now)
            .build());

    assertThat(slotOpeningService.openStarted()).isEqualTo(1);
    assertThat(slotOpeningService.openStarted()).isZero();
    assertThat(outbox(EventTypes.PARTICIPATION_CONFIRMED))
        .singleElement()
        .satisfies(row -> assertThat(row.get("payload").toString()).contains("\"userId\": 3"));

    mockMvc
        .perform(
            as(put("/rigel/slots/{id}/bookings/{userId}/attendance", slot.getId(), ATHLETE),
                    COACH, COACH_RIGHTS)
                .content("{\"attendance\": \"ABSENT\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.bookings[0].attendance").value("ABSENT"));
    assertThat(outbox(EventTypes.PARTICIPATION_REVOKED)).hasSize(1);

    // The athlete cannot cancel once the class started
    mockMvc
        .perform(
            as(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                    "/rigel/slots/{id}/bookings/{userId}", slot.getId(), ATHLETE),
                ATHLETE, ATHLETE_RIGHTS))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CLASS_STARTED"));
  }

  @Test
  void eventsGoThroughTheBrokerToTheirHandlers() throws Exception {
    long trackId = createTrack("WOD");
    LocalDate day = inDays(3);
    long slotId = createOneOff(trackId, day, "10:00", 5);
    mockMvc
        .perform(as(post("/rigel/slots/{id}/bookings", slotId), ATHLETE, ATHLETE_RIGHTS))
        .andExpect(status().isOk());

    // A session of Aldebaran: the class links to it
    transactionTemplate.executeWithoutResult(
        tx ->
            eventPublisher.publish(
                EventTypes.SESSION_UPSERTED,
                new SessionUpserted(700L, GYM, "WOD", "CROSSFIT", day, day, "Murph")));
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(
            () -> assertThat(slotRepository.findById(slotId).orElseThrow().getSessionId())
                .isEqualTo(700L));

    // A membership ended in Antares: the member's places are freed
    transactionTemplate.executeWithoutResult(
        tx ->
            eventPublisher.publish(
                EventTypes.MEMBERSHIP_ENDED, new MembershipEnded(GYM, ATHLETE, "INACTIVE")));
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(
            () ->
                assertThat(bookingRepository.findBySlotIdAndUserId(slotId, ATHLETE).orElseThrow())
                    .satisfies(
                        b -> {
                          assertThat(b.getStatus()).isEqualTo(BookingStatus.CANCELLED);
                          assertThat(b.getCancelReason()).isEqualTo(CancelReason.MEMBERSHIP_ENDED);
                        }));
  }
}
