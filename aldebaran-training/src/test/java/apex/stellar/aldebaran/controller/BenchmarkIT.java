package apex.stellar.aldebaran.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import apex.stellar.aldebaran.config.BaseIntegrationTest;
import apex.stellar.aldebaran.model.entities.Movement;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.enums.Category;
import apex.stellar.aldebaran.model.enums.Unit;
import apex.stellar.aldebaran.repository.MovementRepository;
import apex.stellar.aldebaran.repository.WodRepository;
import apex.stellar.aldebaran.service.BenchmarkService;
import java.util.ArrayList;
import java.util.HashSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** A WOD that reads as a public one (A12, D320): « C'est Fran ». */
class BenchmarkIT extends BaseIntegrationTest {

  private static final long ANNE = 500L;
  private static final long BOB = 501L;

  @Autowired private MovementRepository movementRepository;
  @Autowired private WodRepository wodRepository;
  @Autowired private BenchmarkService benchmarkService;

  private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, long id) {
    return request
        .header("X-Auth-User-Id", String.valueOf(id))
        .header("X-Auth-User-Role", "USER")
        .header("X-Auth-Memberships", "")
        .header("X-Internal-Secret", "test-internal-secret");
  }

  private Movement movement(String name) {
    return movementRepository.save(
        Movement.builder()
            .name(name)
            .category(Category.SQUAT)
            .equipment(new HashSet<>())
            .techniques(new HashSet<>())
            .targetedMuscles(new HashSet<>())
            .build());
  }

  private Wod fran(String title, boolean pub, double men, Unit unit, Movement thruster, Movement pullUp) {
    Wod wod =
        Wod.builder()
            .title(title)
            .wodType(WodType.FOR_TIME)
            .structure(WodStructure.SCHEME)
            .scoreType(ScoreType.TIME)
            .repScheme("21-15-9")
            .isPublic(pub)
            .authorId(pub ? 1L : ANNE)
            .movements(new ArrayList<>())
            .build();
    WodMovement t =
        WodMovement.builder().wod(wod).orderIndex(1).movement(thruster).weight(men).weightUnit(unit).build();
    WodMovement p = WodMovement.builder().wod(wod).orderIndex(2).movement(pullUp).build();
    wod.getMovements().add(t);
    wod.getMovements().add(p);
    return wodRepository.save(wod);
  }

  @Test
  @DisplayName("A personal Fran in kg reads as the public Fran in lb; others, and the public one, read as none")
  void recognized() throws Exception {
    Movement thruster = movement("Thruster bench");
    Movement pullUp = movement("Pull-up bench");
    Wod catalog = fran("Fran", true, 95, Unit.LBS, thruster, pullUp);
    Wod mine = fran("Mon Fran", false, 40, Unit.KG, thruster, pullUp);
    Wod heavy = fran("Heavy", false, 60, Unit.KG, thruster, pullUp);
    benchmarkService.invalidateAfterCommit(); // saved through the repository, outside WodService

    mockMvc
        .perform(as(get("/aldebaran/wods/" + mine.getId() + "/benchmark"), ANNE))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(catalog.getId()))
        .andExpect(jsonPath("$.title").value("Fran"));
    mockMvc
        .perform(as(get("/aldebaran/wods/" + heavy.getId() + "/benchmark"), ANNE))
        .andExpect(status().isNoContent());
    mockMvc
        .perform(as(get("/aldebaran/wods/" + catalog.getId() + "/benchmark"), ANNE))
        .andExpect(status().isNoContent());
    mockMvc
        .perform(as(get("/aldebaran/wods/999999/benchmark"), ANNE))
        .andExpect(status().isNotFound());
    // Someone who cannot read the WOD learns nothing of it
    mockMvc
        .perform(as(get("/aldebaran/wods/" + mine.getId() + "/benchmark"), BOB))
        .andExpect(status().isForbidden());
  }
}
