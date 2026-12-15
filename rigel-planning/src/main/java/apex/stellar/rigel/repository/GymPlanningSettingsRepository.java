package apex.stellar.rigel.repository;

import apex.stellar.rigel.model.entities.GymPlanningSettings;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Planning settings of the boxes. */
public interface GymPlanningSettingsRepository extends JpaRepository<GymPlanningSettings, Long> {
  /**
   * Deletes the settings of a deleted gym (D315).
   *
   * @param gymId The gym.
   * @return Rows deleted.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(value = "DELETE FROM rigel.gym_planning_settings WHERE gym_id = :gymId", nativeQuery = true)
  int deleteAllOfGym(@Param("gymId") Long gymId);
}
