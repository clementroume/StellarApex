package apex.stellar.rigel.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import apex.stellar.rigel.config.BaseIntegrationTest;
import apex.stellar.rigel.model.entities.MemberPlan;
import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.rigel.model.entities.Track;
import apex.stellar.rigel.model.enums.BookingSource;
import apex.stellar.rigel.model.enums.BookingStatus;
import apex.stellar.rigel.model.enums.Discipline;
import apex.stellar.rigel.model.enums.SessionType;
import apex.stellar.rigel.model.enums.TrackColor;
import apex.stellar.rigel.repository.BookingRepository;
import apex.stellar.rigel.repository.MemberPlanRepository;
import apex.stellar.rigel.repository.SlotRepository;
import apex.stellar.rigel.repository.TrackRepository;
import apex.stellar.rigel.service.PlanningEventService;
import apex.stellar.sol.events.contract.GymDeleted;
import apex.stellar.sol.events.contract.MembershipEnded;
import apex.stellar.sol.identity.GymRole;
import com.jayway.jsonpath.JsonPath;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/** Lot G, PR 2: plans, plans given to the members, quotas and track access (D294, D295). */
class PlanIT extends BaseIntegrationTest {

  private static final long GYM = 10L;
  private static final long OWNER = 1L;
  private static final long COACH = 2L;
  private static final long ALICE = 3L;
  private static final long BOB = 4L;
  private static final String OWNER_RIGHTS =
      "10:OWNER:WOD_WRITE+MANAGE_SCHEDULE+MANAGE_SETTINGS+MANAGE_MEMBERSHIPS";
  private static final String COACH_RIGHTS = "10:COACH:MANAGE_SCHEDULE";
  private static final String ATHLETE_RIGHTS = "10:ATHLETE:";
  private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

  @Autowired private TrackRepository trackRepository;
  @Autowired private SlotRepository slotRepository;
  @Autowired private BookingRepository bookingRepository;
  @Autowired private MemberPlanRepository memberPlanRepository;
  @Autowired private PlanningEventService planningEventService;
  @Autowired private TransactionTemplate transactionTemplate;

  private Track wod;
  private Track haltero;
  /** Monday of next week: its classes are open (14-day window) and share a week. */
  private LocalDate monday;

  @BeforeEach
  void setUp() {
    wod = track("WOD");
    haltero = track("Haltéro");
    monday = LocalDate.now(PARIS).with(TemporalAdjusters.next(DayOfWeek.MONDAY));
    when(antaresClient.memberRole(GYM, ALICE)).thenReturn(GymRole.ATHLETE);
    when(antaresClient.memberRole(GYM, BOB)).thenReturn(GymRole.ATHLETE);
    when(antaresClient.memberRole(GYM, COACH)).thenReturn(GymRole.COACH);
  }

  private Track track(String name) {
    return trackRepository.save(
        Track.builder()
            .gymId(GYM)
            .name(name)
            .sessionType(SessionType.WOD)
            .discipline(Discipline.CROSSFIT)
            .color(TrackColor.BLUE)
            .build());
  }

  private Slot slotOn(Track track, LocalDate day, int hour, int capacity) {
    Instant start = ZonedDateTime.of(day, LocalTime.of(hour, 0), PARIS).toInstant();
    return slotRepository.save(
        Slot.builder()
            .gymId(GYM)
            .track(track)
            .localDate(day)
            .startTime(LocalTime.of(hour, 0))
            .startsAt(start)
            .endsAt(start.plus(Duration.ofHours(1)))
            .capacity(capacity)
            .build());
  }

  private long createPlan(String json) throws Exception {
    String body =
        mockMvc
            .perform(as(post("/rigel/gyms/{gymId}/plans", GYM), OWNER, OWNER_RIGHTS).content(json))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return ((Number) JsonPath.read(body, "$.id")).longValue();
  }

