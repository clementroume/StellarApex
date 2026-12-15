package apex.stellar.aldebaran.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import apex.stellar.aldebaran.config.BaseIntegrationTest;
import apex.stellar.aldebaran.model.entities.Movement;
import apex.stellar.aldebaran.model.entities.MovementRecord;
import apex.stellar.aldebaran.model.entities.Session;
import apex.stellar.aldebaran.model.entities.Session.Discipline;
import apex.stellar.aldebaran.model.entities.Session.SessionType;
import apex.stellar.aldebaran.model.entities.SessionBlock;
import apex.stellar.aldebaran.model.entities.SessionBlock.Kind;
import apex.stellar.aldebaran.model.entities.SessionLog;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.enums.Category;
import apex.stellar.aldebaran.model.enums.Equipment;
import apex.stellar.aldebaran.repository.BalanceWeekRepository;
import apex.stellar.aldebaran.repository.MovementRecordRepository;
import apex.stellar.aldebaran.repository.MovementRepository;
import apex.stellar.aldebaran.repository.SessionLogRepository;
import apex.stellar.aldebaran.repository.SessionRepository;
import apex.stellar.aldebaran.repository.WodRepository;
import apex.stellar.sol.events.EventPublisher;
import apex.stellar.sol.events.contract.EventTypes;
import apex.stellar.sol.events.contract.GymDeleted;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A deleted gym takes its training data along (D315), through the broker: its sessions and WODs
 * go, a score done there on a public WOD stays without a gym, the records are rebuilt, the weeks
 * marked to rebuild, and nothing of another gym or of a personal session's own blocks changes.
 */
class GymDeletionIT extends BaseIntegrationTest {

  private static final long GYM = 41L;
  private static final long OTHER_GYM = 42L;
  private static final long ANNE = 400L;

  @Autowired private MovementRepository movementRepository;
  @Autowired private WodRepository wodRepository;
  @Autowired private SessionRepository sessionRepository;
  @Autowired private SessionLogRepository sessionLogRepository;
  @Autowired private MovementRecordRepository recordRepository;
  @Autowired private BalanceWeekRepository weekRepository;
  @Autowired private EventPublisher eventPublisher;
  @Autowired private TransactionTemplate transactionTemplate;
  @Autowired private JdbcTemplate jdbcTemplate;

  private Wod oneRm(Movement squat, String title, Long gymId, boolean isPublic) {
    Wod wod =
        Wod.builder()
            .title(title)
            .wodType(WodType.FOR_LOAD)
            .structure(WodStructure.MAX)
            .scoreType(ScoreType.WEIGHT)
            .repMax(1)
            .gymId(gymId)
            .isPublic(isPublic)
            .movements(new ArrayList<>())
            .build();
    wod.getMovements()
        .add(WodMovement.builder().wod(wod).movement(squat).orderIndex(1).build());
    return wodRepository.save(wod);
  }

  private Session session(Long gymId, LocalDate day, Wod... wods) {
    Session s =
        Session.builder()
            .type(SessionType.WOD)
            .discipline(Discipline.CROSSFIT)
            .date(day)
            .endDate(day)
            .gymId(gymId)
            .authorId(ANNE)
            .build();
    int order = 0;
    for (Wod wod : wods) {
      s.getBlocks()
          .add(SessionBlock.builder().session(s).orderIndex(order).kind(order == 0 ? Kind.WOD : Kind.SKILL).wod(wod).build());
      order++;
    }
    return sessionRepository.save(s);
  }

