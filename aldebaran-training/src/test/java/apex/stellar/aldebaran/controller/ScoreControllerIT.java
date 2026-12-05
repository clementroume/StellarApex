package apex.stellar.aldebaran.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import apex.stellar.aldebaran.config.BaseIntegrationTest;
import apex.stellar.aldebaran.dto.ScoreRequest;
import apex.stellar.aldebaran.model.entities.Score;
import apex.stellar.aldebaran.model.entities.Score.ScalingLevel;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.WodBlock;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import apex.stellar.aldebaran.model.enums.Unit;
import apex.stellar.aldebaran.repository.ScoreRepository;
import apex.stellar.aldebaran.repository.WodRepository;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;

/**
 * Integration tests for {@link ScoreController}.
 *
 * <p>Verifies the full lifecycle of a score: Input (User Units) -> Storage (System Units) -> Output
 * (User Units).
 */
@Transactional
class ScoreControllerIT extends BaseIntegrationTest {

  @Autowired private ScoreRepository scoreRepository;
  @Autowired private WodRepository wodRepository;

  private Wod fran;
  private Wod gymWod;

  @BeforeEach
  void setUp() {
    scoreRepository.deleteAll();
    wodRepository.deleteAll();

    fran =
        Wod.builder()
            .title("Fran")
            .wodType(WodType.FOR_TIME)
            .scoreType(ScoreType.TIME)
            .timeCapSeconds(600)
            .isPublic(true)
            .build();
    wodRepository.save(fran);

    // WOD privé appartenant au Gym 101
    gymWod =
        Wod.builder()
            .title("Gym 101 Exclusive")
            .wodType(WodType.AMRAP)
            .scoreType(ScoreType.REPS)
            .repsPerRound(30)
            .gymId(101L)
            .isPublic(false)
            .build();
    wodRepository.save(gymWod);
  }

  // -------------------------------------------------------------------------
  // Normalization Tests (POST)
  // -------------------------------------------------------------------------

  @Test
  @DisplayName("POST /scores: should normalize Time Input (1 min 30 -> 90s)")
  void testLogScore_TimeNormalization() throws Exception {
    ScoreRequest request =
        new ScoreRequest(
            null,
            LocalDate.now(), // userId (defaults to current)
            fran.getId(),
            1,
            30, // 1 min 30s
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            ScalingLevel.RX,
            false, null,
            null, null);

    mockMvc
        .perform(
            post("/aldebaran/scores")
                .header("X-Auth-User-Id", "100")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isCreated())
        // Response should reflect user input preference
        .andExpect(jsonPath("$.timeMinutesPart").value(1))
        .andExpect(jsonPath("$.timeSecondsPart").value(30))
        .andExpect(jsonPath("$.timeDisplayUnit").value("MINUTES"));

    // DB Verification: Canonical storage
    List<Score> scores = scoreRepository.findAll();
    assert (scores.getFirst().getTimeSeconds() == 90);
  }

  @Test
  @DisplayName("POST /scores: should normalize Weight Input (LBS -> KG)")
  void testLogScore_WeightNormalization() throws Exception {

    Wod heavyWod =
        wodRepository.save(
            Wod.builder()
                .title("1RM Squat")
                .wodType(WodType.FOR_LOAD)
                .scoreType(ScoreType.WEIGHT)
                .isPublic(true)
                .authorId(100L)
                .build());

    // 225 LBS ~ 102.058 KG
    ScoreRequest request =
        new ScoreRequest(
            null,
            LocalDate.now(),
            heavyWod.getId(),
            null,
            null,
            null,
            null,
            225.0,
            null,
            Unit.LBS,
            null,
            null,
            null,
            ScalingLevel.RX,
            false, null,
            null, null);

    mockMvc
        .perform(
            post("/aldebaran/scores")
                .header("X-Auth-User-Id", "100")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isCreated())
        // Response should match input
        .andExpect(jsonPath("$.maxWeight").value(225.0))
        .andExpect(jsonPath("$.weightUnit").value("LBS"));

    // DB Verification: Canonical storage
    List<Score> scores = scoreRepository.findAll();
    double storedKg = scores.getFirst().getMaxWeightKg();
    assert (storedKg > 102.0 && storedKg < 103.0);
  }

