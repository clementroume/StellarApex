package apex.stellar.rigel.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import apex.stellar.rigel.model.enums.TrackColor;
import apex.stellar.rigel.repository.BookingRepository;
import apex.stellar.rigel.repository.SlotRepository;
import apex.stellar.rigel.repository.TrackRepository;
import apex.stellar.rigel.service.PlanningEventService;
import apex.stellar.rigel.service.SlotOpeningService;
import apex.stellar.rigel.service.WaitlistService;
import apex.stellar.sol.events.contract.EventTypes;
import apex.stellar.sol.events.contract.MembershipEnded;
import apex.stellar.sol.identity.GymRole;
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
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/** Lot G, PR 1: cancellation deadline, waitlist, missed classes, next class (D291-D293, D300). */
class WaitlistIT extends BaseIntegrationTest {

  private static final long GYM = 10L;
  private static final long OWNER = 1L;
  private static final long COACH = 2L;
  private static final long ALICE = 3L;
  private static final long BOB = 4L;
  private static final long CAROL = 5L;
  private static final long DAVE = 6L;
  private static final String OWNER_RIGHTS = "10:OWNER:WOD_WRITE+MANAGE_SCHEDULE";
  private static final String COACH_RIGHTS = "10:COACH:";
  private static final String ATHLETE_RIGHTS = "10:ATHLETE:";
  private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

  @Autowired private TrackRepository trackRepository;
  @Autowired private SlotRepository slotRepository;
  @Autowired private BookingRepository bookingRepository;
  @Autowired private SlotOpeningService slotOpeningService;
  @Autowired private WaitlistService waitlistService;
  @Autowired private PlanningEventService planningEventService;
  @Autowired private TransactionTemplate transactionTemplate;

  private Track track;

  @BeforeEach
  void track() {
    track =
        trackRepository.save(
            Track.builder()
                .gymId(GYM)
                .name("WOD")
                .sessionType(SessionType.WOD)
                .discipline(Discipline.CROSSFIT)
                .color(TrackColor.BLUE)
                .build());
  }

  private Slot slotAt(Instant start, int capacity) {
    return slotRepository.save(
        Slot.builder()
            .gymId(GYM)
            .track(track)
            .localDate(LocalDate.ofInstant(start, PARIS))
            .startTime(LocalTime.ofInstant(start, PARIS))
            .startsAt(start)
            .endsAt(start.plus(Duration.ofHours(1)))
            .capacity(capacity)
            .build());
  }

  private static Instant inMinutes(long minutes) {
    return Instant.now().plus(minutes, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MINUTES);
  }

  private void settings(String json) throws Exception {
    mockMvc
        .perform(as(put("/rigel/gyms/{gymId}/settings", GYM), OWNER, OWNER_RIGHTS).content(json))
        .andExpect(status().isOk());
  }

