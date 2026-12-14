package apex.stellar.rigel.repository;

import apex.stellar.rigel.model.entities.GymPlanningSettings;
import org.springframework.data.jpa.repository.JpaRepository;

/** Planning settings of the boxes. */
public interface GymPlanningSettingsRepository extends JpaRepository<GymPlanningSettings, Long> {}