  @Test
  @DisplayName("POST /scores: should normalize Distance Input (MILES -> METERS)")
  void testLogScore_DistanceNormalization() throws Exception {

    Wod runWod =
        wodRepository.save(
            Wod.builder()
                .title("5K Run")
                .wodType(WodType.FOR_TIME)
                .scoreType(ScoreType.DISTANCE) // TRÈS IMPORTANT
                .isPublic(true)
                .authorId(100L)
                .build());

    // 10 MILES ~ 16093.4 METERS
    ScoreRequest request =
        new ScoreRequest(
            null,
            LocalDate.now(),
            runWod.getId(),
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            10.0,
            Unit.MILES,
            null,
            ScalingLevel.RX,
            false, null,
            null, null);

    mockMvc
        .perform(
            post("/aldebaran/scores")
                .header("X-Auth-User-Id", "100")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isCreated())
        // Response should match input
        .andExpect(jsonPath("$.totalDistance").value(10.0))
        .andExpect(jsonPath("$.distanceUnit").value("MILES"));

    // DB Verification: Canonical storage
    List<Score> scores = scoreRepository.findAll();
    double storedMeters = scores.getFirst().getTotalDistanceMeters();
    assert (storedMeters > 16093.0 && storedMeters < 16094.0);
  }

  // -------------------------------------------------------------------------
  // Round-Trip Tests (GET retrieves what was POSTed)
  // -------------------------------------------------------------------------