  private void give(long userId, long planId, LocalDate from, LocalDate until) throws Exception {
    mockMvc
        .perform(
            as(post("/rigel/gyms/{gymId}/members/{userId}/plans", GYM, userId), OWNER, OWNER_RIGHTS)
                .content(
                    "{\"planId\": %d, \"validFrom\": \"%s\"%s}"
                        .formatted(
                            planId,
                            from,
                            until == null ? "" : ", \"validUntil\": \"%s\"".formatted(until))))
        .andExpect(status().isCreated());
  }

  private void book(long slotId, long userId) throws Exception {
    mockMvc
        .perform(as(post("/rigel/slots/{id}/bookings", slotId), userId, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
  }

  private void refused(long slotId, long userId, String code) throws Exception {
    mockMvc
        .perform(as(post("/rigel/slots/{id}/bookings", slotId), userId, ATHLETE_RIGHTS))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value(code));
  }

  @Test
  void theOfferIsManagedWithTheSettingsAndGivenWithTheMemberships() throws Exception {
    // Only MANAGE_SETTINGS writes the offer; every member reads it
    mockMvc
        .perform(
            as(post("/rigel/gyms/{gymId}/plans", GYM), COACH, COACH_RIGHTS)
                .content("{\"name\": \"Illimité\", \"kind\": \"UNLIMITED\"}"))
        .andExpect(status().isForbidden());
    long unlimited = createPlan("{\"name\": \"Illimité\", \"kind\": \"UNLIMITED\"}");
    mockMvc
        .perform(
            as(post("/rigel/gyms/{gymId}/plans", GYM), OWNER, OWNER_RIGHTS)
                .content("{\"name\": \"3 / semaine\", \"kind\": \"WEEKLY\"}"))
        .andExpect(status().isBadRequest());
    long pack =
        createPlan(
            "{\"name\": \"Carte 10\", \"kind\": \"PACK\", \"maxBookings\": 10, \"sortOrder\": 2}");
    mockMvc
        .perform(as(get("/rigel/gyms/{gymId}/plans", GYM), ALICE, ATHLETE_RIGHTS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].capabilities.canModify").value(false));

    // Giving one: MANAGE_MEMBERSHIPS, one plan at a time, a pack has a last day
    mockMvc
        .perform(
            as(post("/rigel/gyms/{gymId}/members/{userId}/plans", GYM, ALICE), COACH, COACH_RIGHTS)
                .content("{\"planId\": %d, \"validFrom\": \"%s\"}".formatted(unlimited, monday)))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            as(post("/rigel/gyms/{gymId}/members/{userId}/plans", GYM, ALICE), OWNER, OWNER_RIGHTS)
                .content("{\"planId\": %d, \"validFrom\": \"%s\"}".formatted(pack, monday)))
        .andExpect(status().isBadRequest());
    give(ALICE, unlimited, monday.minusDays(30), monday.minusDays(1));
    mockMvc
        .perform(
            as(post("/rigel/gyms/{gymId}/members/{userId}/plans", GYM, ALICE), OWNER, OWNER_RIGHTS)
                .content(
                    "{\"planId\": %d, \"validFrom\": \"%s\"}"
                        .formatted(unlimited, monday.minusDays(3))))
        .andExpect(status().isBadRequest());
    give(ALICE, pack, monday, monday.plusMonths(3));

    // The member and staff read their plans; another athlete does not
    mockMvc
        .perform(
            as(get("/rigel/gyms/{gymId}/members/{userId}/plans", GYM, ALICE), ALICE, ATHLETE_RIGHTS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].plan.name").value("Carte 10"));
    mockMvc
        .perform(
            as(get("/rigel/gyms/{gymId}/members/{userId}/plans", GYM, ALICE), BOB, ATHLETE_RIGHTS))
        .andExpect(status().isForbidden());

    // A plan given is archived, not deleted; its kind no longer changes
    mockMvc
        .perform(
            as(put("/rigel/plans/{id}", pack), OWNER, OWNER_RIGHTS)
                .content("{\"name\": \"Carte 10\", \"kind\": \"MONTHLY\", \"maxBookings\": 10}"))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(as(delete("/rigel/plans/{id}", pack), OWNER, OWNER_RIGHTS))
        .andExpect(status().isNoContent());
    mockMvc
        .perform(as(get("/rigel/gyms/{gymId}/plans", GYM), OWNER, OWNER_RIGHTS))
        .andExpect(jsonPath("$.length()").value(1));
    assertThat(memberPlanRepository.findOfMember(GYM, ALICE)).hasSize(2);
  }

  @Test
  void aWeeklyPlanCountsTheClassesOfTheWeekOnItsTracks() throws Exception {
    long weekly =
        createPlan(
            "{\"name\": \"1 / semaine\", \"kind\": \"WEEKLY\", \"maxBookings\": 1, \"trackIds\": [%d]}"
                .formatted(wod.getId()));
    give(ALICE, weekly, monday.minusDays(7), null);
    Slot first = slotOn(wod, monday, 10, 5);
    Slot second = slotOn(wod, monday.plusDays(1), 10, 5);
    Slot olympic = slotOn(haltero, monday.plusDays(2), 10, 5);
    Slot nextWeek = slotOn(wod, monday.plusDays(7), 10, 5);

    refused(olympic.getId(), ALICE, "TRACK_NOT_IN_PLAN");
    book(first.getId(), ALICE);
    refused(second.getId(), ALICE, "QUOTA_REACHED");
    mockMvc
        .perform(as(get("/rigel/slots/{id}", second.getId()), ALICE, ATHLETE_RIGHTS))
        .andExpect(jsonPath("$.slot.bookingRefusal").value("QUOTA_REACHED"))
        .andExpect(jsonPath("$.slot.capabilities.canBook").value(false));
    book(nextWeek.getId(), ALICE);

    // Staff still add the member beyond the quota; it counts
    mockMvc
        .perform(
            as(post("/rigel/slots/{id}/bookings", second.getId()), COACH, COACH_RIGHTS)
                .content("{\"userId\": %d}".formatted(ALICE)))
        .andExpect(status().isOk());

    // What the member used of today's period: nothing this week yet
    mockMvc
        .perform(as(get("/rigel/me/plans"), ALICE, ATHLETE_RIGHTS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].current.plan.name").value("1 / semaine"))
        .andExpect(jsonPath("$[0].used").value(0))
        .andExpect(jsonPath("$[0].plansRequired").value(false));
  }

  @Test
  void aPlanOnSomeTracksCountsOnlyTheirClasses() throws Exception {
    long olympic =
        createPlan(
            "{\"name\": \"Haltéro\", \"kind\": \"WEEKLY\", \"maxBookings\": 1, \"trackIds\": [%d]}"
                .formatted(haltero.getId()));
    give(ALICE, olympic, monday.minusDays(7), null);
    Slot wodClass = slotOn(wod, monday, 10, 5);
    Slot halteroClass = slotOn(haltero, monday.plusDays(1), 19, 5);
    // Staff add her to a WOD class (outside her plan): it does not use her Haltéro class of the week
    mockMvc
        .perform(
            as(post("/rigel/slots/{id}/bookings", wodClass.getId()), COACH, COACH_RIGHTS)
                .content("{\"userId\": %d}".formatted(ALICE)))
        .andExpect(status().isOk());
    book(halteroClass.getId(), ALICE);
  }

  @Test
  void aBoxRequiringAPlanRefusesMembersWithoutOneButNotItsStaff() throws Exception {
    Slot slot = slotOn(wod, monday, 10, 5);
    // Without the setting, no plan = free booking (lot F)
    book(slot.getId(), BOB);
    mockMvc
        .perform(as(delete("/rigel/slots/{id}/bookings/{userId}", slot.getId(), BOB), BOB, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            as(put("/rigel/gyms/{gymId}/settings", GYM), OWNER, OWNER_RIGHTS)
                .content("{\"bookingWindowDays\": 14, \"plansRequired\": true}"))
        .andExpect(status().isOk());
    refused(slot.getId(), BOB, "NO_PLAN");
    mockMvc
        .perform(as(post("/rigel/slots/{id}/bookings", slot.getId()), COACH, COACH_RIGHTS))
        .andExpect(status().isOk());
  }

  @Test
  void aFreedPlaceSkipsAMemberWhoseQuotaIsReached() throws Exception {
    long weekly = createPlan("{\"name\": \"1 / semaine\", \"kind\": \"WEEKLY\", \"maxBookings\": 1}");
    give(ALICE, weekly, monday.minusDays(7), null);
    Slot full = slotOn(wod, monday, 10, 1);
    Slot other = slotOn(wod, monday.plusDays(1), 10, 5);
    book(full.getId(), COACH);
    mockMvc
        .perform(as(post("/rigel/slots/{id}/waitlist", full.getId()), ALICE, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
    mockMvc
        .perform(as(post("/rigel/slots/{id}/waitlist", full.getId()), BOB, ATHLETE_RIGHTS))
        .andExpect(status().isOk());
    // Alice uses her week elsewhere: the place goes to Bob, Alice keeps her rank
    book(other.getId(), ALICE);
    mockMvc
        .perform(
            as(delete("/rigel/slots/{id}/bookings/{userId}", full.getId(), COACH), COACH, COACH_RIGHTS))
        .andExpect(status().isOk());
    assertThat(bookingRepository.findBySlotIdAndUserId(full.getId(), BOB).orElseThrow())
        .satisfies(
            b -> {
              assertThat(b.getStatus()).isEqualTo(BookingStatus.BOOKED);
              assertThat(b.getSource()).isEqualTo(BookingSource.WAITLIST);
            });
    assertThat(bookingRepository.findBySlotIdAndUserId(full.getId(), ALICE).orElseThrow().getStatus())
        .isEqualTo(BookingStatus.WAITLISTED);
  }

  @Test
  void anEndedMembershipEndsTheMembersPlans() throws Exception {
    long unlimited = createPlan("{\"name\": \"Illimité\", \"kind\": \"UNLIMITED\"}");
    LocalDate today = LocalDate.now(PARIS);
    give(ALICE, unlimited, today.minusDays(10), today.plusDays(5));
    give(ALICE, unlimited, today.plusDays(6), null);
    transactionTemplate.executeWithoutResult(
        tx -> planningEventService.membershipEnded(new MembershipEnded(GYM, ALICE, "INACTIVE")));
    assertThat(memberPlanRepository.findOfMember(GYM, ALICE))
        .singleElement()
        .extracting(MemberPlan::getValidUntil)
        .satisfies(until -> assertThat(until).isBeforeOrEqualTo(today.plusDays(1)));
  }

  @Test
  void aDeletedBoxTakesItsPlanningAlongAndOnlyItsOwn() throws Exception {
    long unlimited = createPlan("{\"name\": \"Illimité\", \"kind\": \"UNLIMITED\"}");
    give(ALICE, unlimited, LocalDate.now(PARIS), null);
    Slot slot = slotOn(wod, monday, 7, 10);
    book(slot.getId(), ALICE);
    mockMvc
        .perform(
            as(put("/rigel/gyms/{gymId}/settings", GYM), OWNER, OWNER_RIGHTS)
                .content("{\"bookingWindowDays\": 14}"))
        .andExpect(status().isOk());
    // Another box keeps its own planning
    Track other =
        trackRepository.save(
            Track.builder()
                .gymId(99L)
                .name("WOD")
                .sessionType(SessionType.WOD)
                .discipline(Discipline.CROSSFIT)
                .color(TrackColor.GREEN)
                .build());

    transactionTemplate.executeWithoutResult(
        tx -> planningEventService.gymDeleted(new GymDeleted(GYM)));

    assertThat(trackRepository.findAll()).extracting(Track::getId).containsExactly(other.getId());
    assertThat(slotRepository.findAll()).isEmpty();
    assertThat(bookingRepository.findAll()).isEmpty();
    assertThat(memberPlanRepository.findAll()).isEmpty();
    assertThat(
            jdbcTemplate.queryForObject(
                "select count(*) from rigel.plans where gym_id = ?", Long.class, GYM))
        .isZero();
    assertThat(
            jdbcTemplate.queryForObject(
                "select count(*) from rigel.gym_planning_settings where gym_id = ?",
                Long.class,
                GYM))
        .isZero();
  }
}
