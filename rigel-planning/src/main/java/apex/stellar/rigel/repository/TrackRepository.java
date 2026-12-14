package apex.stellar.rigel.repository;

import apex.stellar.rigel.model.entities.Track;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Tracks of the boxes. */
public interface TrackRepository extends JpaRepository<Track, Long> {

  /**
   * @param gymId The box.
   * @return Its tracks not archived, in display order.
   */
  List<Track> findByGymIdAndArchivedAtIsNullOrderBySortOrderAscNameAsc(Long gymId);
}
