package apex.stellar.aldebaran.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import apex.stellar.aldebaran.config.BaseIntegrationTest;
import apex.stellar.aldebaran.model.entities.Movement;
import apex.stellar.aldebaran.model.enums.Category;
import apex.stellar.aldebaran.model.enums.Division;
import apex.stellar.aldebaran.model.enums.Equipment;
import apex.stellar.aldebaran.repository.MovementRepository;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Integration tests of the scores of the WOD model of lot E (D198): tiers, sum of round times,
 * carried load left aside, linked WOD (18.2a after 18.2) and a computed team score.
 */
class WodModelScoreIT extends BaseIntegrationTest {

  private static final long GYM = 801L;
  private static final long COACH = 8000L;
  private static final long ANNE = 8001L;
  private static final long BOB = 8002L;
  private static final String STAFF = GYM + ":COACH:WOD_WRITE";
  private static final String MEMBER = GYM + ":ATHLETE:";

  @Autowired private MovementRepository movementRepository;

  private Movement pullUp;
  private Movement clean;

  @BeforeEach
  void setUp() {
    pullUp = movement("Pull-up E", Category.PULLING, Set.of());
    clean = movement("Clean E", Category.CLEAN, Set.of(Equipment.BARBELL));
    when(antaresClient.isGymMember(GYM, BOB)).thenReturn(true);
    when(antaresClient.getUserDivision(BOB)).thenReturn(Division.MEN);
  }

  private Movement movement(String name, Category category, Set<Equipment> equipment) {
    return movementRepository.save(
        Movement.builder()
            .name(name)
            .category(category)
            .equipment(new HashSet<>(equipment))
            .techniques(new HashSet<>())
            .impliedEquipment(equipment.contains(Equipment.BARBELL) ? Equipment.BARBELL : null)
            .targetedMuscles(new HashSet<>())
            .build());
  }

  private static MockHttpServletRequestBuilder as(
      MockHttpServletRequestBuilder request, long userId, String memberships) {
    return request
        .header("X-Auth-User-Id", String.valueOf(userId))
        .header("X-Auth-User-Role", "USER")
        .header("X-Auth-User-Division", "MEN")
        .header("X-Auth-Memberships", memberships)
        .header("X-Internal-Secret", "test-internal-secret")
        .contentType(MediaType.APPLICATION_JSON);
  }

  private long wod(String body) throws Exception {
    String json =
        mockMvc
            .perform(as(post("/aldebaran/wods"), COACH, STAFF).content(body))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return objectMapper.readTree(json).get("id").asLong();
  }

  private ResultActions score(long userId, String body) throws Exception {
    return mockMvc.perform(as(post("/aldebaran/scores"), userId, MEMBER).content(body));
  }

  private long id(ResultActions result) throws Exception {
    return objectMapper
        .readTree(result.andReturn().getResponse().getContentAsString())
        .get("id")
        .asLong();
  }

  private static String base(long wodId, String scaling, String extra) {
    return """
        {"date": "%s", "wodId": %d, "scaling": "%s", "timeCapped": false,
         "verificationRequested": false, %s}
        """
        .formatted(LocalDate.now(), wodId, scaling, extra);
  }