  private void book(long slotId, long userId) throws Exception {
    mockMvc
        .perform(as(post("/rigel/slots/{id}/bookings", slotId), userId, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
  }

  private void join(long slotId, long userId) throws Exception {
    mockMvc
        .perform(as(post("/rigel/slots/{id}/waitlist", slotId), userId, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
  }

  /** The notices of one type written to the outbox for a class (other tests share the base). */
  private List<JsonNode> notices(String type, long slotId) {
    return jdbcTemplate
        .queryForList(
            "select payload::text from rigel.outbox_events where type = ? order by created_at",
            String.class,
            type)
        .stream()
        .map(objectMapper::readTree)
        .filter(payload -> payload.get("slotId").asLong() == slotId)
        .toList();
  }

  private Booking row(long slotId, long userId) {
    return bookingRepository.findBySlotIdAndUserId(slotId, userId).orElseThrow();
  }

  @Test
  void aFreedPlaceGoesToTheFirstMemberWaiting() throws Exception {
    Slot slot = slotAt(inMinutes(24 * 60), 1);
    Slot overlapping = slotAt(inMinutes(24 * 60 + 30), 1);
    book(slot.getId(), ALICE);
    book(overlapping.getId(), CAROL);

    // A class with a place is booked, not waited for
    Slot open = slotAt(inMinutes(3 * 24 * 60), 5);
    mockMvc
        .perform(as(post("/rigel/slots/{id}/waitlist", open.getId()), BOB, ATHLETE_RIGHTS))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CLASS_NOT_FULL"));
    // A coach trains too: any role waits
    mockMvc
        .perform(as(post("/rigel/slots/{id}/waitlist", overlapping.getId()), COACH, COACH_RIGHTS))
        .andExpect(status().isOk());
    assertThat(row(overlapping.getId(), COACH).getStatus()).isEqualTo(BookingStatus.WAITLISTED);

    join(slot.getId(), BOB);
    join(overlapping.getId(), BOB);
    mockMvc
        .perform(as(get("/rigel/slots/{id}", slot.getId()), BOB, ATHLETE_RIGHTS))
        .andExpect(jsonPath("$.slot.waitlisted").value(1))
        .andExpect(jsonPath("$.slot.myBooking.waitlistPosition").value(1))
        .andExpect(jsonPath("$.slot.capabilities.canLeaveWaitlist").value(true))
        .andExpect(jsonPath("$.slot.capabilities.canBook").value(false));
    mockMvc
        .perform(as(get("/rigel/slots/{id}", slot.getId()), CAROL, ATHLETE_RIGHTS))
        .andExpect(jsonPath("$.slot.bookingRefusal").value("CLASS_FULL"))
        .andExpect(jsonPath("$.slot.capabilities.canJoinWaitlist").value(true));

    // Alice cancels: Bob gets her place and leaves the waitlist of the overlapping class
    mockMvc
        .perform(
            as(delete("/rigel/slots/{id}/bookings/{userId}", slot.getId(), ALICE),
                ALICE, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
    Booking promoted = row(slot.getId(), BOB);
    assertThat(promoted.getStatus()).isEqualTo(BookingStatus.BOOKED);
    assertThat(promoted.getSource()).isEqualTo(BookingSource.WAITLIST);
    assertThat(promoted.getPromotedAt()).isNotNull();
    assertThat(row(overlapping.getId(), BOB).getCancelReason())
        .isEqualTo(CancelReason.PROMOTED_ELSEWHERE);
    assertThat(row(overlapping.getId(), COACH).getStatus()).isEqualTo(BookingStatus.WAITLISTED);
    assertThat(row(slot.getId(), ALICE).isLateCancel()).isFalse();
    // Antares tells Bob, and that he left the other waitlist
    List<JsonNode> promotedNotices = notices(EventTypes.BOOKING_PROMOTED, slot.getId());
    assertThat(promotedNotices).hasSize(1);
    assertThat(promotedNotices.getFirst().get("userId").asLong()).isEqualTo(BOB);
    assertThat(promotedNotices.getFirst().get("trackName").asString()).isEqualTo("WOD");
    assertThat(promotedNotices.getFirst().get("withdrawn").get(0).get("slotId").asLong())
        .isEqualTo(overlapping.getId());
    assertThat(notices(EventTypes.PLACE_FREED, slot.getId())).isEmpty();
  }

  @Test
  void aPlaceFreedWhileThePromotionFailsStaysTheWaitlists() throws Exception {
    Slot slot = slotAt(inMinutes(24 * 60), 1);
    book(slot.getId(), ALICE);
    // A coach waits (staff: no plan needed), then the box requires plans
    mockMvc
        .perform(as(post("/rigel/slots/{id}/waitlist", slot.getId()), COACH, COACH_RIGHTS))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            as(put("/rigel/gyms/{gymId}/settings", GYM), OWNER, OWNER_RIGHTS)
                .content("{\"bookingWindowDays\": 14, \"plansRequired\": true}"))
        .andExpect(status().isOk());
    // Antares is unavailable: the coach's role cannot be checked, the promotion fails
    when(antaresClient.memberRole(GYM, COACH)).thenThrow(new IllegalStateException("Antares down"));
    mockMvc
        .perform(
            as(delete("/rigel/slots/{id}/bookings/{userId}", slot.getId(), ALICE),
                ALICE, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
    assertThat(row(slot.getId(), COACH).getStatus()).isEqualTo(BookingStatus.WAITLISTED);
    assertThat(slotRepository.findById(slot.getId()).orElseThrow().getPromotionDueAt()).isNotNull();

    // Meanwhile the place is the waitlist's: a member cannot take it for themselves
    mockMvc
        .perform(as(get("/rigel/slots/{id}", slot.getId()), OWNER, OWNER_RIGHTS))
        .andExpect(jsonPath("$.slot.bookingRefusal").value("WAITLIST_PRIORITY"))
        .andExpect(jsonPath("$.slot.capabilities.canBook").value(false))
        .andExpect(jsonPath("$.slot.capabilities.canJoinWaitlist").value(true));
    mockMvc
        .perform(as(post("/rigel/slots/{id}/bookings", slot.getId()), OWNER, OWNER_RIGHTS))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("WAITLIST_PRIORITY"));
    // ...but may wait behind the coach
    mockMvc
        .perform(as(post("/rigel/slots/{id}/waitlist", slot.getId()), OWNER, OWNER_RIGHTS))
        .andExpect(status().isOk());

    // Antares is back: the catch-up gives the place to the coach and ends the priority
    doReturn(GymRole.COACH).when(antaresClient).memberRole(GYM, COACH);
    assertThat(waitlistService.promoteAll()).isEqualTo(1);
    assertThat(row(slot.getId(), COACH).getStatus()).isEqualTo(BookingStatus.BOOKED);
    assertThat(slotRepository.findById(slot.getId()).orElseThrow().getPromotionDueAt()).isNull();
  }

  @Test
  void staffMayStillGiveAHeldPlaceAndNobodyWaitingHoldsNothing() throws Exception {
    Slot slot = slotAt(inMinutes(24 * 60), 2);
    book(slot.getId(), ALICE);
    // A place freed and no pass ran yet, with nobody waiting: anyone books it
    Slot freed = slotRepository.findById(slot.getId()).orElseThrow();
    freed.setPromotionDueAt(Instant.now());
    slotRepository.save(freed);
    book(slot.getId(), CAROL);

    // With someone waiting, staff may still add a member (walk-in, phone call)
    Slot full = slotAt(inMinutes(2 * 24 * 60), 1);
    book(full.getId(), ALICE);
    join(full.getId(), BOB);
    Slot held = slotRepository.findById(full.getId()).orElseThrow();
    held.setCapacity(2);
    held.setPromotionDueAt(Instant.now());
    slotRepository.save(held);
    mockMvc
        .perform(as(post("/rigel/slots/{id}/bookings", full.getId()), CAROL, ATHLETE_RIGHTS))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("WAITLIST_PRIORITY"));
    when(antaresClient.memberRole(GYM, DAVE)).thenReturn(GymRole.ATHLETE);
    mockMvc
        .perform(
            as(post("/rigel/slots/{id}/bookings", full.getId()), OWNER, OWNER_RIGHTS)
                .content("{\"userId\": " + DAVE + "}"))
        .andExpect(status().isOk());
    assertThat(row(full.getId(), DAVE).getStatus()).isEqualTo(BookingStatus.BOOKED);
  }

  @Test
  void aWaitlistEntryLeftOrRemovedIsToldApartFromACancelledPlace() throws Exception {
    Slot slot = slotAt(inMinutes(24 * 60), 1);
    book(slot.getId(), ALICE);
    join(slot.getId(), BOB);
    join(slot.getId(), CAROL);
    // Bob leaves, the box removes Carol, Alice cancels her place
    mockMvc
        .perform(
            as(delete("/rigel/slots/{id}/waitlist/{userId}", slot.getId(), BOB),
                BOB, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            as(delete("/rigel/slots/{id}/waitlist/{userId}", slot.getId(), CAROL),
                OWNER, OWNER_RIGHTS))
        .andExpect(status().isOk());
    mockMvc
        .perform(as(get("/rigel/slots/{id}", slot.getId()), BOB, ATHLETE_RIGHTS))
        .andExpect(jsonPath("$.slot.myBooking.status").value("CANCELLED"))
        .andExpect(jsonPath("$.slot.myBooking.cancelReason").value("ATHLETE"))
        .andExpect(jsonPath("$.slot.myBooking.leftWaitlist").value(true));
    mockMvc
        .perform(as(get("/rigel/slots/{id}", slot.getId()), CAROL, ATHLETE_RIGHTS))
        .andExpect(jsonPath("$.slot.myBooking.cancelReason").value("STAFF"))
        .andExpect(jsonPath("$.slot.myBooking.leftWaitlist").value(true));
    mockMvc
        .perform(
            as(delete("/rigel/slots/{id}/bookings/{userId}", slot.getId(), ALICE),
                ALICE, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
    mockMvc
        .perform(as(get("/rigel/slots/{id}", slot.getId()), ALICE, ATHLETE_RIGHTS))
        .andExpect(jsonPath("$.slot.myBooking.leftWaitlist").value(false));

    // Bob books the free place directly, then cancels it: a booked place, not a waitlist entry
    book(slot.getId(), BOB);
    assertThat(row(slot.getId(), BOB).getWaitlistedAt()).isNull();
    mockMvc
        .perform(
            as(delete("/rigel/slots/{id}/bookings/{userId}", slot.getId(), BOB),
                BOB, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
    mockMvc
        .perform(as(get("/rigel/slots/{id}", slot.getId()), BOB, ATHLETE_RIGHTS))
        .andExpect(jsonPath("$.slot.myBooking.leftWaitlist").value(false));
  }

  @Test
  void cancellingAClassTellsTheMembersBookedAndWaiting() throws Exception {
    Slot slot = slotAt(inMinutes(2 * 24 * 60), 1);
    book(slot.getId(), ALICE);
    join(slot.getId(), BOB);
    mockMvc
        .perform(
            as(post("/rigel/slots/{id}/cancel", slot.getId()), OWNER, OWNER_RIGHTS)
                .content("{\"note\": \"Coach malade\"}"))
        .andExpect(status().isOk());
    List<JsonNode> cancelled = notices(EventTypes.SLOT_CANCELLED_FOR_MEMBER, slot.getId());
    assertThat(cancelled)
        .extracting(n -> n.get("userId").asLong(), n -> n.get("waitlisted").asBoolean())
        .containsExactlyInAnyOrder(
            org.assertj.core.groups.Tuple.tuple(ALICE, false),
            org.assertj.core.groups.Tuple.tuple(BOB, true));
    assertThat(cancelled.getFirst().get("note").asString()).isEqualTo("Coach malade");
  }

  @Test
  void aMemberNotEligibleKeepsTheirRank() throws Exception {
    Slot slot = slotAt(inMinutes(24 * 60), 1);
    Slot other = slotAt(inMinutes(24 * 60 + 30), 5);
    book(slot.getId(), ALICE);
    join(slot.getId(), BOB);
    join(slot.getId(), CAROL);
    // Bob books an overlapping class with a place: he cannot take Alice's
    book(other.getId(), BOB);

    mockMvc
        .perform(
            as(delete("/rigel/slots/{id}/bookings/{userId}", slot.getId(), ALICE),
                ALICE, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
    assertThat(row(slot.getId(), CAROL).getStatus()).isEqualTo(BookingStatus.BOOKED);
    assertThat(row(slot.getId(), BOB).getStatus()).isEqualTo(BookingStatus.WAITLISTED);

    // More places: Bob cancels the other class, then the catch-up gives him one
    mockMvc
        .perform(
            as(delete("/rigel/slots/{id}/bookings/{userId}", other.getId(), BOB),
                BOB, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            as(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(
                    "/rigel/slots/{id}", slot.getId()), OWNER, OWNER_RIGHTS)
                .content("{\"capacity\": 2, \"removeCoach\": false}"))
        .andExpect(status().isOk());
    assertThat(row(slot.getId(), BOB).getStatus()).isEqualTo(BookingStatus.BOOKED);
    assertThat(waitlistService.promoteAll()).isZero();
  }

  @Test
  void promotionStopsBeforeTheDeadlineAndTheWaitlistExpiresAtTheStart() throws Exception {
    settings("{\"bookingWindowDays\": 14, \"cancellationDeadlineMinutes\": 120}");
    // Starts in 2 h 20: the promotion ended at 2 h 30 before; cancelling now is late
    Slot slot = slotAt(inMinutes(140), 1);
    book(slot.getId(), ALICE);
    join(slot.getId(), BOB);
    mockMvc
        .perform(as(get("/rigel/slots/{id}", slot.getId()), ALICE, ATHLETE_RIGHTS))
        .andExpect(jsonPath("$.slot.cancellationDeadline").isNotEmpty())
        .andExpect(jsonPath("$.slot.capabilities.cancelIsLate").value(false));

    mockMvc
        .perform(
            as(delete("/rigel/slots/{id}/bookings/{userId}", slot.getId(), ALICE),
                ALICE, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
    assertThat(row(slot.getId(), BOB).getStatus()).isEqualTo(BookingStatus.WAITLISTED);
    assertThat(row(slot.getId(), ALICE).isLateCancel()).isFalse();
    // The place is open to anyone: Bob, still waiting, is told so
    assertThat(notices(EventTypes.PLACE_FREED, slot.getId()))
        .extracting(n -> n.get("userId").asLong())
        .containsExactly(BOB);
    mockMvc
        .perform(as(get("/rigel/slots/{id}", slot.getId()), CAROL, ATHLETE_RIGHTS))
        .andExpect(jsonPath("$.slot.capabilities.canBook").value(true));

    // A class that began: the members still waiting got no place
    Slot started = slotAt(inMinutes(-5), 1);
    bookingRepository.save(
        Booking.builder()
            .slot(started)
            .userId(CAROL)
            .status(BookingStatus.WAITLISTED)
            .source(BookingSource.ATHLETE)
            .waitlistedAt(Instant.now())
            .createdBy(CAROL)
            .createdAt(Instant.now())
            .updatedBy(CAROL)
            .updatedAt(Instant.now())
            .build());
    slotOpeningService.openStarted();
    assertThat(row(started.getId(), CAROL).getStatus()).isEqualTo(BookingStatus.EXPIRED);
  }

  @Test
  void lateCancellationsAndAbsencesBlockUntilExcused() throws Exception {
    settings(
        "{\"bookingWindowDays\": 14, \"cancellationDeadlineMinutes\": 180, \"noShowLimit\": 2,"
            + " \"noShowPeriodDays\": 30}");
    Slot soon = slotAt(inMinutes(60), 5);
    book(soon.getId(), ALICE);
    mockMvc
        .perform(as(get("/rigel/slots/{id}", soon.getId()), ALICE, ATHLETE_RIGHTS))
        .andExpect(jsonPath("$.slot.capabilities.cancelIsLate").value(true));
    mockMvc
        .perform(
            as(delete("/rigel/slots/{id}/bookings/{userId}", soon.getId(), ALICE),
                ALICE, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
    assertThat(row(soon.getId(), ALICE).isLateCancel()).isTrue();

    Slot past = slotAt(inMinutes(-120), 5);
    Instant now = Instant.now();
    bookingRepository.save(
        Booking.builder()
            .slot(past)
            .userId(ALICE)
            .status(BookingStatus.BOOKED)
            .source(BookingSource.ATHLETE)
            .attendance(Attendance.ABSENT)
            .createdBy(ALICE)
            .createdAt(now)
            .updatedBy(COACH)
            .updatedAt(now)
            .build());

    Slot later = slotAt(inMinutes(3 * 24 * 60), 5);
    mockMvc
        .perform(as(post("/rigel/slots/{id}/bookings", later.getId()), ALICE, ATHLETE_RIGHTS))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("BOOKING_BLOCKED"))
        .andExpect(jsonPath("$.blockedUntil").isNotEmpty());
    mockMvc
        .perform(as(get("/rigel/bookings/me/missed"), ALICE, ATHLETE_RIGHTS))
        .andExpect(jsonPath("$[0].counted").value(2))
        .andExpect(jsonPath("$[0].blockedUntil").isNotEmpty())
        .andExpect(jsonPath("$[0].missed.length()").value(2));

    // Staff excuse the absence: Alice books again
    mockMvc
        .perform(
            as(put("/rigel/slots/{id}/bookings/{userId}/excuse", past.getId(), ALICE),
                    COACH, COACH_RIGHTS)
                .content("{\"excused\": true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.bookings[0].excused").value(true));
    mockMvc
        .perform(
            as(put("/rigel/slots/{id}/bookings/{userId}/excuse", past.getId(), ALICE),
                    ALICE, ATHLETE_RIGHTS)
                .content("{\"excused\": true}"))
        .andExpect(status().isForbidden());
    book(later.getId(), ALICE);
  }

  @Test
  void waitingAfterALateCancellationKeepsTheMissedClass() throws Exception {
    settings("{\"bookingWindowDays\": 14, \"cancellationDeadlineMinutes\": 180}");
    Slot soon = slotAt(inMinutes(60), 1);
    book(soon.getId(), ALICE);
    mockMvc
        .perform(
            as(delete("/rigel/slots/{id}/bookings/{userId}", soon.getId(), ALICE),
                ALICE, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
    book(soon.getId(), BOB);
    join(soon.getId(), ALICE);
    mockMvc
        .perform(
            as(delete("/rigel/slots/{id}/waitlist/{userId}", soon.getId(), ALICE),
                ALICE, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
    Booking row = row(soon.getId(), ALICE);
    assertThat(row.getStatus()).isEqualTo(BookingStatus.CANCELLED);
    assertThat(row.isStrike()).isTrue();
  }

  @Test
  void aOneOffClassWithALateCancellationIsCancelledNotDeleted() throws Exception {
    settings("{\"bookingWindowDays\": 14, \"cancellationDeadlineMinutes\": 180}");
    Slot soon = slotAt(inMinutes(90), 5);
    book(soon.getId(), CAROL);
    mockMvc
        .perform(
            as(delete("/rigel/slots/{id}/bookings/{userId}", soon.getId(), CAROL),
                CAROL, ATHLETE_RIGHTS))
        .andExpect(status().isOk());

    // Nobody booked any more, but deleting it would erase Carol's missed class
    mockMvc
        .perform(as(delete("/rigel/slots/{id}", soon.getId()), OWNER, OWNER_RIGHTS))
        .andExpect(status().isConflict());
    assertThat(row(soon.getId(), CAROL).isStrike()).isTrue();
  }

  @Test
  void nextClassIsTheFirstBookedThenTheFirstWaited() throws Exception {
    mockMvc
        .perform(as(get("/rigel/bookings/me/next"), BOB, ATHLETE_RIGHTS))
        .andExpect(status().isNoContent());
    Slot full = slotAt(inMinutes(24 * 60), 1);
    Slot later = slotAt(inMinutes(48 * 60), 5);
    book(full.getId(), ALICE);
    join(full.getId(), BOB);
    mockMvc
        .perform(as(get("/rigel/bookings/me/next"), BOB, ATHLETE_RIGHTS))
        .andExpect(jsonPath("$.id").value(full.getId()))
        .andExpect(jsonPath("$.myBooking.status").value("WAITLISTED"));
    book(later.getId(), BOB);
    mockMvc
        .perform(as(get("/rigel/bookings/me/next"), BOB, ATHLETE_RIGHTS))
        .andExpect(jsonPath("$.id").value(later.getId()))
        .andExpect(jsonPath("$.bookingOpensAt").isNotEmpty());
  }

  @Test
  void aDeletedBoxFreesNoPlace() throws Exception {
    Slot slot = slotAt(inMinutes(24 * 60), 1);
    book(slot.getId(), ALICE);
    join(slot.getId(), BOB);

    // The box is deleted: its members' places go without promoting anyone (D315)
    transactionTemplate.executeWithoutResult(
        tx -> planningEventService.membershipEnded(new MembershipEnded(GYM, ALICE, "DELETED")));

    assertThat(row(slot.getId(), ALICE).getStatus()).isEqualTo(BookingStatus.CANCELLED);
    assertThat(row(slot.getId(), BOB).getStatus()).isEqualTo(BookingStatus.WAITLISTED);
    assertThat(slotRepository.findById(slot.getId()).orElseThrow().getPromotionDueAt()).isNull();
    assertThat(notices(EventTypes.BOOKING_PROMOTED, slot.getId())).isEmpty();
  }
}
