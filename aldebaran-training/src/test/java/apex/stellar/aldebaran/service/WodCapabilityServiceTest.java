package apex.stellar.aldebaran.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import apex.stellar.aldebaran.client.AntaresClient.GymFacts;
import apex.stellar.aldebaran.dto.WodCapabilities;
import apex.stellar.aldebaran.dto.WodResponse;
import apex.stellar.aldebaran.dto.WodRulesDto;
import apex.stellar.aldebaran.exception.AntaresUnavailableException;
import apex.stellar.aldebaran.repository.ScoreRepository;
import apex.stellar.aldebaran.repository.WodRepository;
import apex.stellar.aldebaran.security.AldebaranUserPrincipal;
import apex.stellar.aldebaran.security.SecurityService;
import apex.stellar.aldebaran.security.SessionSecurity;
import apex.stellar.aldebaran.security.WodSecurity;
import apex.stellar.sol.identity.GymAccess;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WodCapabilityServiceTest {

  @Mock private WodService wodService;
  @Mock private ScoreRepository scoreRepository;
  @Mock private WodRepository wodRepository;
  @Mock private GymFactsService gymFactsService;

  private WodCapabilityService capabilityService;

  @BeforeEach
  void setUp() {
    // Real security rules (no mocks) to test the end-to-end capability computation
    WodSecurity wodSecurity = new WodSecurity(new SecurityService(), wodService, mock(SessionSecurity.class));
    capabilityService =
        new WodCapabilityService(wodSecurity, scoreRepository, wodRepository, gymFactsService);
    lenient().when(gymFactsService.factsOf(any())).thenReturn(new GymFacts(false, "Europe/Paris"));
  }

  private static WodResponse gymWod(Long gymId) {
    return new WodResponse(
        10L, "Fran", null, null, null, 50L, gymId, false, false, null, true,
        null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
        null, null, null, Set.of(), List.of(), null, null, null, null, null, null);
  }

  private static AldebaranUserPrincipal member(String gymRole, List<String> permissions) {
    return AldebaranUserPrincipal.builder()
        .id(7L)
        .platformRole("USER")
        .memberships(Map.of(101L, new GymAccess(gymRole, Set.copyOf(permissions))))
        .build();
  }

  @Test
  @DisplayName("Owner (all permissions) can modify a gym WOD")
  void owner_CanModify() {
    when(scoreRepository.existsByWodId(10L)).thenReturn(false);

    WodCapabilities caps =
        capabilityService
            .withCapabilities(
                gymWod(101L), member("OWNER", List.of("WOD_WRITE", "SCORE_VERIFY")))
            .capabilities();

    assertTrue(caps.canModify());
    assertFalse(caps.locked());
  }

  @Test
  @DisplayName("A program's WOD says so to whoever edits it (no team), even when Antares is down")
  void inProgram_ForEditorsOnly() {
    when(gymFactsService.factsOf(101L)).thenReturn(new GymFacts(true, "Europe/Paris"));
    AldebaranUserPrincipal programmer = member("PROGRAMMER", List.of("WOD_WRITE"));
    assertTrue(capabilityService.withCapabilities(gymWod(101L), programmer).capabilities().inProgram());
    assertFalse(
        capabilityService
            .withCapabilities(gymWod(101L), member("ATHLETE", List.of()))
            .capabilities()
            .inProgram());

    when(gymFactsService.factsOf(101L)).thenThrow(new AntaresUnavailableException("down", null));
    assertFalse(capabilityService.withCapabilities(gymWod(101L), programmer).capabilities().inProgram());
  }

  @Test
  @DisplayName("Coach without WOD_WRITE cannot modify a gym WOD")
  void coachWithoutPermission_CannotModify() {
    when(scoreRepository.existsByWodId(10L)).thenReturn(false);

    WodCapabilities caps =
        capabilityService
            .withCapabilities(gymWod(101L), member("COACH", List.of("SCORE_VERIFY")))
            .capabilities();

    assertFalse(caps.canModify());
  }

  @Test
  @DisplayName("WOD with scores is reported as locked")
  void wodWithScores_IsLocked() {
    when(scoreRepository.existsByWodId(10L)).thenReturn(true);

    WodCapabilities caps =
        capabilityService
            .withCapabilities(gymWod(101L), member("OWNER", List.of("WOD_WRITE")))
            .capabilities();

    assertTrue(caps.canModify());
    assertTrue(caps.locked());
  }

  @Test
  @DisplayName("Coach with WOD_WRITE in gym A cannot modify a WOD of gym B where they lack it")
  void coachPermissionIsPerGym() {
    when(scoreRepository.existsByWodId(10L)).thenReturn(false);
    AldebaranUserPrincipal coach =
        AldebaranUserPrincipal.builder()
            .id(7L)
            .platformRole("USER")
            .memberships(
                Map.of(
                    101L, new GymAccess("COACH", Set.of("WOD_WRITE")),
                    202L, new GymAccess("ATHLETE", Set.of())))
            .build();

    assertTrue(capabilityService.withCapabilities(gymWod(101L), coach).capabilities().canModify());
    assertFalse(
        capabilityService.withCapabilities(gymWod(202L), coach).capabilities().canModify());
  }

  @Test
  @DisplayName("canPublish: platform admin only, whatever the gym rights")
  void canPublish_AdminOnly() {
    when(scoreRepository.existsByWodId(10L)).thenReturn(false);
    AldebaranUserPrincipal admin =
        AldebaranUserPrincipal.builder().id(1L).platformRole("ADMIN").memberships(Map.of()).build();

    assertTrue(capabilityService.withCapabilities(gymWod(101L), admin).capabilities().canPublish());
    assertFalse(
        capabilityService
            .withCapabilities(gymWod(101L), member("OWNER", List.of("WOD_WRITE")))
            .capabilities()
            .canPublish());
  }

  @Test
  @DisplayName("canJudge: SCORE_VERIFY in the gym of a competition WOD only")
  void canJudge_CompetitionStaffOnly() {
    when(scoreRepository.existsByWodId(10L)).thenReturn(false);
    WodResponse regular = gymWod(101L);
    WodResponse competition =
        new WodResponse(
            10L, "26.1", null, null, null, 50L, 101L, false, true, 7L, true, null, null, null, null, null,
            null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, Set.of(),
            List.of(), null, null, null, null, null, null);

    assertTrue(
        capabilityService
            .withCapabilities(competition, member("COACH", List.of("SCORE_VERIFY")))
            .capabilities()
            .canJudge());
    assertFalse(
        capabilityService
            .withCapabilities(competition, member("ATHLETE", List.of()))
            .capabilities()
            .canJudge());
    assertFalse(
        capabilityService
            .withCapabilities(regular, member("COACH", List.of("SCORE_VERIFY")))
            .capabilities()
            .canJudge());
  }

  @Test
  @DisplayName("Linked WODs: the WOD followed must be scored first, the WOD following it is offered")
  void linkedWods() {
    when(scoreRepository.existsByWodId(10L)).thenReturn(false);
    WodRulesDto rules = mock(WodRulesDto.class);
    when(rules.followsWodId()).thenReturn(9L);
    WodResponse wod = gymWod(101L);
    WodResponse following =
        new WodResponse(
            10L, "18.2a", null, null, null, 50L, 101L, false, false, null, true,
            null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
            null, null, null, Set.of(), List.of(), null, null, null, rules, null, null);
    when(scoreRepository.existsByUserIdAndWodId(7L, 9L)).thenReturn(true);
    when(wodRepository.findIdsFollowing(10L)).thenReturn(List.of(11L, 12L));
    when(wodService.getWodDetail(11L)).thenReturn(gymWod(202L));
    when(wodService.getWodDetail(12L)).thenReturn(gymWod(101L));
    AldebaranUserPrincipal athlete = member("ATHLETE", List.of());

    WodCapabilities linked = capabilityService.withCapabilities(following, athlete).capabilities();
    WodCapabilities plain = capabilityService.withCapabilities(wod, athlete).capabilities();

    assertTrue(linked.followedScored());
    assertNull(plain.followedScored());
    // 11 is a WOD of another gym: the first readable one is offered
    assertEquals(12L, plain.followingWodId());
  }
}
