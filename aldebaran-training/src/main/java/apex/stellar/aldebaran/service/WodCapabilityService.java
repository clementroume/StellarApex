package apex.stellar.aldebaran.service;

import apex.stellar.aldebaran.dto.WodCapabilities;
import apex.stellar.aldebaran.dto.WodResponse;
import apex.stellar.aldebaran.exception.AntaresUnavailableException;
import apex.stellar.aldebaran.repository.ScoreRepository;
import apex.stellar.aldebaran.repository.WodRepository;
import apex.stellar.aldebaran.security.AldebaranUserPrincipal;
import apex.stellar.aldebaran.security.WodSecurity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes the per-user {@link WodCapabilities} attached to WOD detail responses.
 *
 * <p>Kept apart from {@link WodService#getWodDetail(Long)} on purpose: the detail is cached
 * globally, whereas capabilities depend on the requesting user and must be computed per request.
 */
@Service
@RequiredArgsConstructor
public class WodCapabilityService {

  private final WodSecurity wodSecurity;
  private final ScoreRepository scoreRepository;
  private final WodRepository wodRepository;
  private final GymFactsService gymFactsService;

  /**
   * Returns a copy of the WOD enriched with the current user's capabilities.
   *
   * @param wod The WOD detail.
   * @param principal The authenticated user.
   * @return The WOD detail with its capabilities.
   */
  @Transactional(readOnly = true)
  public WodResponse withCapabilities(WodResponse wod, AldebaranUserPrincipal principal) {
    // A session WOD is edited through its session
    boolean canModify = wod.standalone() && wodSecurity.canModify(wod, principal);
    boolean locked = scoreRepository.existsByWodId(wod.id());
    boolean canJudge = wodSecurity.canJudge(wod, principal);
    boolean canPublish = wod.standalone() && wodSecurity.canPublish(principal);
    // Linked WODs (18.2 then 18.2a): the score of the first one comes before, its link after saving
    Long followed = wod.rules() == null ? null : wod.rules().followsWodId();
    Boolean followedScored =
        followed == null ? null : scoreRepository.existsByUserIdAndWodId(principal.getId(), followed);
    Long following =
        wodRepository.findIdsFollowing(wod.id()).stream()
            .filter(id -> wodSecurity.canRead(id, principal))
            .findFirst()
            .orElse(null);
    boolean inProgram = canModify && wod.gymId() != null && isProgram(wod.gymId());
    return wod.withCapabilities(
        new WodCapabilities(
            canModify, locked, canJudge, followedScored, following, canPublish, inProgram));
  }

  /**
   * Whether a gym is a virtual program, for the editor only: when Antares cannot tell, the editor
   * offers the team and the write itself is refused (WodService.checkTeam), never the detail.
   */
  private boolean isProgram(Long gymId) {
    try {
      return gymFactsService.factsOf(gymId).programming();
    } catch (AntaresUnavailableException e) {
      return false;
    }
  }
}
