package apex.stellar.rigel.repository;

import apex.stellar.rigel.model.entities.Track;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Tracks of the boxes. */
public interface TrackRepository extends JpaRepository<Track, Long> {

  /**
   * @param gymId The box.
   * @return Its tracks not archived, in display order.
   */
  List<Track> findByGymIdAndArchivedAtIsNullOrderBySortOrderAscNameAsc(Long gymId);

  /**
   * Deletes the tracks of a deleted gym (D315).
   *
   * @param gymId The gym.
   * @return Rows deleted.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(value = "DELETE FROM rigel.tracks WHERE gym_id = :gymId", nativeQuery = true)
  int deleteAllOfGym(@Param("gymId") Long gymId);
}
