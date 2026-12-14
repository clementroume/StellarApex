package apex.stellar.rigel.service;

import apex.stellar.rigel.client.AntaresClient;
import apex.stellar.rigel.exception.InvalidPlanningException;
import apex.stellar.sol.identity.GymRole;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Facts about other users Rigel cannot know from the caller's headers, confirmed by Antares (503
 * when it cannot answer, never allowed by default).
 */
@Service
@RequiredArgsConstructor
public class MemberCheckService {

  private final AntaresClient antaresClient;

  /**
   * A coach of a class must be staff of the box (Owner or Coach).
   *
   * @param gymId The box.
   * @param coachId The coach, or null (no check).
   */
  public void requireCoach(Long gymId, Long coachId) {
    if (coachId == null) {
      return;
    }
    GymRole role = antaresClient.memberRole(gymId, coachId);
    if (role == null || role == GymRole.ATHLETE) {
      throw new InvalidPlanningException("error.slot.coach.invalid");
    }
  }

  /**
   * A member staff add to a class must be a usable member of the box.
   *
   * @param gymId The box.
   * @param userId The member.
   */
  public void requireMember(Long gymId, Long userId) {
    if (antaresClient.memberRole(gymId, userId) == null) {
      throw new InvalidPlanningException("error.booking.member.invalid");
    }
  }

  /**
   * Whether a member is staff of the box (any role but athlete), asked to Antares.
   *
   * @param gymId The box.
   * @param userId The member.
   * @return Whether they are staff.
   */
  public boolean isStaff(Long gymId, Long userId) {
    GymRole role = antaresClient.memberRole(gymId, userId);
    return role != null && role != GymRole.ATHLETE;
  }
}
