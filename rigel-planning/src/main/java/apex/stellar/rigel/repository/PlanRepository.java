package apex.stellar.rigel.repository;

import apex.stellar.rigel.model.entities.Plan;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Plans of the boxes (D294). */
public interface PlanRepository extends JpaRepository<Plan, Long> {

  /**
   * @param gymId The box.
   * @return Its plans not archived, in their order.
   */
  List<Plan> findByGymIdAndArchivedAtIsNullOrderBySortOrderAscNameAsc(Long gymId);

  /**
   * Deletes the plans (and their tracks) of a deleted gym (D315).
   *
   * @param gymId The gym.
   * @return Rows deleted.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(value = "DELETE FROM rigel.plans WHERE gym_id = :gymId", nativeQuery = true)
  int deleteAllOfGym(@Param("gymId") Long gymId);
}
