package apex.stellar.aldebaran.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import apex.stellar.aldebaran.config.BaseIntegrationTest;
import apex.stellar.aldebaran.dto.GymSessionSettingsDto;
import apex.stellar.aldebaran.dto.ScoreRequest;
import apex.stellar.aldebaran.dto.ScoreSetRequest;
import apex.stellar.aldebaran.dto.SessionBlockRequest;
import apex.stellar.aldebaran.dto.SessionRequest;
import apex.stellar.aldebaran.dto.SessionVisibilityRequest;
import apex.stellar.aldebaran.dto.WodMovementRequest;
import apex.stellar.aldebaran.dto.WodRequest;
import apex.stellar.aldebaran.model.entities.Movement;
import apex.stellar.aldebaran.model.entities.Score.ScalingLevel;
import apex.stellar.aldebaran.model.entities.Session.Discipline;
import apex.stellar.aldebaran.model.entities.Session.SessionType;
import apex.stellar.aldebaran.model.entities.Session.VisibilityPolicy;
import apex.stellar.aldebaran.model.entities.SessionBlock.Kind;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import apex.stellar.aldebaran.model.enums.Category;
import apex.stellar.aldebaran.model.enums.Unit;
import apex.stellar.aldebaran.repository.GymSessionSettingsRepository;
import apex.stellar.aldebaran.repository.MovementRepository;
import apex.stellar.aldebaran.repository.ScoreRepository;
import apex.stellar.aldebaran.repository.SessionLogRepository;
import apex.stellar.aldebaran.repository.SessionRepository;
import apex.stellar.aldebaran.repository.WodRepository;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;

/**
 * Integration tests of daily sessions (lot B): composition, visibility per role and policy,
 * journal ("Séance faite"), scores with sets, lock, competition blocks and gym settings.
 */
class SessionControllerIT extends BaseIntegrationTest {

  private static final long BOX = 101L;
  private static final long PROG = 102L;
  private static final long OWNER = 1L;
  private static final long COACH = 2L;
  private static final long ATHLETE = 3L;
  private static final long OUTSIDER = 4L;
  private static final long OTHER_ATHLETE = 5L;
  private static final String OWNER_MEMBERSHIPS =
      BOX + ":OWNER:WOD_WRITE+SCORE_VERIFY+MANAGE_MEMBERSHIPS+MANAGE_SETTINGS,"
          + PROG + ":PROGRAMMER:WOD_WRITE+SCORE_VERIFY+MANAGE_MEMBERSHIPS+MANAGE_SETTINGS";
  private static final String COACH_MEMBERSHIPS = BOX + ":COACH:SCORE_VERIFY";
  private static final String ATHLETE_MEMBERSHIPS = BOX + ":ATHLETE:";
  private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

  @Autowired private WodRepository wodRepository;
  @Autowired private MovementRepository movementRepository;
  @Autowired private ScoreRepository scoreRepository;
  @Autowired private SessionRepository sessionRepository;
  @Autowired private SessionLogRepository sessionLogRepository;
  @Autowired private GymSessionSettingsRepository settingsRepository;
  @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;

  private Movement backSquat;
  private Wod fran;
  private Wod open;
  private LocalDate today;

  @BeforeEach
  void setUp() {
    cleanUp();
    today = LocalDate.now(PARIS);
    when(antaresClient.isProgrammingGym(anyLong())).thenReturn(false);
    when(antaresClient.isProgrammingGym(PROG)).thenReturn(true);
    when(antaresClient.isGymMember(anyLong(), anyLong())).thenReturn(true);
    backSquat =
        movementRepository.save(
            Movement.builder().name("Back Squat").category(Category.SQUAT).build());
    fran =
        wodRepository.save(
            Wod.builder()
                .title("Fran")
                .wodType(WodType.FOR_TIME)
                .scoreType(ScoreType.TIME)
                .isPublic(true)
                .build());
    open =
        wodRepository.save(
            Wod.builder()
                .title("26.1")
                .wodType(WodType.AMRAP)
                .scoreType(ScoreType.REPS)
                .isPublic(true)
                .build());
  }

  @AfterEach
  void cleanUp() {
    scoreRepository.deleteAll();
    sessionLogRepository.deleteAll();
    sessionRepository.deleteAll();
    settingsRepository.deleteAll();
    wodRepository.deleteAll();
    movementRepository.deleteAll();
  }

  // -------------------------------------------------------------------------
  // HELPERS
  // -------------------------------------------------------------------------

  private static MockHttpServletRequestBuilder as(
      MockHttpServletRequestBuilder request, long userId, String memberships) {
    return request
        .header("X-Auth-User-Id", String.valueOf(userId))
        .header("X-Auth-User-Role", "USER")
        .header("X-Auth-Memberships", memberships)
        .header("X-Internal-Secret", "test-internal-secret")
        .contentType(MediaType.APPLICATION_JSON);
  }

  private WodRequest squatWod() {
    return new WodRequest(
        "Back Squat 5x5", WodType.FOR_LOAD, null, ScoreType.WEIGHT, null, null, false, false,
        null, null, null, null, null, null, null, null, null, null, "5x5",
        List.of(
            new WodMovementRequest(
                backSquat.getId(), 1, "5", null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, 5)));
  }

  private static SessionBlockRequest warmUp() {
    return new SessionBlockRequest(
        null, Kind.WARM_UP, null, null, "Mobilité hanches", false, null, 10,
        "Hip mobility", "Mobilité hanches", false, null, null);
  }

  private SessionBlockRequest skill() {
    return new SessionBlockRequest(
        null, Kind.SKILL, "A", "Heavy squat", "Squat lourd", false, null, 20, null, null, false,
        null, squatWod());
  }

