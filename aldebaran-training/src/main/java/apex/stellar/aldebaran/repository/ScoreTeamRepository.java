package apex.stellar.aldebaran.repository;

import apex.stellar.aldebaran.model.entities.ScoreTeam;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Teams of team WOD scores. */
public interface ScoreTeamRepository extends JpaRepository<ScoreTeam, Long> {

  /**
   * Teams formed in a deleted gym on a surviving WOD (public, personal) are kept without a gym,
   * like their members' scores (D315).
   *
   * @param gymId The gym.
   * @return Teams changed.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value = "UPDATE aldebaran.score_teams SET gym_id = NULL WHERE gym_id = :gymId",
      nativeQuery = true)
  int clearGym(@Param("gymId") Long gymId);
}
