package apex.stellar.rigel.repository;

import apex.stellar.rigel.model.entities.Plan;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Plans of the boxes (D294). */
public interface PlanRepository extends JpaRepository<Plan, Long> {

  /**
   * @param gymId The box.
   * @return Its plans not archived, in their order.
   */
  List<Plan> findByGymIdAndArchivedAtIsNullOrderBySortOrderAscNameAsc(Long gymId);
}