  private SessionBlockRequest borrowed(Long wodId, boolean competition) {
    return new SessionBlockRequest(
        null, Kind.WOD, "B", "Benchmark", "Benchmark", false, null, 15, null, null, competition,
        wodId, null);
  }

  private SessionRequest wodSession(
      Long gymId, VisibilityPolicy policy, LocalDateTime at, List<SessionBlockRequest> blocks) {
    return new SessionRequest(
        SessionType.WOD, Discipline.CROSSFIT, today, "Tuesday", "Coach notes", "Notes du coach",
        gymId, policy, at, blocks);
  }

  private JsonNode create(SessionRequest request, long userId, String memberships)
      throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                as(post("/aldebaran/sessions"), userId, memberships)
                    .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();
    return objectMapper.readTree(result.getResponse().getContentAsString());
  }

  private JsonNode createBoxSession(VisibilityPolicy policy) throws Exception {
    return create(
        wodSession(BOX, policy, null, List.of(warmUp(), skill(), borrowed(fran.getId(), false))),
        OWNER,
        OWNER_MEMBERSHIPS);
  }

  private String json(Object value) throws Exception {
    return objectMapper.writeValueAsString(value);
  }

  // -------------------------------------------------------------------------
  // TESTS
  // -------------------------------------------------------------------------

  @Test
  @DisplayName("Publication: a public WOD borrowed by a box session cannot be made private (409)")
  void unpublishBorrowedWod_Refused() throws Exception {
    mockMvc
        .perform(
            as(post("/aldebaran/sessions"), OWNER, OWNER_MEMBERSHIPS)
                .content(json(wodSession(BOX, null, null, List.of(skill(), borrowed(fran.getId(), false))))))
        .andExpect(status().isCreated());
    String unpublished =
        """
        {"title": "Fran", "wodType": "FOR_TIME", "scoreType": "TIME", "isPublic": false, "competition": false,
         "movements": [{"movementId": %d, "orderIndex": 1, "repsScheme": "5"}]}
        """
            .formatted(backSquat.getId());

    mockMvc
        .perform(
            put("/aldebaran/wods/" + fran.getId())
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                .header("X-Auth-User-Id", "99")
                .header("X-Auth-User-Role", "ADMIN")
                .header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(unpublished))
        .andExpect(status().isConflict());
  }

  @Test
  @DisplayName("Events: a box session is announced to the planning on create and delete (D270)")
  void boxSessionEvents() throws Exception {
    JsonNode session = createBoxSession(null);
    long id = session.get("id").asLong();
    assertThat(
            jdbc.queryForList(
                "select payload::text from aldebaran.outbox_events where type = ?",
                String.class,
                "aldebaran.session.upserted"))
        .singleElement()
        .satisfies(p -> assertThat(p).contains("\"sessionId\": " + id));

    mockMvc
        .perform(as(delete("/aldebaran/sessions/" + id), OWNER, OWNER_MEMBERSHIPS))
        .andExpect(status().isNoContent());
    assertThat(
            jdbc.queryForObject(
                "select count(*) from aldebaran.outbox_events where type = ?",
                Integer.class,
                "aldebaran.session.deleted"))
        .isEqualTo(1);
  }

  @Test
  @DisplayName("Events: a program session stays unknown to the planning (no planning, D261)")
  void programSessionNotAnnounced() throws Exception {
    when(antaresClient.getGymFacts(BOX)).thenReturn(new apex.stellar.aldebaran.client.AntaresClient.GymFacts(true, "Europe/Paris"));
    createBoxSession(null);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from aldebaran.outbox_events where type = ?",
                Integer.class,
                "aldebaran.session.upserted"))
        .isZero();
  }

  @Test
  @DisplayName("Create: blocks in order, inline WOD hidden from lists, borrowed WOD, stimulus")
  void createAndRead() throws Exception {
    JsonNode session = createBoxSession(VisibilityPolicy.AFTER_PARTICIPANTS);
    long id = session.get("id").asLong();
    long squatId = session.at("/blocks/1/wod/id").asLong();

    assertEquals(3, session.get("blocks").size());
    assertEquals("WARM_UP", session.at("/blocks/0/kind").asString());
    assertTrue(session.at("/blocks/0/wod").isNull());
    assertEquals("STRENGTH", session.at("/blocks/1/stimulus").asString());
    assertFalse(session.at("/blocks/1/borrowed").asBoolean());
    assertFalse(session.at("/blocks/1/wod/standalone").asBoolean());
    assertEquals(5, session.at("/blocks/1/wod/movements/0/sets").asInt());
    assertTrue(session.at("/blocks/2/borrowed").asBoolean());
    assertEquals("MIXED", session.at("/blocks/2/stimulus").asString());
    assertEquals(
        today.plusDays(1).atStartOfDay(PARIS).toInstant().toString(),
        session.get("contentVisibleFrom").asString());
    assertTrue(session.at("/capabilities/canModify").asBoolean());

    // The session WOD never shows in the WOD list
    mockMvc
        .perform(as(get("/aldebaran/wods"), OWNER, OWNER_MEMBERSHIPS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(2)));

    // Athlete: frame (themes) in the list, content hidden until participation or the next day
    mockMvc
        .perform(
            as(get("/aldebaran/sessions"), ATHLETE, ATHLETE_MEMBERSHIPS)
                .param("from", today.toString())
                .param("to", today.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(1)))
        .andExpect(jsonPath("$.content[0].contentVisible").value(false))
        .andExpect(jsonPath("$.content[0].blocks[1].themeFr").value("Squat lourd"));
    mockMvc
        .perform(as(get("/aldebaran/sessions/" + id), ATHLETE, ATHLETE_MEMBERSHIPS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.blocks[1].wod").value(nullValue()))
        .andExpect(jsonPath("$.blocks[1].label").value(nullValue()))
        .andExpect(jsonPath("$.descriptionFr").value(nullValue()))
        .andExpect(jsonPath("$.capabilities.contentVisible").value(false))
        .andExpect(jsonPath("$.capabilities.canLog").value(true))
        .andExpect(jsonPath("$.capabilities.canModify").value(false));
    mockMvc
        .perform(as(get("/aldebaran/wods/" + squatId), ATHLETE, ATHLETE_MEMBERSHIPS))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(as(get("/aldebaran/scores/leaderboard/" + squatId), ATHLETE, ATHLETE_MEMBERSHIPS))
        .andExpect(status().isForbidden());

    // A coach without WOD_WRITE reads everything but cannot edit
    mockMvc
        .perform(as(get("/aldebaran/sessions/" + id), COACH, COACH_MEMBERSHIPS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.blocks[1].wod.title").value("Back Squat 5x5"))
        .andExpect(jsonPath("$.capabilities.contentVisible").value(true))
        .andExpect(jsonPath("$.capabilities.canModify").value(false));
    mockMvc
        .perform(
            as(put("/aldebaran/sessions/" + id), COACH, COACH_MEMBERSHIPS)
                .content(json(wodSession(BOX, null, null, List.of(skill(), borrowed(fran.getId(), false))))))
        .andExpect(status().isForbidden());

    // Outsiders see nothing; a session WOD cannot be edited through /wods
    mockMvc
        .perform(as(get("/aldebaran/sessions/" + id), OUTSIDER, ""))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            as(put("/aldebaran/wods/" + squatId), OWNER, OWNER_MEMBERSHIPS)
                .content(json(squatWod())))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("Composition: a WOD session needs Skill + WOD; text blocks carry no WOD")
  void composition() throws Exception {
    mockMvc
        .perform(
            as(post("/aldebaran/sessions"), OWNER, OWNER_MEMBERSHIPS)
                .content(json(wodSession(BOX, null, null, List.of(warmUp(), borrowed(fran.getId(), false))))))
        .andExpect(status().isBadRequest());
    SessionBlockRequest textWithWod =
        new SessionBlockRequest(
            null, Kind.COOL_DOWN, null, null, null, false, null, null, "Stretch", null, false,
            fran.getId(), null);
    mockMvc
        .perform(
            as(post("/aldebaran/sessions"), OWNER, OWNER_MEMBERSHIPS)
                .content(
                    json(
                        wodSession(
                            BOX, null, null,
                            List.of(skill(), borrowed(fran.getId(), false), textWithWod)))))
        .andExpect(status().isBadRequest());
    // An athlete cannot create a box session
    mockMvc
        .perform(
            as(post("/aldebaran/sessions"), ATHLETE, ATHLETE_MEMBERSHIPS)
                .content(json(wodSession(BOX, null, null, List.of(skill(), borrowed(fran.getId(), false))))))
        .andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("Journal: Séance faite reveals the content, scores with sets join it, lock")
  void journalScoresAndLock() throws Exception {
    JsonNode session = createBoxSession(VisibilityPolicy.AFTER_PARTICIPANTS);
    long id = session.get("id").asLong();
    long squatId = session.at("/blocks/1/wod/id").asLong();
    long warmUpId = session.at("/blocks/0/id").asLong();

    MvcResult logged =
        mockMvc
            .perform(as(post("/aldebaran/sessions/" + id + "/logs"), ATHLETE, ATHLETE_MEMBERSHIPS))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.blocks", hasSize(3)))
            .andExpect(jsonPath("$.blocks[0].done").value(true))
            .andExpect(jsonPath("$.gymId").value(BOX))
            .andReturn();
    long logId = objectMapper.readTree(logged.getResponse().getContentAsString()).get("id").asLong();

    mockMvc
        .perform(as(get("/aldebaran/sessions/" + id), ATHLETE, ATHLETE_MEMBERSHIPS))
        .andExpect(jsonPath("$.capabilities.contentVisible").value(true))
        .andExpect(jsonPath("$.capabilities.canLog").value(false))
        .andExpect(jsonPath("$.blocks[1].wod.title").value("Back Squat 5x5"))
        .andExpect(jsonPath("$.myLog.id").value(logId));

    // Strength score set by set: the best complete set is the performance
    ScoreRequest squatScore =
        new ScoreRequest(
            null, today, squatId, null, null, null, null, null, null, Unit.KG, null, null, null,
            ScalingLevel.RX, false, null, null, null, null,
            List.of(
                new ScoreSetRequest(5, 100.0, null),
                new ScoreSetRequest(5, 110.0, true),
                new ScoreSetRequest(3, 120.0, false)),
            false);
    mockMvc
        .perform(as(post("/aldebaran/scores"), ATHLETE, ATHLETE_MEMBERSHIPS).content(json(squatScore)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.maxWeight").value(110.0))
        .andExpect(jsonPath("$.sets", hasSize(3)))
        .andExpect(jsonPath("$.sets[2].completed").value(false))
        .andExpect(jsonPath("$.sessionLogId").value(logId))
        .andExpect(jsonPath("$.personalRecord").value(true));

    // Borrowed Fran: linked to the journal, performed in the box
    ScoreRequest franScore =
        new ScoreRequest(
            null, today, fran.getId(), 4, 30, null, null, null, null, null, null, null, null,
            ScalingLevel.RX, false, null, null, null, logId, null, false);
    mockMvc
        .perform(as(post("/aldebaran/scores"), ATHLETE, ATHLETE_MEMBERSHIPS).content(json(franScore)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.gymId").value(BOX))
        .andExpect(jsonPath("$.sessionLogId").value(logId));

    // A Fran done outside the session stays out of the session history and leaderboard
    ScoreRequest franElsewhere =
        new ScoreRequest(
            null, today.minusDays(3), fran.getId(), 4, 0, null, null, null, null, null, null, null,
            null, ScalingLevel.RX, false, null, null, null, null, null, false);
    mockMvc
        .perform(as(post("/aldebaran/scores"), ATHLETE, ATHLETE_MEMBERSHIPS).content(json(franElsewhere)))
        .andExpect(status().isCreated());
    mockMvc
        .perform(
            as(get("/aldebaran/scores/me"), ATHLETE, ATHLETE_MEMBERSHIPS)
                .param("wodId", fran.getId().toString())
                .param("sessionId", String.valueOf(id)))
        .andExpect(jsonPath("$.content", hasSize(1)))
        .andExpect(jsonPath("$.content[0].sessionLogId").value(logId));
    mockMvc
        .perform(
            as(get("/aldebaran/scores/leaderboard/" + fran.getId()), OWNER, OWNER_MEMBERSHIPS)
                .param("sessionId", String.valueOf(id)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(1)))
        .andExpect(jsonPath("$.content[0].timeSeconds").value(270));
    mockMvc
        .perform(
            as(get("/aldebaran/scores/leaderboard/" + fran.getId()), OTHER_ATHLETE, "999:ATHLETE:")
                .param("sessionId", String.valueOf(id)))
        .andExpect(status().isForbidden());

    // Another athlete cannot use this journal
    mockMvc
        .perform(
            as(post("/aldebaran/scores"), OTHER_ATHLETE, ATHLETE_MEMBERSHIPS).content(json(franScore)))
        .andExpect(status().isBadRequest());

    // Journal: blocks unchecked, deletion refused while scores are linked
    mockMvc
        .perform(
            as(put("/aldebaran/session-logs/" + logId + "/blocks/" + warmUpId), ATHLETE, ATHLETE_MEMBERSHIPS)
                .content("{\"done\":false}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.blocks[0].done").value(false))
        .andExpect(jsonPath("$.scores", hasSize(2)));
    mockMvc
        .perform(
            as(put("/aldebaran/session-logs/" + logId + "/blocks/" + warmUpId), OTHER_ATHLETE, ATHLETE_MEMBERSHIPS)
                .content("{\"done\":true}"))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(as(delete("/aldebaran/session-logs/" + logId), ATHLETE, ATHLETE_MEMBERSHIPS))
        .andExpect(status().isConflict());
    mockMvc
        .perform(as(get("/aldebaran/session-logs/me"), ATHLETE, ATHLETE_MEMBERSHIPS))
        .andExpect(jsonPath("$.content", hasSize(1)))
        .andExpect(jsonPath("$.content[0].scores", hasSize(2)));

    // Scored blocks frozen, deletion refused, visibility still editable
    mockMvc
        .perform(
            as(put("/aldebaran/sessions/" + id), OWNER, OWNER_MEMBERSHIPS)
                .content(json(wodSession(BOX, null, null, List.of(skill(), borrowed(fran.getId(), false))))))
        .andExpect(status().isConflict());
    mockMvc
        .perform(as(delete("/aldebaran/sessions/" + id), OWNER, OWNER_MEMBERSHIPS))
        .andExpect(status().isConflict());
    mockMvc
        .perform(
            as(put("/aldebaran/sessions/" + id + "/visibility"), OWNER, OWNER_MEMBERSHIPS)
                .content(json(new SessionVisibilityRequest(VisibilityPolicy.PARTICIPANTS_ONLY, null))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.visibilityPolicy").value("PARTICIPANTS_ONLY"))
        .andExpect(jsonPath("$.contentVisibleFrom").value(nullValue()))
        .andExpect(jsonPath("$.capabilities.canDelete").value(false));

    // Borrowed Fran cannot be deleted while a block uses it (even by an admin)
    mockMvc
        .perform(
            delete("/aldebaran/wods/" + fran.getId())
                .header("X-Auth-User-Id", "9")
                .header("X-Auth-User-Role", "ADMIN")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isConflict());
  }

  private static SessionBlockRequest keep(JsonNode block) {
    JsonNode wod = block.get("wod");
    return new SessionBlockRequest(
        block.get("id").asLong(), Kind.valueOf(block.get("kind").asString()), null, null, null,
        block.get("optional").asBoolean(), null, 10,
        block.get("kind").asString().equals("WARM_UP") ? "Hip mobility" : null,
        block.get("kind").asString().equals("WARM_UP") ? "Mobilité hanches" : null, false,
        wod != null && !wod.isNull() ? wod.get("id").asLong() : null, null);
  }

  private SessionBlockRequest withKind(SessionBlockRequest b, Kind kind) {
    return new SessionBlockRequest(
        b.id(), kind, b.label(), b.themeEn(), b.themeFr(), b.optional(), b.stimulus(),
        b.plannedMinutes(), b.textEn(), b.textFr(), b.competition(), b.wodId(), b.wod());
  }

  private SessionBlockRequest withWodId(SessionBlockRequest b, Long wodId) {
    return new SessionBlockRequest(
        b.id(), b.kind(), b.label(), b.themeEn(), b.themeFr(), b.optional(), b.stimulus(),
        b.plannedMinutes(), b.textEn(), b.textFr(), b.competition(), wodId, null);
  }

  private void putBlocks(long id, List<SessionBlockRequest> blocks, int expectedStatus)
      throws Exception {
    mockMvc
        .perform(
            as(put("/aldebaran/sessions/" + id), OWNER, OWNER_MEMBERSHIPS)
                .content(json(wodSession(BOX, null, null, blocks))))
        .andExpect(status().is(expectedStatus));
  }

  @Test
  @DisplayName("Per-block lock: scored block frozen, checked block undeletable but editable")
  void perBlockLock() throws Exception {
    SessionBlockRequest accessory =
        new SessionBlockRequest(
            null, Kind.ACCESSORY, null, null, null, true, null, 10, null, null, false, null,
            squatWod());
    JsonNode session =
        create(
            wodSession(
                BOX, VisibilityPolicy.AFTER_PARTICIPANTS, null,
                List.of(warmUp(), skill(), borrowed(fran.getId(), false), accessory)),
            OWNER, OWNER_MEMBERSHIPS);
    long id = session.get("id").asLong();
    long accessoryWodId = session.at("/blocks/3/wod/id").asLong();
    // Without journal every block is free
    assertTrue(session.at("/blocks/3/capabilities/canDelete").asBoolean());
    assertFalse(session.at("/blocks/3/capabilities/frozen").asBoolean());
    assertTrue(session.at("/capabilities/canDelete").asBoolean());

    // The athlete logs the session (4 blocks checked) and scores the accessory only
    mockMvc
        .perform(as(post("/aldebaran/sessions/" + id + "/logs"), ATHLETE, ATHLETE_MEMBERSHIPS))
        .andExpect(status().isCreated());
    ScoreRequest accessoryScore =
        new ScoreRequest(
            null, today, accessoryWodId, null, null, null, null, null, null, Unit.KG, null, null,
            null, ScalingLevel.RX, false, null, null, null, null,
            List.of(new ScoreSetRequest(5, 100.0, true)), false);
    mockMvc
        .perform(
            as(post("/aldebaran/scores"), ATHLETE, ATHLETE_MEMBERSHIPS)
                .content(json(accessoryScore)))
        .andExpect(status().isCreated());
    // A Fran done outside the session does not freeze the block borrowing it
    ScoreRequest franElsewhere =
        new ScoreRequest(
            null, today.minusDays(3), fran.getId(), 4, 0, null, null, null, null, null, null, null,
            null, ScalingLevel.RX, false, null, null, null, null, null, false);
    mockMvc
        .perform(
            as(post("/aldebaran/scores"), ATHLETE, ATHLETE_MEMBERSHIPS)
                .content(json(franElsewhere)))
        .andExpect(status().isCreated());

    JsonNode current = objectMapper.readTree(
        mockMvc.perform(as(get("/aldebaran/sessions/" + id), OWNER, OWNER_MEMBERSHIPS))
            .andReturn().getResponse().getContentAsString());
    // Capabilities: frozen accessory, checked blocks undeletable but modifiable
    assertTrue(current.at("/blocks/3/capabilities/frozen").asBoolean());
    assertFalse(current.at("/blocks/3/capabilities/canModify").asBoolean());
    assertFalse(current.at("/blocks/3/capabilities/canDelete").asBoolean());
    for (int i = 0; i < 3; i++) {
      assertFalse(current.at("/blocks/" + i + "/capabilities/frozen").asBoolean());
      assertFalse(current.at("/blocks/" + i + "/capabilities/canDelete").asBoolean());
    }
    assertTrue(current.at("/blocks/2/capabilities/canModify").asBoolean());
    assertTrue(current.at("/capabilities/canModify").asBoolean());
    assertFalse(current.at("/capabilities/canDelete").asBoolean());

    SessionBlockRequest warm = keep(current.at("/blocks/0"));
    SessionBlockRequest skillBlock = keep(current.at("/blocks/1"));
    SessionBlockRequest franBlock = keep(current.at("/blocks/2"));
    SessionBlockRequest accBlock = keep(current.at("/blocks/3"));

    // Frozen block: kind, WOD (written or borrowed) and removal refused
    putBlocks(id, List.of(warm, skillBlock, franBlock, withKind(accBlock, Kind.FINISHER)), 409);
    putBlocks(id, List.of(warm, skillBlock, franBlock, withWodId(accBlock, open.getId())), 409);
    putBlocks(id, List.of(warm, skillBlock, franBlock,
        new SessionBlockRequest(accBlock.id(), Kind.ACCESSORY, null, null, null, true, null, 10,
            null, null, false, null, squatWod())), 409);
    putBlocks(id, List.of(warm, skillBlock, franBlock), 409);
    // Checked blocks cannot be removed
    putBlocks(id, List.of(skillBlock, franBlock, accBlock), 409);
    // Frame and deletion stay locked
    mockMvc
        .perform(
            as(put("/aldebaran/sessions/" + id), OWNER, OWNER_MEMBERSHIPS)
                .content(json(new SessionRequest(
                    SessionType.WOD, Discipline.CROSSFIT, today.plusDays(1), "Tuesday", null, null,
                    BOX, null, null, List.of(warm, skillBlock, franBlock, accBlock)))))
        .andExpect(status().isConflict());
    mockMvc
        .perform(as(delete("/aldebaran/sessions/" + id), OWNER, OWNER_MEMBERSHIPS))
        .andExpect(status().isConflict());

    mockMvc
        .perform(
            as(put("/aldebaran/sessions/" + id), OWNER, OWNER_MEMBERSHIPS)
                .content(json(new SessionRequest(
                    SessionType.WOD, Discipline.WEIGHTLIFTING, today, "Tuesday", null, null,
                    BOX, null, null, List.of(warm, skillBlock, franBlock, accBlock)))))
        .andExpect(status().isConflict());

    // Everything else stays editable: title, texts, checked block WOD and kind, add, reorder
    SessionBlockRequest swapped = withWodId(franBlock, open.getId());
    SessionBlockRequest extra =
        new SessionBlockRequest(
            null, Kind.FINISHER, null, null, null, true, null, 5, null, null, false,
            fran.getId(), null);
    mockMvc
        .perform(
            as(put("/aldebaran/sessions/" + id), OWNER, OWNER_MEMBERSHIPS)
                .content(json(new SessionRequest(
                    SessionType.WOD, Discipline.CROSSFIT, today, "New title", "New notes", null,
                    BOX, null, null, List.of(accBlock, skillBlock, swapped, warm, extra)))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("New title"))
        .andExpect(jsonPath("$.blocks[0].kind").value("ACCESSORY"))
        .andExpect(jsonPath("$.blocks[0].capabilities.frozen").value(true))
        .andExpect(jsonPath("$.blocks[2].wod.id").value(open.getId()))
        .andExpect(jsonPath("$.blocks[2].capabilities.canDelete").value(false))
        .andExpect(jsonPath("$.blocks[4].capabilities.canDelete").value(true))
        .andExpect(jsonPath("$.blocks[4].capabilities.frozen").value(false));
  }

  @Test
  @DisplayName("Per-block lock: a score freezes only the block it was logged for")
  void scoreFreezesItsBlockOnly() throws Exception {
    SessionBlockRequest finisher =
        new SessionBlockRequest(
            null, Kind.FINISHER, null, null, null, true, null, 5, null, null, false,
            fran.getId(), null);
    JsonNode session =
        create(
            wodSession(
                BOX, VisibilityPolicy.AFTER_PARTICIPANTS, null,
                List.of(skill(), borrowed(fran.getId(), false), finisher)),
            OWNER, OWNER_MEMBERSHIPS);
    long id = session.get("id").asLong();
    long wodBlockId = session.at("/blocks/1/id").asLong();
    long finisherBlockId = session.at("/blocks/2/id").asLong();
    MvcResult logged =
        mockMvc
            .perform(as(post("/aldebaran/sessions/" + id + "/logs"), ATHLETE, ATHLETE_MEMBERSHIPS))
            .andExpect(status().isCreated())
            .andReturn();
    long logId =
        objectMapper.readTree(logged.getResponse().getContentAsString()).get("id").asLong();

    // A block that does not hold the WOD is refused
    ScoreRequest wrongBlock =
        new ScoreRequest(
            null, today, fran.getId(), 4, 30, null, null, null, null, null, null, null, null,
            ScalingLevel.RX, false, null, null, null, logId, session.at("/blocks/0/id").asLong(),
            null, null, false, null);
    mockMvc
        .perform(as(post("/aldebaran/scores"), ATHLETE, ATHLETE_MEMBERSHIPS).content(json(wrongBlock)))
        .andExpect(status().isBadRequest());
    ScoreRequest franScore =
        new ScoreRequest(
            null, today, fran.getId(), 4, 30, null, null, null, null, null, null, null, null,
            ScalingLevel.RX, false, null, null, null, logId, wodBlockId, null, null, false, null);
    mockMvc
        .perform(as(post("/aldebaran/scores"), ATHLETE, ATHLETE_MEMBERSHIPS).content(json(franScore)))
        .andExpect(status().isCreated());

    JsonNode current = objectMapper.readTree(
        mockMvc.perform(as(get("/aldebaran/sessions/" + id), OWNER, OWNER_MEMBERSHIPS))
            .andReturn().getResponse().getContentAsString());
    assertTrue(current.at("/blocks/1/capabilities/frozen").asBoolean());
    assertFalse(current.at("/blocks/2/capabilities/frozen").asBoolean());
    assertEquals(finisherBlockId, current.at("/blocks/2/id").asLong());

    SessionBlockRequest skillBlock = keep(current.at("/blocks/0"));
    SessionBlockRequest wodBlock = keep(current.at("/blocks/1"));
    SessionBlockRequest finisherBlock = keep(current.at("/blocks/2"));
    // The scored borrowed block cannot swap its WOD; the other one can
    putBlocks(id, List.of(skillBlock, withWodId(wodBlock, open.getId()), finisherBlock), 409);
    putBlocks(id, List.of(skillBlock, wodBlock, withWodId(finisherBlock, open.getId())), 200);
  }

  @Test
  @DisplayName("Visibility: policies give the opening instant; a program uses ADVANCE / DAY_OF")
  void visibilityPolicies() throws Exception {
    JsonNode dayOf =
        create(
            wodSession(
                BOX, VisibilityPolicy.DAY_OF, today.atTime(18, 0),
                List.of(skill(), borrowed(fran.getId(), false))),
            OWNER,
            OWNER_MEMBERSHIPS);
    assertEquals(
        today.atTime(18, 0).atZone(PARIS).toInstant().toString(),
        dayOf.get("contentVisibleFrom").asString());

    JsonNode advance =
        create(
            wodSession(
                BOX, VisibilityPolicy.ADVANCE, today.minusDays(2).atTime(20, 0),
                List.of(skill(), borrowed(fran.getId(), false))),
            OWNER,
            OWNER_MEMBERSHIPS);
    // Already open: the athlete reads the content without logging
    mockMvc
        .perform(
            as(get("/aldebaran/sessions/" + advance.get("id").asLong()), ATHLETE, ATHLETE_MEMBERSHIPS))
        .andExpect(jsonPath("$.capabilities.contentVisible").value(true))
        .andExpect(jsonPath("$.blocks[0].wod.title").value("Back Squat 5x5"));

    // ADVANCE after the session's start, DAY_OF on another day: refused
    mockMvc
        .perform(
            as(post("/aldebaran/sessions"), OWNER, OWNER_MEMBERSHIPS)
                .content(
                    json(
                        wodSession(
                            BOX, VisibilityPolicy.ADVANCE, today.atTime(6, 0),
                            List.of(skill(), borrowed(fran.getId(), false))))))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(
            as(post("/aldebaran/sessions"), OWNER, OWNER_MEMBERSHIPS)
                .content(
                    json(
                        wodSession(
                            BOX, VisibilityPolicy.DAY_OF, today.plusDays(1).atTime(6, 0),
                            List.of(skill(), borrowed(fran.getId(), false))))))
        .andExpect(status().isBadRequest());

    // Participants only: a logged athlete reads it, never the whole box
    JsonNode participants = createBoxSession(VisibilityPolicy.PARTICIPANTS_ONLY);
    assertTrue(participants.get("contentVisibleFrom").isNull());

    // Program: AFTER refused, default ADVANCE
    mockMvc
        .perform(
            as(post("/aldebaran/sessions"), OWNER, OWNER_MEMBERSHIPS)
                .content(
                    json(
                        wodSession(
                            PROG, VisibilityPolicy.AFTER, null,
                            List.of(skill(), borrowed(fran.getId(), false))))))
        .andExpect(status().isBadRequest());
    JsonNode prog =
        create(
            wodSession(PROG, null, null, List.of(skill(), borrowed(fran.getId(), false))),
            OWNER,
            OWNER_MEMBERSHIPS);
    assertEquals("ADVANCE", prog.get("visibilityPolicy").asString());
  }

  @Test
  @DisplayName("Competition block: Open copied for the box, athletes submit, judges verify")
  void competitionBlock() throws Exception {
    JsonNode session =
        create(
            wodSession(
                BOX, VisibilityPolicy.ADVANCE, today.minusDays(1).atTime(12, 0),
                List.of(skill(), borrowed(open.getId(), true))),
            OWNER,
            OWNER_MEMBERSHIPS);
    long openCopyId = session.at("/blocks/1/wod/id").asLong();
    assertTrue(session.at("/blocks/1/competition").asBoolean());
    assertFalse(session.at("/blocks/1/borrowed").asBoolean());
    assertTrue(openCopyId != open.getId());

    ScoreRequest submitted =
        new ScoreRequest(
            null, today, openCopyId, null, null, null, 180, null, null, null, null, null, null,
            ScalingLevel.RX, false, null, null, null, null, null, true);
    ScoreRequest notSubmitted =
        new ScoreRequest(
            null, today, openCopyId, null, null, null, 150, null, null, null, null, null, null,
            ScalingLevel.RX, false, null, null, null, null, null, false);
    MvcResult s1 =
        mockMvc
            .perform(as(post("/aldebaran/scores"), ATHLETE, ATHLETE_MEMBERSHIPS).content(json(submitted)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.verificationRequested").value(true))
            .andReturn();
    MvcResult s2 =
        mockMvc
            .perform(
                as(post("/aldebaran/scores"), OTHER_ATHLETE, ATHLETE_MEMBERSHIPS)
                    .content(json(notSubmitted)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.verificationRequested").value(false))
            .andReturn();
    long submittedId = objectMapper.readTree(s1.getResponse().getContentAsString()).get("id").asLong();
    long plainId = objectMapper.readTree(s2.getResponse().getContentAsString()).get("id").asLong();

    mockMvc
        .perform(as(get("/aldebaran/scores/verification-queue/" + openCopyId), COACH, COACH_MEMBERSHIPS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].id").value(submittedId))
        .andExpect(jsonPath("$[0].capabilities.canVerify").value(true));
    mockMvc
        .perform(
            as(get("/aldebaran/scores/verification-queue/" + openCopyId), ATHLETE, ATHLETE_MEMBERSHIPS))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(as(post("/aldebaran/scores/" + submittedId + "/verify"), COACH, COACH_MEMBERSHIPS))
        .andExpect(status().isOk());
    mockMvc
        .perform(as(post("/aldebaran/scores/" + plainId + "/verify"), COACH, COACH_MEMBERSHIPS))
        .andExpect(status().isForbidden());

    // A competition WOD cannot be borrowed as is; a program has no competition block
    mockMvc
        .perform(
            as(post("/aldebaran/sessions"), OWNER, OWNER_MEMBERSHIPS)
                .content(json(wodSession(BOX, null, null, List.of(skill(), borrowed(openCopyId, false))))))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(
            as(post("/aldebaran/sessions"), OWNER, OWNER_MEMBERSHIPS)
                .content(json(wodSession(PROG, null, null, List.of(skill(), borrowed(open.getId(), true))))))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("Update merges blocks; delete removes the session WODs, borrowed WODs stay")
  void updateAndDelete() throws Exception {
    JsonNode session = createBoxSession(VisibilityPolicy.AFTER);
    long id = session.get("id").asLong();
    long squatId = session.at("/blocks/1/wod/id").asLong();
    long skillBlockId = session.at("/blocks/1/id").asLong();

    // Reorder: skill first (same block and WOD, updated in place), warm-up dropped
    List<SessionBlockRequest> blocks = new ArrayList<>();
    blocks.add(
        new SessionBlockRequest(
            skillBlockId, Kind.SKILL, "A", null, null, false, null, null, null, null, false, null,
            squatWod()));
    blocks.add(borrowed(fran.getId(), false));
    mockMvc
        .perform(
            as(put("/aldebaran/sessions/" + id), OWNER, OWNER_MEMBERSHIPS)
                .content(json(wodSession(BOX, VisibilityPolicy.AFTER, null, blocks))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.blocks", hasSize(2)))
        .andExpect(jsonPath("$.blocks[0].id").value(skillBlockId))
        .andExpect(jsonPath("$.blocks[0].wod.id").value(squatId));

    mockMvc
        .perform(as(delete("/aldebaran/sessions/" + id), OWNER, OWNER_MEMBERSHIPS))
        .andExpect(status().isNoContent());
    assertTrue(wodRepository.findById(squatId).isEmpty());
    assertTrue(wodRepository.findById(fran.getId()).isPresent());
  }

  @Test
  @DisplayName("Personal session: author only, week of a specialty from its Monday")
  void personalSession() throws Exception {
    SessionRequest request =
        new SessionRequest(
            SessionType.SPECIALTY, Discipline.STRENGTH, today, "My squat day", null, null, null,
            VisibilityPolicy.AFTER, null, List.of(skill()));
    JsonNode session = create(request, ATHLETE, ATHLETE_MEMBERSHIPS);
    LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

    assertEquals(monday.toString(), session.get("date").asString());
    assertEquals(monday.plusDays(6).toString(), session.get("endDate").asString());
    assertTrue(session.get("visibilityPolicy").isNull());
    assertTrue(session.at("/capabilities/canModify").asBoolean());

    mockMvc
        .perform(
            as(get("/aldebaran/sessions/" + session.get("id").asLong()), OTHER_ATHLETE, ATHLETE_MEMBERSHIPS))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(as(get("/aldebaran/sessions").param("scope", "MINE"), ATHLETE, ATHLETE_MEMBERSHIPS))
        .andExpect(jsonPath("$.content", hasSize(1)));
  }

  @Test
  @DisplayName("Settings: members read, MANAGE_SETTINGS writes, a program keeps its policies")
  void settings() throws Exception {
    mockMvc
        .perform(as(get("/aldebaran/gyms/" + BOX + "/session-settings"), ATHLETE, ATHLETE_MEMBERSHIPS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.defaultVisibility").value("AFTER_PARTICIPANTS"))
        .andExpect(jsonPath("$.timeZone").value("Europe/Paris"));
    mockMvc
        .perform(
            as(put("/aldebaran/gyms/" + BOX + "/session-settings"), ATHLETE, ATHLETE_MEMBERSHIPS)
                .content(json(new GymSessionSettingsDto(VisibilityPolicy.ADVANCE, "Europe/Paris"))))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            as(put("/aldebaran/gyms/" + BOX + "/session-settings"), OWNER, OWNER_MEMBERSHIPS)
                .content(
                    json(new GymSessionSettingsDto(VisibilityPolicy.PARTICIPANTS_ONLY, "America/Montreal"))))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            as(put("/aldebaran/gyms/" + PROG + "/session-settings"), OWNER, OWNER_MEMBERSHIPS)
                .content(json(new GymSessionSettingsDto(VisibilityPolicy.AFTER, "Europe/Paris"))))
        .andExpect(status().isBadRequest());
    // The time zone is the gym's, in Antares (D267): a value sent here is ignored
    mockMvc
        .perform(
            as(put("/aldebaran/gyms/" + BOX + "/session-settings"), OWNER, OWNER_MEMBERSHIPS)
                .content(
                    json(new GymSessionSettingsDto(VisibilityPolicy.PARTICIPANTS_ONLY, "Mars/Olympus"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.timeZone").value("Europe/Paris"));

    // New sessions take the default
    JsonNode session =
        create(
            wodSession(BOX, null, null, List.of(skill(), borrowed(fran.getId(), false))),
            OWNER,
            OWNER_MEMBERSHIPS);
    assertEquals("PARTICIPANTS_ONLY", session.get("visibilityPolicy").asString());
  }

  @Test
  @DisplayName("Admin lists: only the admin's own gyms, another gym on request; direct read allowed")
  void adminLists() throws Exception {
    createBoxSession(VisibilityPolicy.AFTER);
    JsonNode other =
        create(
            new SessionRequest(
                SessionType.SPECIALTY, Discipline.STRENGTH, today, "Mine", null, null, null, null,
                null, List.of(skill())),
            ATHLETE,
            ATHLETE_MEMBERSHIPS);

    // Admin member of another gym: neither the box's sessions nor others' personal ones
    MockHttpServletRequestBuilder adminList =
        get("/aldebaran/sessions")
            .header("X-Auth-User-Id", "9")
            .header("X-Auth-User-Role", "ADMIN")
            .header("X-Auth-Memberships", "555:OWNER:WOD_WRITE")
            .header("X-Internal-Secret", "test-internal-secret");
    mockMvc.perform(adminList).andExpect(jsonPath("$.content", hasSize(0)));
    mockMvc
        .perform(adminList.param("scope", "GYM").param("gymId", String.valueOf(BOX)))
        .andExpect(jsonPath("$.content", hasSize(1)));
    mockMvc
        .perform(
            get("/aldebaran/sessions/" + other.get("id").asLong())
                .header("X-Auth-User-Id", "9")
                .header("X-Auth-User-Role", "ADMIN")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.capabilities.canLog").value(false))
        .andExpect(jsonPath("$.capabilities.participant").value(false));
    // Reading is not taking part: an admin's journal would lock someone else's session
    mockMvc
        .perform(
            post("/aldebaran/sessions/" + other.get("id").asLong() + "/logs")
                .header("X-Auth-User-Id", "9")
                .header("X-Auth-User-Role", "ADMIN")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isForbidden());
  }
}
