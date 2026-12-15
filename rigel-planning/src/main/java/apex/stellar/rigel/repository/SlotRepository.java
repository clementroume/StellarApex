package apex.stellar.rigel.repository;

import apex.stellar.rigel.model.entities.Slot;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Dated classes. */
public interface SlotRepository extends JpaRepository<Slot, Long> {

  /**
   * A class locked for the rest of the transaction: bookings of one class are serialized, so the
   * capacity holds under concurrent requests (D280).
   *
   * @param id The class.
   * @return The class.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from Slot s join fetch s.track where s.id = :id")
  Optional<Slot> findByIdForUpdate(@Param("id") Long id);

  /**
   * Classes of a box over local days, in time order.
   *
   * @param gymId The box.
   * @param from First day.
   * @param to Last day.
   * @return The classes with their track.
   */
  @Query(
      "select s from Slot s join fetch s.track"
          + " where s.gymId = :gymId and s.localDate between :from and :to"
          + " order by s.startsAt, s.track.sortOrder, s.id")
  List<Slot> findByGymBetween(
      @Param("gymId") Long gymId, @Param("from") LocalDate from, @Param("to") LocalDate to);

  /**
   * Local days that already have their occurrence of a recurring row.
   *
   * @param recurringSlotId The row.
   * @param from First day.
   * @param to Last day.
   * @return The days.
   */
  @Query(
      "select s.localDate from Slot s where s.recurringSlot.id = :recurringSlotId"
          + " and s.localDate between :from and :to")
  List<LocalDate> findDatesOfRecurring(
      @Param("recurringSlotId") Long recurringSlotId,
      @Param("from") LocalDate from,
      @Param("to") LocalDate to);

  /**
   * Classes of a recurring row not begun yet, from a day.
   *
   * @param recurringSlotId The row.
   * @param from First day.
   * @param now The current instant.
   * @return The classes.
   */
  @Query(
      "select s from Slot s where s.recurringSlot.id = :recurringSlotId and s.localDate >= :from"
          + " and s.startsAt > :now and s.status = apex.stellar.rigel.model.enums.SlotStatus.SCHEDULED")
  List<Slot> findUpcomingOfRecurring(
      @Param("recurringSlotId") Long recurringSlotId,
      @Param("from") LocalDate from,
      @Param("now") Instant now);

  /**
   * Classes linked to a session.
   *
   * @param sessionId The Aldebaran session.
   * @return The classes.
   */
  List<Slot> findBySessionId(Long sessionId);

  /**
   * End of the last scheduled class linked to a session.
   *
   * @param sessionId The session.
   * @return The instant, or null without classes.
   */
  @Query(
      "select max(s.endsAt) from Slot s where s.sessionId = :sessionId"
          + " and s.status = apex.stellar.rigel.model.enums.SlotStatus.SCHEDULED")
  Instant findLastEndOfSession(@Param("sessionId") Long sessionId);

  /**
   * Classes of a box with a track of given ids, on local days (automatic link candidates).
   *
   * @param gymId The box.
   * @param from First day.
   * @param to Last day.
   * @return The classes with their track.
   */
  @Query(
      "select s from Slot s join fetch s.track where s.gymId = :gymId"
          + " and s.localDate between :from and :to")
  List<Slot> findForLinking(
      @Param("gymId") Long gymId, @Param("from") LocalDate from, @Param("to") LocalDate to);

  /**
   * Classes of a track not begun yet (its type or discipline changed).
   *
   * @param trackId The track.
   * @param now The current instant.
   * @return The classes.
   */
  @Query("select s from Slot s join fetch s.track where s.track.id = :trackId and s.startsAt > :now")
  List<Slot> findUpcomingOfTrack(@Param("trackId") Long trackId, @Param("now") Instant now);

  /**
   * Classes to open (D266): scheduled, begun, not opened yet (the task runs on one instance at a
   * time).
   *
   * @param now The current instant.
   * @return The classes.
   */
  @Query(
      "select s from Slot s where s.status = apex.stellar.rigel.model.enums.SlotStatus.SCHEDULED"
          + " and s.startedAt is null and s.startsAt <= :now order by s.startsAt")
  List<Slot> findToOpen(@Param("now") Instant now, org.springframework.data.domain.Limit limit);

  /**
   * Classes of a box not begun yet (time zone change, membership ended).
   *
   * @param gymId The box.
   * @param now The current instant.
   * @return The classes.
   */
  @Query("select s from Slot s where s.gymId = :gymId and s.startsAt > :now")
  List<Slot> findUpcomingOfGym(@Param("gymId") Long gymId, @Param("now") Instant now);

  /**
   * Classes of the given ids, with their track.
   *
   * @param ids The ids.
   * @return The classes.
   */
  @Query("select s from Slot s join fetch s.track where s.id in :ids")
  List<Slot> findAllWithTrack(@Param("ids") Collection<Long> ids);

  /**
   * Detaches the classes of a deleted recurring row (they become one-offs).
   *
   * @param recurringSlotId The row.
   * @return Rows updated.
   */
  @Modifying
  @Query("update Slot s set s.recurringSlot = null where s.recurringSlot.id = :recurringSlotId")
  int detachFromRecurring(@Param("recurringSlotId") Long recurringSlotId);

  /**
   * Serializes the generation of a box's classes (daily task and recurring-week writes, D262).
   *
   * @param gymId The box.
   */
  @Query(
      value = "SELECT pg_advisory_xact_lock(hashtextextended('rigel.generate', :gymId))",
      nativeQuery = true)
  Object lockGeneration(@Param("gymId") Long gymId);

  /**
   * One instance at a time for a scheduled task (D280).
   *
   * @param task The task name.
   * @return Whether this transaction got the lock.
   */
  @Query(
      value = "SELECT pg_try_advisory_xact_lock(hashtextextended(:task, 0))",
      nativeQuery = true)
  boolean tryLockTask(@Param("task") String task);

  /**
   * Classes not begun whose freed place still waits for a promotion pass (D311).
   *
   * @param now The current instant.
   * @return Their ids.
   */
  @Query(
      "select s.id from Slot s where s.promotionDueAt is not null"
          + " and s.status = apex.stellar.rigel.model.enums.SlotStatus.SCHEDULED and s.startsAt > :now")
  List<Long> findIdsWithPromotionDue(@Param("now") Instant now);

  /**
   * Ends the priority of the waitlist after a complete promotion pass (D311), unless a place freed
   * again after that pass began.
   *
   * @param slotId The class.
   * @param passStart When the pass began.
   * @return Rows changed.
   */
  @Modifying
  @Query(
      "update Slot s set s.promotionDueAt = null"
          + " where s.id = :slotId and s.promotionDueAt <= :passStart")
  int clearPromotionDue(@Param("slotId") Long slotId, @Param("passStart") Instant passStart);

  /**
   * Deletes the classes (and their bookings) of a deleted gym (D315).
   *
   * @param gymId The gym.
   * @return Rows deleted.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(value = "DELETE FROM rigel.slots WHERE gym_id = :gymId", nativeQuery = true)
  int deleteAllOfGym(@Param("gymId") Long gymId);
}
