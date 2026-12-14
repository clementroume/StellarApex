package apex.stellar.rigel.repository;

import apex.stellar.rigel.model.entities.Booking;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Bookings of the classes. */
public interface BookingRepository extends JpaRepository<Booking, Long> {

  /**
   * @param slotId The class.
   * @param userId The member.
   * @return The member's booking row of the class.
   */
  Optional<Booking> findBySlotIdAndUserId(Long slotId, Long userId);

  /**
   * @param slotId The class.
   * @return Its booking rows, oldest first.
   */
  List<Booking> findBySlotIdOrderByCreatedAtAsc(Long slotId);

  /**
   * @param slotId The class.
   * @return Places taken.
   */
  @Query(
      "select count(b) from Booking b where b.slot.id = :slotId"
          + " and b.status = apex.stellar.rigel.model.enums.BookingStatus.BOOKED")
  long countBooked(@Param("slotId") Long slotId);

  /**
   * Places taken per class.
   *
   * @param slotIds The classes.
   * @return Rows {@code [slotId, count]}.
   */
  @Query(
      "select b.slot.id, count(b) from Booking b where b.slot.id in :slotIds"
          + " and b.status = apex.stellar.rigel.model.enums.BookingStatus.BOOKED group by b.slot.id")
  List<Object[]> countBookedBySlot(@Param("slotIds") Collection<Long> slotIds);

  /**
   * A member's booking rows of some classes.
   *
   * @param userId The member.
   * @param slotIds The classes.
   * @return The rows.
   */
  @Query("select b from Booking b where b.userId = :userId and b.slot.id in :slotIds")
  List<Booking> findByUserAndSlots(
      @Param("userId") Long userId, @Param("slotIds") Collection<Long> slotIds);

  /**
   * Whether a member holds a place in a scheduled class overlapping a time range (D265: refused to
   * an athlete booking for themselves).
   *
   * @param userId The member.
   * @param startsAt Start of the range.
   * @param endsAt End of the range.
   * @param exceptSlotId The class being booked.
   * @return Whether one overlaps.
   */
  @Query(
      "select count(b) > 0 from Booking b join b.slot s where b.userId = :userId"
          + " and b.status = apex.stellar.rigel.model.enums.BookingStatus.BOOKED"
          + " and s.status = apex.stellar.rigel.model.enums.SlotStatus.SCHEDULED"
          + " and s.id <> :exceptSlotId and s.startsAt < :endsAt and s.endsAt > :startsAt")
  boolean existsOverlapping(
      @Param("userId") Long userId,
      @Param("startsAt") Instant startsAt,
      @Param("endsAt") Instant endsAt,
      @Param("exceptSlotId") Long exceptSlotId);

  /**
   * A member's bookings over a period, all boxes.
   *
   * @param userId The member.
   * @param from Start (inclusive).
   * @param to End (exclusive).
   * @return The rows with their class and track.
   */
  @Query(
      "select b from Booking b join fetch b.slot s join fetch s.track where b.userId = :userId"
          + " and s.startsAt >= :from and s.startsAt < :to order by s.startsAt")
  List<Booking> findMine(
      @Param("userId") Long userId, @Param("from") Instant from, @Param("to") Instant to);

  /**
   * A member's places in the classes of a box not begun yet (membership ended).
   *
   * @param gymId The box.
   * @param userId The member.
   * @param now The current instant.
   * @return The rows.
   */
  @Query(
      "select b from Booking b join b.slot s where s.gymId = :gymId and b.userId = :userId"
          + " and b.status = apex.stellar.rigel.model.enums.BookingStatus.BOOKED"
          + " and s.startsAt > :now")
  List<Booking> findUpcomingBooked(
      @Param("gymId") Long gymId, @Param("userId") Long userId, @Param("now") Instant now);

  /**
   * Whether a member still takes part in a started class linked to a session (other than one
   * class): a journal is withdrawn only when none is left (D268).
   *
   * @param sessionId The session.
   * @param userId The member.
   * @param exceptSlotId The class they left.
   * @return Whether they still take part.
   */
  @Query(
      "select count(b) > 0 from Booking b join b.slot s where s.sessionId = :sessionId"
          + " and b.userId = :userId and s.id <> :exceptSlotId and s.startedAt is not null"
          + " and s.status = apex.stellar.rigel.model.enums.SlotStatus.SCHEDULED"
          + " and b.status = apex.stellar.rigel.model.enums.BookingStatus.BOOKED"
          + " and (b.attendance is null or b.attendance <> apex.stellar.rigel.model.enums.Attendance.ABSENT)")
  boolean isParticipantElsewhere(
      @Param("sessionId") Long sessionId,
      @Param("userId") Long userId,
      @Param("exceptSlotId") Long exceptSlotId);

  /**
   * Serializes a member's own bookings (overlap check, D265).
   *
   * @param userId The member.
   */
  @Query(
      value = "SELECT pg_advisory_xact_lock(hashtextextended('rigel.booking', :userId))",
      nativeQuery = true)
  Object lockMember(@Param("userId") Long userId);
}
