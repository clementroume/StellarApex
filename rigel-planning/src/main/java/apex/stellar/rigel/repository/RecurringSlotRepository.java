package apex.stellar.rigel.repository;

import apex.stellar.rigel.model.entities.RecurringSlot;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The recurring weeks of the boxes. */
public interface RecurringSlotRepository extends JpaRepository<RecurringSlot, Long> {

  /**
   * Rows of a box still valid on or after a day.
   *
   * @param gymId The box.
   * @param from The day.
   * @return The rows, by day of week and start time.
   */
  @Query(
      "select r from RecurringSlot r join fetch r.track"
          + " where r.gymId = :gymId and (r.validUntil is null or r.validUntil >= :from)"
          + " order by r.dayOfWeek, r.startTime, r.validFrom")
  List<RecurringSlot> findValidFrom(@Param("gymId") Long gymId, @Param("from") LocalDate from);

  /**
   * Boxes with a recurring week still valid on or after a day (daily generation).
   *
   * @param from The day.
   * @return The box ids.
   */
  @Query(
      "select distinct r.gymId from RecurringSlot r"
          + " where r.validUntil is null or r.validUntil >= :from")
  List<Long> findGymIdsValidFrom(@Param("from") LocalDate from);

  /**
   * @param trackId A track.
   * @param from A day.
   * @return Whether the track still has recurring classes on or after that day.
   */
  @Query(
      "select count(r) > 0 from RecurringSlot r"
          + " where r.track.id = :trackId and (r.validUntil is null or r.validUntil >= :from)")
  boolean existsValidForTrack(@Param("trackId") Long trackId, @Param("from") LocalDate from);

  /**
   * Rows of a box coached by a user (membership ended: the coach is removed).
   *
   * @param gymId The box.
   * @param coachId The user.
   * @return The rows.
   */
  List<RecurringSlot> findByGymIdAndCoachId(Long gymId, Long coachId);

  /**
   * Deletes the recurring week of a deleted gym (D315).
   *
   * @param gymId The gym.
   * @return Rows deleted.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(value = "DELETE FROM rigel.recurring_slots WHERE gym_id = :gymId", nativeQuery = true)
  int deleteAllOfGym(@Param("gymId") Long gymId);
}
