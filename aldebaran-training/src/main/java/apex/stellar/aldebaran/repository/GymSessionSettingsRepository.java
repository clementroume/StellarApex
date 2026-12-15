package apex.stellar.aldebaran.repository;

import apex.stellar.aldebaran.model.entities.GymSessionSettings;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Repository of the gyms' session settings. */
@Repository
public interface GymSessionSettingsRepository extends JpaRepository<GymSessionSettings, Long> {

  /**
   * Deletes a deleted gym's session settings (D315).
   *
   * @param gymId The gym.
   * @return Rows deleted.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(value = "DELETE FROM aldebaran.gym_session_settings WHERE gym_id = :gymId", nativeQuery = true)
  int deleteAllOfGym(@Param("gymId") Long gymId);
}
