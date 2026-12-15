package apex.stellar.aldebaran.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import apex.stellar.aldebaran.config.BaseIntegrationTest;
import apex.stellar.aldebaran.model.entities.ComponentTechnique;
import apex.stellar.aldebaran.model.entities.Movement;
import apex.stellar.aldebaran.model.entities.MovementComponent;
import apex.stellar.aldebaran.model.entities.MovementRecord;
import apex.stellar.aldebaran.model.entities.PerSet;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.enums.Category;
import apex.stellar.aldebaran.model.enums.Equipment;
import apex.stellar.aldebaran.repository.MovementRecordRepository;
import apex.stellar.aldebaran.repository.MovementRepository;
import apex.stellar.aldebaran.repository.WodRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Admin maintenance of the catalog (lot Restes): validated exclusions of the balance control
 * (D316), records rebuilt when what feeds them changes, technique of a chain's component counted
 * as used (D318).
 */
class CatalogMaintenanceIT extends BaseIntegrationTest {

  private static final long ANNE = 500L;
  private static final long ADMIN = 1L;

  @Autowired private MovementRepository movementRepository;
  @Autowired private WodRepository wodRepository;
  @Autowired private MovementRecordRepository recordRepository;
  @Autowired private JdbcTemplate jdbcTemplate;

  private static MockHttpServletRequestBuilder as(
      MockHttpServletRequestBuilder request, long userId, String role) {
    return request
        .header("X-Auth-User-Id", String.valueOf(userId))
        .header("X-Auth-User-Role", role)
        .header("X-Auth-Memberships", "")
        .header("X-Internal-Secret", "test-internal-secret")
        .contentType(MediaType.APPLICATION_JSON);
  }

  private Movement movement(String name, Set<Equipment> equipment) {
    return movementRepository.save(
        Movement.builder()
            .name(name)
            .category(Category.SQUAT)
            .equipment(new HashSet<>(equipment))
            .techniques(new HashSet<>())
            .targetedMuscles(new HashSet<>())
            .build());
  }

  private Wod publicWod(String title, WodMovement line) {
    Wod wod =
        Wod.builder()
            .title(title)
            .wodType(WodType.FOR_LOAD)
            .structure(WodStructure.MAX)
            .scoreType(ScoreType.WEIGHT)
            .repMax(1)
            .isPublic(true)
            .movements(new ArrayList<>())
            .build();
    line.setWod(wod);
    line.setOrderIndex(1);
    wod.getMovements().add(line);
    return wodRepository.save(wod);
  }