  @Test
  @DisplayName("Round-Trip: POST in LBS -> DB (KG) -> GET in LBS")
  void testRoundTrip_Conversion() throws Exception {

    Wod heavyWod =
        wodRepository.save(
            Wod.builder()
                .title("1RM Bench")
                .wodType(WodType.FOR_LOAD)
                .scoreType(ScoreType.WEIGHT)
                .isPublic(true)
                .authorId(100L)
                .build());

    // 1. POST a complex score (Imperial units + Time split)
    ScoreRequest request =
        new ScoreRequest(
            null,
            LocalDate.now(),
            heavyWod.getId(),
            null,
            null,
            null,
            null,
            135.0,
            null,
            Unit.LBS,
            null,
            null,
            null,
            ScalingLevel.RX,
            false, null,
            null, null);

    mockMvc
        .perform(
            post("/aldebaran/scores")
                .header("X-Auth-User-Id", "100")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isCreated());

    // 2. GET the history
    mockMvc
        .perform(
            get("/aldebaran/scores/me?wodId=" + heavyWod.getId())
                .header("X-Auth-User-Id", "100")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(1)))
        // Verify Weight reconstruction (should be exactly 135.0 LBS)
        .andExpect(jsonPath("$.content[0].maxWeight").value(135.0))
        .andExpect(jsonPath("$.content[0].weightUnit").value("LBS"));
  }

  @Test
  @DisplayName("Round-Trip: POST in MILES -> DB (METERS) -> GET in MILES")
  void testRoundTrip_DistanceConversion() throws Exception {
    // 1. Create a WOD specifically for Distance
    Wod runWod =
        wodRepository.save(
            Wod.builder()
                .title("5K Run")
                .wodType(WodType.FOR_TIME)
                .scoreType(ScoreType.DISTANCE) // STRICT REQUIREMENT FOR DISTANCE
                .isPublic(true)
                .authorId(100L)
                .build());

    // 2. POST a score in Imperial units (5.0 MILES)
    ScoreRequest request =
        new ScoreRequest(
            null,
            LocalDate.now(),
            runWod.getId(),
            null, // timeMinutes
            null, // timeSeconds
            null, // rounds
            null, // reps
            null, // maxWeight
            null, // totalLoad
            null, // weightUnit
            5.0, // totalDistance
            Unit.MILES, // distanceUnit
            null, // totalCalories
            ScalingLevel.RX,
            false, null,
            null, null);

    mockMvc
        .perform(
            post("/aldebaran/scores")
                .header("X-Auth-User-Id", "100")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isCreated());

    // 3. GET the history and verify it is served back in MILES exactly as inputted
    mockMvc
        .perform(
            get("/aldebaran/scores/me?wodId=" + runWod.getId())
                .header("X-Auth-User-Id", "100")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(1)))
        // Verify Distance reconstruction (should be exactly 5.0 MILES)
        .andExpect(jsonPath("$.content[0].totalDistance").value(5.0))
        .andExpect(jsonPath("$.content[0].distanceUnit").value("MILES"));
  }

  @Test
  @DisplayName("Round-Trip: POST Time (Min:Sec) -> DB (Total Sec) -> GET (Min:Sec)")
  void testRoundTrip_TimeConversion() throws Exception {
    // 1. Create a WOD specifically for Time
    Wod timeWod =
        wodRepository.save(
            Wod.builder()
                .title("Sprint")
                .wodType(WodType.FOR_TIME)
                .scoreType(ScoreType.TIME) // STRICT REQUIREMENT FOR TIME
                .isPublic(true)
                .authorId(100L)
                .build());

    // 2. POST a score with split time (2 min 15 sec)
    ScoreRequest request =
        new ScoreRequest(
            null,
            LocalDate.now(),
            timeWod.getId(),
            2, // timeMinutes
            15, // timeSeconds
            null, // rounds
            null, // reps
            null, // maxWeight
            null, // totalLoad
            null, // weightUnit
            null, // totalDistance
            null, // distanceUnit
            null, // totalCalories
            ScalingLevel.RX,
            false, null,
            null, null);

    mockMvc
        .perform(
            post("/aldebaran/scores")
                .header("X-Auth-User-Id", "100")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isCreated());

    // 3. GET the history and verify split time reconstruction
    mockMvc
        .perform(
            get("/aldebaran/scores/me?wodId=" + timeWod.getId())
                .header("X-Auth-User-Id", "100")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(1)))
        // Verify Time reconstruction (Total seconds + Split parts)
        .andExpect(jsonPath("$.content[0].timeSeconds").value(135))
        .andExpect(jsonPath("$.content[0].timeMinutesPart").value(2))
        .andExpect(jsonPath("$.content[0].timeSecondsPart").value(15))
        .andExpect(jsonPath("$.content[0].timeDisplayUnit").value("MINUTES"));
  }

  // -------------------------------------------------------------------------
  // GET Operations (History & Leaderboard)
  // -------------------------------------------------------------------------

  @Test
  @DisplayName("GET /scores/me: should return user history")
  void testGetMyScores_Success() throws Exception {
    createScore(100L, 120);

    mockMvc
        .perform(
            get("/aldebaran/scores/me")
                .header("X-Auth-User-Id", "100")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(1)))
        .andExpect(jsonPath("$.content[0].timeSeconds").value(120));
  }

  @Test
  @DisplayName("GET /leaderboard/{wodId}: should return PRs")
  void testGetLeaderboard_Success() throws Exception {
    createScore(101L, 100);
    createScore(102L, 120);

    mockMvc
        .perform(
            get("/aldebaran/scores/leaderboard/" + fran.getId())
                .header("X-Auth-User-Id", "100")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(2)));
  }

  @Test
  @DisplayName("GET /leaderboard/{wodId}: Gym WOD should be restricted to members")
  void testGetLeaderboard_GymAccess() throws Exception {
    // Member of Gym 101 -> OK
    mockMvc
        .perform(
            get("/aldebaran/scores/leaderboard/" + gymWod.getId())
                .header("X-Auth-User-Id", "50")
                .header("X-Auth-User-Role", "USER")
                .header("X-Auth-Memberships", "101:ATHLETE:")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isOk());

    // Member of Gym 102 -> Forbidden
    mockMvc
        .perform(
            get("/aldebaran/scores/leaderboard/" + gymWod.getId())
                .header("X-Auth-User-Id", "60")
                .header("X-Auth-User-Role", "USER")
                .header("X-Auth-Memberships", "102:ATHLETE:")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isForbidden());
  }

  // -------------------------------------------------------------------------
  // Standard Operations
  // -------------------------------------------------------------------------

  @Test
  @DisplayName("PUT /{id}: User updates own score -> 200 OK")
  void testUpdateScore_Owner_Success() throws Exception {
    Score score = createScore(100L, 100);

    ScoreRequest updateRequest =
        new ScoreRequest(
            100L,
            LocalDate.now(),
            fran.getId(),
            null,
            120,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            ScalingLevel.RX,
            false, null,
            null, null);

    mockMvc
        .perform(
            put("/aldebaran/scores/" + score.getId())
                .header("X-Auth-User-Id", "100")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(updateRequest)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.timeSeconds").value(120));
  }

  @Test
  @DisplayName("PUT /{id}: User tries to update other's score -> 403 Forbidden")
  void testUpdateScore_OtherUser_Forbidden() throws Exception {
    Score score = createScore(100L, 100); // Owner is 100

    ScoreRequest updateRequest =
        new ScoreRequest(
            100L,
            LocalDate.now(),
            fran.getId(),
            null,
            120,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            ScalingLevel.RX,
            false, null,
            null, null);

    mockMvc
        .perform(
            put("/aldebaran/scores/" + score.getId())
                .header("X-Auth-User-Id", "200") // User 200 tries to update
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(updateRequest)))
        .andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("PUT /{id}: Coach updates member score (Same Gym) -> 200 OK")
  void testUpdateScore_CoachSameGym_Success() throws Exception {
    // Score sur un WOD du Gym 101
    Score score =
        Score.builder()
            .wod(gymWod) // Gym 101
            .userId(100L)
            .date(LocalDate.now())
            .scaling(ScalingLevel.RX)
            .reps(300)
            .loggedAt(java.time.LocalDateTime.now())
            .build();
    score = scoreRepository.save(score);

    ScoreRequest updateRequest =
        new ScoreRequest(
            100L,
            LocalDate.now(),
            gymWod.getId(),
            null,
            null,
            12,
            0,
            null,
            null,
            null,
            null,
            null,
            null,
            ScalingLevel.RX,
            false, null,
            null, null);

    mockMvc
        .perform(
            put("/aldebaran/scores/" + score.getId())
                .header("X-Auth-User-Id", "50") // Coach
                .header("X-Auth-User-Role", "USER")
                .header("X-Auth-Memberships", "101:COACH:SCORE_VERIFY")
                .header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(updateRequest)))
        .andExpect(status().isOk())
        // 12 rounds of 30 reps, stored as total reps
        .andExpect(jsonPath("$.reps").value(360))
        .andExpect(jsonPath("$.rounds").doesNotExist());
  }

  @Test
  @DisplayName("POST /scores: Coach cannot log for an athlete, even in their gym -> 403")
  void testLogScore_CoachForAthlete_Forbidden() throws Exception {
    ScoreRequest request =
        new ScoreRequest(
            100L, // Target Athlete
            LocalDate.now(),
            gymWod.getId(), // Gym 101 WOD
            null,
            null,
            10,
            0,
            null,
            null,
            null,
            null,
            null,
            null,
            ScalingLevel.RX,
            false, null,
            null, null);

    mockMvc
        .perform(
            post("/aldebaran/scores")
                .header("X-Auth-User-Id", "50") // Coach
                .header("X-Auth-User-Role", "USER")
                .header("X-Auth-Memberships", "101:COACH:SCORE_VERIFY")
                .header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isForbidden());
    assert scoreRepository.findAll().isEmpty();
  }

  @Test
  @DisplayName("POST /scores: Coach cannot log for athlete in different gym")
  void testLogScore_CoachDifferentGym_Forbidden() throws Exception {
    ScoreRequest request =
        new ScoreRequest(
            100L, // Target Athlete
            LocalDate.now(),
            gymWod.getId(), // Gym 101 WOD
            10,
            0,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            ScalingLevel.RX,
            false, null,
            null, null);

    mockMvc
        .perform(
            post("/aldebaran/scores")
                .header("X-Auth-User-Id", "60") // Coach
                .header("X-Auth-User-Role", "USER")
                .header("X-Auth-Memberships", "102:COACH:")
                .header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("POST /scores: should return 400 for future date")
  void testLogScore_ValidationFailure() throws Exception {
    ScoreRequest request =
        new ScoreRequest(
            null,
            LocalDate.now(ZoneOffset.UTC).plusDays(2), // Future in every time zone
            fran.getId(),
            10,
            0,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            ScalingLevel.RX,
            false, null,
            null, null);

    mockMvc
        .perform(
            post("/aldebaran/scores")
                .header("X-Auth-User-Id", "100")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.title").value("Validation Error"));
  }

  @Test
  @DisplayName("DELETE /{id}: Admin deletes any score -> 204 No Content")
  void testDeleteScore_Admin_Success() throws Exception {
    Score score = createScore(100L, 100);

    mockMvc
        .perform(
            delete("/aldebaran/scores/" + score.getId())
                .header("X-Auth-User-Id", "1")
                .header("X-Auth-User-Role", "ADMIN")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isNoContent());

    assert (scoreRepository.findById(score.getId()).isEmpty());
  }

  @Test
  @DisplayName("DELETE /{id}: should delete own score")
  void testDeleteScore_Success() throws Exception {
    Score score =
        Score.builder()
            .wod(fran)
            .userId(100L)
            .date(LocalDate.now())
            .scaling(ScalingLevel.RX)
            .timeSeconds(100)
            .loggedAt(java.time.LocalDateTime.now())
            .build();
    score = scoreRepository.save(score);

    mockMvc
        .perform(
            delete("/aldebaran/scores/" + score.getId())
                .header("X-Auth-User-Id", "100")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isNoContent());
  }

  @Test
  @DisplayName("DELETE /{id}: should return 403 Forbidden when deleting others' score")
  void testDeleteScore_Others_Forbidden() throws Exception {
    Score score =
        Score.builder()
            .wod(fran)
            .userId(200L)
            .date(LocalDate.now())
            .scaling(ScalingLevel.RX)
            .timeSeconds(100)
            .loggedAt(java.time.LocalDateTime.now())
            .build();
    score = scoreRepository.save(score);

    mockMvc
        .perform(
            delete("/aldebaran/scores/" + score.getId())
                .header("X-Auth-User-Id", "999")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isForbidden());
  }

  // -------------------------------------------------------------------------
  // Comparison / Leaderboard Tests
  // -------------------------------------------------------------------------

  @Test
  @DisplayName("GET /{id}/compare: should return rank 1 for best score")
  void testCompareScore_Best() throws Exception {
    // 1. Create 3 scores for Fran (Time: Lower is better)
    // Score A: 100s (Best)
    // Score B: 200s
    // Score C: 300s

    createScore(101L, 100);
    Score scoreB = createScore(102L, 200);
    createScore(103L, 300);

    // 2. Compare Score B (Should be Rank 2)
    mockMvc
        .perform(
            get("/aldebaran/scores/" + scoreB.getId() + "/compare")
                .header("X-Auth-User-Id", "102")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rank").value(2))
        .andExpect(jsonPath("$.totalScores").value(3))
        .andExpect(jsonPath("$.percentile").value(50.0)); // (3-2)/2 * 100 = 50%
  }

  // -------------------------------------------------------------------------
  // Score rules (time cap, WOD consistency) and per-viewer responses
  // -------------------------------------------------------------------------

  private ScoreRequest franRequest(Long wodId, Integer minutes, Integer reps, boolean capped) {
    return new ScoreRequest(
        null, LocalDate.now(), wodId, minutes, null, null, reps, null, null, null, null, null,
        null, ScalingLevel.RX, capped, null, "my comment", null);
  }

  private org.springframework.test.web.servlet.ResultActions postAs(
      String userId, String memberships, ScoreRequest request) throws Exception {
    var builder =
        post("/aldebaran/scores")
            .header("X-Auth-User-Id", userId)
            .header("X-Auth-User-Role", "USER")
            .header("X-Internal-Secret", "test-internal-secret")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(request));
    if (memberships != null) {
      builder = builder.header("X-Auth-Memberships", memberships);
    }
    return mockMvc.perform(builder);
  }

  @Test
  @DisplayName("POST /scores: time-capped score stores reps without time, finished time is PR")
  void testLogScore_TimeCapped() throws Exception {
    postAs("100", null, franRequest(fran.getId(), 7, 45, true))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.timeCapped").value(true))
        .andExpect(jsonPath("$.timeSeconds").doesNotExist())
        .andExpect(jsonPath("$.reps").value(45))
        .andExpect(jsonPath("$.personalRecord").value(true))
        .andExpect(jsonPath("$.capabilities.canModify").value(true));

    postAs("100", null, franRequest(fran.getId(), 12, null, false))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.personalRecord").value(true));

    List<Score> scores = scoreRepository.findAll();
    assert scores.stream().filter(Score::isPersonalRecord).count() == 1;
  }

  @Test
  @DisplayName("POST /scores: time-capped score without reps -> 400 localized")
  void testLogScore_TimeCappedWithoutReps() throws Exception {
    postAs("100", null, franRequest(fran.getId(), 7, null, true))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("Enter the reps completed at the time cap."));
  }

  @Test
  @DisplayName("POST /scores: capped without a time cap or a cut-off -> 400 (lot E 9.2)")
  void testLogScore_CappedWithoutCap() throws Exception {
    Wod open = wodRepository.save(
        Wod.builder().title("No cap").wodType(WodType.FOR_TIME).scoreType(ScoreType.TIME).isPublic(true).build());
    postAs("100", null, franRequest(open.getId(), 7, 45, true))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("This WOD has no time cap or cut-off: the score cannot be capped."));
  }

  @Test
  @DisplayName("POST /scores: independent AMRAP windows add up their reps, one per block round (The Chief)")
  void testLogScore_Windows() throws Exception {
    Wod chief = Wod.builder().title("The Chief").wodType(WodType.AMRAP).scoreType(ScoreType.REPS).isPublic(true).build();
    chief.getBlocks().add(WodBlock.builder().wod(chief).blockIndex(1).rounds(3).timeCapSeconds(180).build());
    wodRepository.save(chief);
    String body = "{\"wodId\": %d, \"date\": \"%s\", \"scaling\": \"RX\", \"timeCapped\": false, \"verificationRequested\": false, \"windowReps\": %s}";
    mockMvc.perform(post("/aldebaran/scores")
            .header("X-Auth-User-Id", "100").header("X-Auth-User-Role", "USER")
            .header("X-Internal-Secret", "test-internal-secret").contentType(MediaType.APPLICATION_JSON)
            .content(body.formatted(chief.getId(), LocalDate.now(), "[40, 38, 35]")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.reps").value(113));
    mockMvc.perform(post("/aldebaran/scores")
            .header("X-Auth-User-Id", "100").header("X-Auth-User-Role", "USER")
            .header("X-Internal-Secret", "test-internal-secret").contentType(MediaType.APPLICATION_JSON)
            .content(body.formatted(chief.getId(), LocalDate.now(), "[40, 38]")))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("POST /scores: unknown WOD -> 404")
  void testLogScore_UnknownWod() throws Exception {
    postAs("100", null, franRequest(999_999L, 5, null, false)).andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("PUT /{id}: request pointing at another WOD -> 400, score unchanged")
  void testUpdateScore_WodMismatch() throws Exception {
    Score score = createScore(100L, 100);

    mockMvc
        .perform(
            put("/aldebaran/scores/" + score.getId())
                .header("X-Auth-User-Id", "100")
                .header("X-Auth-User-Role", "USER")
                .header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(franRequest(gymWod.getId(), 1, null, false))))
        .andExpect(status().isBadRequest());

    assert scoreRepository.findById(score.getId()).orElseThrow().getTimeSeconds() == 100;
  }

  @Test
  @DisplayName("GET /leaderboard: notes hidden from other athletes, shown to SCORE_VERIFY staff")
  void testLeaderboard_NotesPerViewer() throws Exception {
    Score score = createScore(100L, 100);
    score.setWod(gymWod);
    score.setReps(300);
    score.setUserComment("private");
    scoreRepository.save(score);

    String url = "/aldebaran/scores/leaderboard/" + gymWod.getId();
    mockMvc
        .perform(
            get(url)
                .header("X-Auth-User-Id", "200")
                .header("X-Auth-User-Role", "USER")
                .header("X-Auth-Memberships", "101:ATHLETE:")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].userComment").doesNotExist())
        .andExpect(jsonPath("$.content[0].capabilities.canModify").value(false));

    mockMvc
        .perform(
            get(url)
                .header("X-Auth-User-Id", "50")
                .header("X-Auth-User-Role", "USER")
                .header("X-Auth-Memberships", "101:COACH:SCORE_VERIFY")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].userComment").value("private"))
        .andExpect(jsonPath("$.content[0].capabilities.canModify").value(true));
  }

  @Test
  @DisplayName("POST /scores: EMOM rounds capped by the EMOM, tiebreak kept on a WOD that has one")
  void testRoundsAndTiebreak() throws Exception {
    Wod chelsea =
        wodRepository.save(
            Wod.builder()
                .title("Chelsea")
                .wodType(WodType.EMOM)
                .scoreType(ScoreType.ROUNDS)
                .emomInterval(60)
                .emomRounds(30)
                .isPublic(true)
                .build());
    Wod open =
        wodRepository.save(
            Wod.builder()
                .title("Open 25.3")
                .wodType(WodType.FOR_TIME)
                .scoreType(ScoreType.TIME)
                .timeCapSeconds(1200)
                .tiebreakEn("Time after the last full set of wall walks")
                .isPublic(true)
                .build());

    ScoreRequest rounds =
        new ScoreRequest(
            null, LocalDate.now(), chelsea.getId(), null, null, 24, null, null, null, null, null,
            null, null, ScalingLevel.RX, false, null, null, null);
    postAs("100", null, rounds)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.rounds").value(24))
        .andExpect(jsonPath("$.personalRecord").value(true));

    ScoreRequest tooMany =
        new ScoreRequest(
            null, LocalDate.now(), chelsea.getId(), null, null, 31, null, null, null, null, null,
            null, null, ScalingLevel.RX, false, null, null, null);
    postAs("100", null, tooMany)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("A score cannot exceed the 30 rounds of the EMOM."));

    ScoreRequest capped =
        new ScoreRequest(
            null, LocalDate.now(), open.getId(), null, null, null, 180, null, null, null, null,
            null, null, ScalingLevel.RX, true, 1105, null, null);
    postAs("100", null, capped)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.tiebreakSeconds").value(1105));

    ScoreRequest noTiebreakWod =
        new ScoreRequest(
            null, LocalDate.now(), chelsea.getId(), null, null, 25, null, null, null, null, null,
            null, null, ScalingLevel.RX, false, 300, null, null);
    postAs("100", null, noTiebreakWod)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.tiebreakSeconds").doesNotExist());
  }

  @Test
  @DisplayName("Open WOD in a box: score in a member gym, gym leaderboard, staff moderation")
  void testPublicWodScoredInGym() throws Exception {
    ScoreRequest inBox =
        new ScoreRequest(
            null, LocalDate.now(), fran.getId(), 4, 30, null, null, null, null, null, null, null,
            null, ScalingLevel.RX, false, null, null, 101L);
    String body = objectMapper.writeValueAsString(inBox);

    String created =
        mockMvc
            .perform(
                post("/aldebaran/scores")
                    .header("X-Auth-User-Id", "100")
                    .header("X-Auth-User-Role", "USER")
                    .header("X-Auth-Memberships", "101:ATHLETE:")
                    .header("X-Internal-Secret", "test-internal-secret")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.gymId").value(101))
            .andReturn()
            .getResponse()
            .getContentAsString();
    long scoreId = objectMapper.readTree(created).get("id").asLong();

    // Not a member of gym 101
    mockMvc
        .perform(
            post("/aldebaran/scores")
                .header("X-Auth-User-Id", "200")
                .header("X-Auth-User-Role", "USER")
                .header("X-Auth-Memberships", "102:ATHLETE:")
                .header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isForbidden());

    String url = "/aldebaran/scores/leaderboard/" + fran.getId() + "?gymIds=101";
    mockMvc
        .perform(
            get(url)
                .header("X-Auth-User-Id", "300")
                .header("X-Auth-User-Role", "USER")
                .header("X-Auth-Memberships", "101:ATHLETE:")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(1)))
        .andExpect(jsonPath("$.content[0].gymId").value(101));
    mockMvc
        .perform(
            get(url)
                .header("X-Auth-User-Id", "200")
                .header("X-Auth-User-Role", "USER")
                .header("X-Auth-Memberships", "102:ATHLETE:")
                .header("X-Internal-Secret", "test-internal-secret"))
        .andExpect(status().isForbidden());

    // The box's coach (SCORE_VERIFY) corrects the athlete's score on the public WOD
    mockMvc
        .perform(
            put("/aldebaran/scores/" + scoreId)
                .header("X-Auth-User-Id", "50")
                .header("X-Auth-User-Role", "USER")
                .header("X-Auth-Memberships", "101:COACH:SCORE_VERIFY")
                .header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.userId").value(100))
        .andExpect(jsonPath("$.capabilities.canModify").value(true));
  }

  private Score createScore(Long userId, int seconds) {
    Score s =
        Score.builder()
            .wod(fran)
            .userId(userId)
            .date(LocalDate.now())
            .scaling(ScalingLevel.RX)
            .timeSeconds(seconds)
            .personalRecord(true)
            .loggedAt(java.time.LocalDateTime.now())
            .build();
    return scoreRepository.save(s);
  }
}