  private long log(Wod wod, LocalDate day, double kg) throws Exception {
    String json =
        mockMvc
            .perform(
                as(post("/aldebaran/scores"))
                    .content(
                        """
                        {"date": "%s", "wodId": %d, "maxWeight": %s, "weightUnit": "KG",
                         "scaling": "RX", "timeCapped": false, "verificationRequested": false}
                        """
                            .formatted(day, wod.getId(), kg)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return objectMapper.readTree(json).get("id").asLong();
  }

  private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request) {
    return request
        .header("X-Auth-User-Id", String.valueOf(ANNE))
        .header("X-Auth-User-Role", "USER")
        .header("X-Auth-Memberships", GYM + ":ATHLETE:," + OTHER_GYM + ":ATHLETE:")
        .header("X-Internal-Secret", "test-internal-secret")
        .contentType(MediaType.APPLICATION_JSON);
  }

  private long count(String sql, Object... args) {
    return jdbcTemplate.queryForObject(sql, Long.class, args);
  }

  @Test
  void aDeletedGymTakesItsTrainingDataAlong() throws Exception {
    Movement squat =
        movementRepository.save(
            Movement.builder()
                .name("Back Squat")
                .category(Category.SQUAT)
                .equipment(new HashSet<>(Set.of(Equipment.BARBELL)))
                .techniques(new HashSet<>())
                .impliedEquipment(Equipment.BARBELL)
                .targetedMuscles(new HashSet<>())
                .build());
    LocalDate day = LocalDate.now().minusDays(3);
    Wod boxWod = oneRm(squat, "Box 1RM", GYM, false);
    Wod publicWod = oneRm(squat, "Public 1RM", null, true);
    Wod copy = oneRm(squat, "Copy 1RM", OTHER_GYM, false);
    copy.setSourceWodId(boxWod.getId());
    wodRepository.save(copy);

    long boxScore = log(boxWod, day, 140);
    long publicScore = log(publicWod, day.plusDays(1), 120);
    assertThat(recordRepository.findAll())
        .extracting(MovementRecord::getWeightKg)
        .containsExactly(140.0);

    // The box session borrows the public WOD; the public score was done in the box, in its journal
    Session boxSession = session(GYM, day.plusDays(1), publicWod, boxWod);
    SessionLog journal =
        sessionLogRepository.save(
            SessionLog.builder()
                .userId(ANNE)
                .session(boxSession)
                .gymId(GYM)
                .date(day.plusDays(1))
                .loggedBy(ANNE)
                .build());
    jdbcTemplate.update(
        "UPDATE aldebaran.scores SET gym_id = ?, session_log_id = ?, session_block_id = ? WHERE id = ?",
        GYM,
        journal.getId(),
        boxSession.getBlocks().getFirst().getId(),
        publicScore);
    // A personal session borrows the box WOD; another box's session stays
    Session personal = session(null, day, publicWod, boxWod);
    Session other = session(OTHER_GYM, day, copy);
    jdbcTemplate.update(
        "INSERT INTO aldebaran.gym_session_settings (gym_id, default_visibility) VALUES (?, 'ADVANCE')",
        GYM);
    transactionTemplate.executeWithoutResult(
        tx -> weekRepository.markStale(ANNE, day.minusDays(day.getDayOfWeek().getValue() - 1)));
    jdbcTemplate.update("UPDATE aldebaran.balance_weeks SET stale = FALSE WHERE user_id = ?", ANNE);

    // Teams formed on the public WOD: one in the box, one in another box
    jdbcTemplate.update(
        "INSERT INTO aldebaran.score_teams (wod_id, gym_id, created_by) VALUES (?, ?, ?), (?, ?, ?)",
        publicWod.getId(),
        GYM,
        ANNE,
        publicWod.getId(),
        OTHER_GYM,
        ANNE);

    transactionTemplate.executeWithoutResult(
        tx -> eventPublisher.publish(EventTypes.GYM_DELETED, new GymDeleted(GYM)));

    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> assertThat(wodRepository.findById(boxWod.getId())).isEmpty());
    assertThat(count("SELECT count(*) FROM aldebaran.scores WHERE id = ?", boxScore)).isZero();
    assertThat(
            count(
                "SELECT count(*) FROM aldebaran.scores WHERE id = ? AND gym_id IS NULL"
                    + " AND session_log_id IS NULL AND session_block_id IS NULL",
                publicScore))
        .isOne();
    assertThat(sessionRepository.findById(boxSession.getId())).isEmpty();
    assertThat(sessionLogRepository.findById(journal.getId())).isEmpty();
    // The personal session keeps its own block, loses the one borrowing the box WOD
    assertThat(count("SELECT count(*) FROM aldebaran.session_blocks WHERE session_id = ?", personal.getId()))
        .isOne();
    assertThat(sessionRepository.findById(other.getId())).isPresent();
    assertThat(
            count(
                "SELECT count(*) FROM aldebaran.wods WHERE id = ? AND source_wod_id IS NULL",
                copy.getId()))
        .isOne();
    assertThat(wodRepository.findById(publicWod.getId())).isPresent();
    // Its teams on the public WOD stay without a box; another box's team keeps its own
    assertThat(
            count(
                "SELECT count(*) FROM aldebaran.score_teams WHERE wod_id = ? AND gym_id IS NULL",
                publicWod.getId()))
        .isOne();
    assertThat(count("SELECT count(*) FROM aldebaran.score_teams WHERE gym_id = ?", OTHER_GYM))
        .isOne();
    assertThat(count("SELECT count(*) FROM aldebaran.gym_session_settings WHERE gym_id = ?", GYM))
        .isZero();
    // Records rebuilt from what is left; the athlete's weeks are rebuilt on next display
    assertThat(recordRepository.findAll())
        .extracting(MovementRecord::getWeightKg)
        .containsExactly(120.0);
    assertThat(
            count("SELECT count(*) FROM aldebaran.balance_weeks WHERE user_id = ? AND NOT stale", ANNE))
        .isZero();
  }
}