  @Test
  @DisplayName("An admin validates an uncounted line with a note, then withdraws it; athletes cannot")
  void exclusionPutThenWithdrawn() throws Exception {
    Movement squat = movement("Exclusion Squat", Set.of());
    squat.setPerSet(new PerSet(10, null, 60, null));
    movementRepository.save(squat);
    Wod wod =
        Wod.builder()
            .title("Exclusion For Time")
            .wodType(WodType.FOR_TIME)
            .structure(WodStructure.SINGLE)
            .scoreType(ScoreType.TIME)
            .isPublic(true)
            .movements(new ArrayList<>())
            .build();
    wod.getMovements()
        .add(WodMovement.builder().wod(wod).movement(squat).orderIndex(1).repsScheme("20 each side").build());
    wod = wodRepository.save(wod);
    long lineId = wod.getMovements().getFirst().getId();
    String path = "/aldebaran/balance/uncounted-lines/" + lineId + "/exclusion";
    String body = "{\"note\": \"Jerks of a shuttle: counted by the complex\"}";

    mockMvc.perform(as(put(path), ANNE, "USER").content(body)).andExpect(status().isForbidden());
    mockMvc
        .perform(as(put(path), ADMIN, "ADMIN").content("{\"note\": \" \"}"))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(
            as(put("/aldebaran/balance/uncounted-lines/999999/exclusion"), ADMIN, "ADMIN")
                .content(body))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(as(put(path), ADMIN, "ADMIN").content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.note").value("Jerks of a shuttle: counted by the complex"));

    mockMvc
        .perform(as(get("/aldebaran/balance/uncounted-lines"), ADMIN, "ADMIN"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].wodMovementId").value(lineId))
        .andExpect(jsonPath("$[0].exclusion.note").value("Jerks of a shuttle: counted by the complex"))
        .andExpect(jsonPath("$[0].exclusion.at").exists());

    // Validated for another text (the line was rewritten in place): back to the lines to check
    jdbcTemplate.update(
        "UPDATE aldebaran.balance_line_exclusions SET reps_scheme = 'old text' WHERE wod_movement_id = ?",
        lineId);
    mockMvc
        .perform(as(get("/aldebaran/balance/uncounted-lines"), ADMIN, "ADMIN"))
        .andExpect(jsonPath("$[0].exclusion").value(nullValue()));
    mockMvc.perform(as(put(path), ADMIN, "ADMIN").content(body)).andExpect(status().isOk());

    mockMvc.perform(as(delete(path), ANNE, "USER")).andExpect(status().isForbidden());
    mockMvc.perform(as(delete(path), ADMIN, "ADMIN")).andExpect(status().isNoContent());
    mockMvc
        .perform(as(get("/aldebaran/balance/uncounted-lines"), ADMIN, "ADMIN"))
        .andExpect(jsonPath("$[0].exclusion").value(nullValue()));
    // A line that counts has nothing to exclude
    jdbcTemplate.update("UPDATE aldebaran.wod_movements SET reps_scheme = '20' WHERE id = ?", lineId);
    mockMvc.perform(as(put(path), ADMIN, "ADMIN").content(body)).andExpect(status().isConflict());
    jdbcTemplate.update(
        "UPDATE aldebaran.wod_movements SET reps_scheme = '20 each side' WHERE id = ?", lineId);
    // The exclusion goes with its line
    mockMvc.perform(as(put(path), ADMIN, "ADMIN").content(body)).andExpect(status().isOk());
    wodRepository.deleteById(wod.getId());
    assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM aldebaran.balance_line_exclusions", Long.class))
        .isZero();
  }

  @Test
  @DisplayName("The admin recompute rebuilds the records when the catalog changed what feeds them")
  void recomputeRebuildsRecords() throws Exception {
    Movement squat = movement("Recompute Squat", Set.of(Equipment.BARBELL));
    Wod wod =
        publicWod(
            "Recompute 1RM",
            WodMovement.builder()
                .movement(squat)
                .equipment(new HashSet<>(Set.of(Equipment.BARBELL.name())))
                .build());
    mockMvc
        .perform(
            as(post("/aldebaran/scores"), ANNE, "USER")
                .content(
                    """
                    {"date": "%s", "wodId": %d, "maxWeight": 100, "weightUnit": "KG",
                     "scaling": "RX", "timeCapped": false, "verificationRequested": false}
                    """
                        .formatted(LocalDate.now().minusDays(1), wod.getId())))
        .andExpect(status().isCreated());
    assertThat(recordRepository.findAll()).extracting(MovementRecord::getVariantKey).containsExactly("BARBELL;");

    // A catalog migration makes the bar implied, without going through the service
    jdbcTemplate.update(
        "UPDATE aldebaran.movements SET implied_equipment = 'BARBELL' WHERE id = ?", squat.getId());
    mockMvc.perform(as(post("/aldebaran/balance/recompute"), ADMIN, "ADMIN")).andExpect(status().isNoContent());

    assertThat(recordRepository.findAll())
        .extracting(MovementRecord::getVariantKey, MovementRecord::getWeightKg)
        .containsExactly(org.assertj.core.groups.Tuple.tuple("", 100.0));
  }

  @Test
  @DisplayName("A technique used on a chain's component counts as used by the component")
  void componentTechniqueCounted() {
    Movement clean = movement("Component Clean", Set.of(Equipment.BARBELL));
    Movement jerk = movement("Component Jerk", Set.of(Equipment.BARBELL));
    Movement chain = movement("Component Clean and Jerk", Set.of(Equipment.BARBELL));
    chain.getComponents()
        .add(MovementComponent.builder().chain(chain).componentOrder(1).component(clean).build());
    chain.getComponents()
        .add(MovementComponent.builder().chain(chain).componentOrder(2).component(jerk).build());
    movementRepository.save(chain);
    WodMovement line = WodMovement.builder().movement(chain).build();
    line.getComponentTechniques().add(new ComponentTechnique(1, "POWER"));
    publicWod("Component WOD", line);

    assertThat(wodRepository.countByComponentTechnique(clean.getId(), "POWER")).isOne();
    assertThat(wodRepository.countByComponentTechnique(jerk.getId(), "POWER")).isZero();
    assertThat(movementRepository.findChainIdsContaining(clean.getId())).containsExactly(chain.getId());
  }
}