  @Test
  @DisplayName("Tiers: the block reached and the reps in it give the total, blocks repeated")
  void tiers() throws Exception {
    long id =
        wod(
            """
            {"title": "Tiers", "wodType": "AMRAP", "scoreType": "REPS", "gymId": %d,
             "isPublic": false, "competition": false, "timeCapSeconds": 1200,
             "rules": {"blocksRepeat": true},
             "blocks": [{"blockIndex": 1, "rounds": 2}, {"blockIndex": 2}],
             "movements": [
               {"movementId": %d, "orderIndex": 1, "repsScheme": "10", "rules": {"blockIndex": 1}},
               {"movementId": %d, "orderIndex": 2, "repsScheme": "5", "rules": {"blockIndex": 2},
                "positionValues": [{"position": 2, "field": "REPS", "value": 7}]}]}
            """
                .formatted(GYM, pullUp.getId(), pullUp.getId()));

    // Block 1 (2 x 10) + block 2 (5) + block 1 again (20) + 3 reps in block 2 (2nd time)
    score(ANNE, base(id, "RX", "\"blockReached\": 4, \"reps\": 3"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.reps").value(48))
        .andExpect(jsonPath("$.blockReached").value(4));

    // Without repeat, past the last block is refused
    long fixed =
        wod(
            """
            {"title": "Tiers 2", "wodType": "AMRAP", "scoreType": "REPS", "gymId": %d,
             "isPublic": false, "competition": false,
             "blocks": [{"blockIndex": 1}],
             "movements": [
               {"movementId": %d, "orderIndex": 1, "repsScheme": "10", "rules": {"blockIndex": 1}}]}
            """
                .formatted(GYM, pullUp.getId()));
    score(ANNE, base(fixed, "RX", "\"blockReached\": 2, \"reps\": 3"))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("Sum of round times: the time is their sum; required, at most the WOD's rounds")
  void roundTimes() throws Exception {
    long id =
        wod(
            """
            {"title": "Round times", "wodType": "FOR_TIME", "structure": "ROUNDS", "rounds": 3,
             "scoreType": "TIME", "gymId": %d, "isPublic": false, "competition": false,
             "rules": {"scoreMode": "SUM_OF_ROUND_TIMES"},
             "movements": [{"movementId": %d, "orderIndex": 1, "repsScheme": "10"}]}
            """
                .formatted(GYM, pullUp.getId()));

    score(ANNE, base(id, "RX", "\"roundTimes\": [60, 70, 80]"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.timeSeconds").value(210))
        .andExpect(jsonPath("$.roundTimes[2]").value(80));
    score(ANNE, base(id, "RX", "\"timeMinutes\": 3"))
        .andExpect(status().isBadRequest());
    score(ANNE, base(id, "RX", "\"roundTimes\": [60, 70, 80, 90]"))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("Carried load left aside: Scaled, unless the WOD makes it optional")
  void withoutCarriedLoad() throws Exception {
    String murph =
        """
        {"title": "%s", "wodType": "FOR_TIME", "structure": "CHIPPER", "scoreType": "TIME",
         "gymId": %d, "isPublic": false, "competition": false,
         "carriedLoad": 20, "carriedLoadUnit": "LBS",
         "rules": {"carriedLoadType": "VEST", "carriedLoadOptional": %s},
         "movements": [{"movementId": %d, "orderIndex": 1, "repsScheme": "100"}]}
        """;
    long required = wod(murph.formatted("Murph E", GYM, false, pullUp.getId()));
    long optional = wod(murph.formatted("Murph E opt", GYM, true, pullUp.getId()));
    String body = "\"timeMinutes\": 45, \"withoutCarriedLoad\": true";

    score(ANNE, base(required, "RX", body))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.scaling").value("SCALED"))
        .andExpect(jsonPath("$.withoutCarriedLoad").value(true));
    score(ANNE, base(optional, "RX", body))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.scaling").value("RX"));
  }

  @Test
  @DisplayName("Linked WOD: 18.2a needs an 18.2 score; the last 18.2 score stays while 18.2a has one")
  void linkedWod() throws Exception {
    long first =
        wod(
            """
            {"title": "18.2 E", "wodType": "FOR_TIME", "structure": "LADDER", "scoreType": "TIME",
             "repScheme": "1-2-3", "gymId": %d, "isPublic": false, "competition": false,
             "movements": [{"movementId": %d, "orderIndex": 1, "repsScheme": "1-2-3"}]}
            """
                .formatted(GYM, pullUp.getId()));
    long second =
        wod(
            """
            {"title": "18.2a E", "wodType": "FOR_LOAD", "structure": "MAX", "scoreType": "WEIGHT",
             "repMax": 1, "gymId": %d, "isPublic": false, "competition": false,
             "rules": {"followsWodId": %d, "followsSharedCap": true},
             "movements": [{"movementId": %d, "orderIndex": 1, "repsScheme": "1"}]}
            """
                .formatted(GYM, first, clean.getId()));
    String lift = "\"maxWeight\": 100, \"weightUnit\": \"KG\"";

    score(ANNE, base(second, "RX", lift)).andExpect(status().isBadRequest());
    long firstScore =
        id(score(ANNE, base(first, "RX", "\"timeMinutes\": 8")).andExpect(status().isCreated()));
    score(ANNE, base(second, "RX", lift)).andExpect(status().isCreated());

    mockMvc
        .perform(as(delete("/aldebaran/scores/" + firstScore), ANNE, MEMBER))
        .andExpect(status().isConflict());
  }

  @Test
  @DisplayName("Computed team score: every member's value, the score being their sum")
  void memberValues() throws Exception {
    long id =
        wod(
            """
            {"title": "Team ladder", "wodType": "FOR_LOAD", "structure": "MAX", "scoreType": "WEIGHT",
             "gymId": %d, "isPublic": false, "competition": false, "teamSize": 2,
             "teamMode": "SPLIT", "rules": {"teamScoreMode": "SUM_OF_MEMBER_BESTS"},
             "movements": [{"movementId": %d, "orderIndex": 1, "repsScheme": "1"}]}
            """
                .formatted(GYM, clean.getId()));
    String team = "\"teammateIds\": [%d], \"weightUnit\": \"KG\", \"memberValues\": [%s]";

    score(
            ANNE,
            base(
                id,
                "RX",
                team.formatted(
                    BOB, "{\"userId\": %d, \"value\": 100}, {\"userId\": %d, \"value\": 80}"
                        .formatted(ANNE, BOB))))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.maxWeight").value(180.0))
        .andExpect(jsonPath("$.memberValue").value(100.0));

    // A missing member's value is refused
    score(
            ANNE,
            base(id, "RX", team.formatted(BOB, "{\"userId\": %d, \"value\": 100}".formatted(ANNE))))
        .andExpect(status().isBadRequest());
  }
}
