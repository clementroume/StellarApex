package apex.stellar.rigel.repository;

import apex.stellar.rigel.model.entities.Booking;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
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
   * Rows a deletion of the class would lose: places, waits and late cancellations (missed classes,
   * D293).
   *
   * @param slotId The class.
   * @return Their count.
   */
  @Query(
      "select count(b) from Booking b where b.slot.id = :slotId and (b.lateCancel = true"
          + " or b.status in (apex.stellar.rigel.model.enums.BookingStatus.BOOKED,"
          + " apex.stellar.rigel.model.enums.BookingStatus.WAITLISTED))")
  long countKept(@Param("slotId") Long slotId);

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
   * A member's places and waitlist entries in the classes of a box not begun yet (membership
   * ended).
   *
   * @param gymId The box.
   * @param userId The member.
   * @param now The current instant.
   * @return The rows.
   */
  @Query(
      "select b from Booking b join b.slot s where s.gymId = :gymId and b.userId = :userId"
          + " and b.status in (apex.stellar.rigel.model.enums.BookingStatus.BOOKED,"
          + " apex.stellar.rigel.model.enums.BookingStatus.WAITLISTED)"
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
   * @param id A booking row.
   * @return Its member, read without loading the row (taken again once the member is locked).
   */
  @Query("select b.userId from Booking b where b.id = :id")
  Optional<Long> findUserIdById(@Param("id") Long id);

  /**
   * Members waiting per class (D292).
   *
   * @param slotIds The classes.
   * @return Rows {@code [slotId, count]}.
   */
  @Query(
      "select b.slot.id, count(b) from Booking b where b.slot.id in :slotIds"
          + " and b.status = apex.stellar.rigel.model.enums.BookingStatus.WAITLISTED group by b.slot.id")
  List<Object[]> countWaitlistedBySlot(@Param("slotIds") Collection<Long> slotIds);

  /**
   * The waitlist of a class, in its order (D292).
   *
   * @param slotId The class.
   * @return The rows waiting, first first.
   */
  @Query(
      "select b from Booking b where b.slot.id = :slotId"
          + " and b.status = apex.stellar.rigel.model.enums.BookingStatus.WAITLISTED order by b.waitlistedAt, b.id")
  List<Booking> findWaitlist(@Param("slotId") Long slotId);

  /**
   * Members waiting before one (their position is this plus one).
   *
   * @param slotId The class.
   * @param waitlistedAt When the member joined.
   * @param id The member's row.
   * @return Rows ahead.
   */
  @Query(
      "select count(b) from Booking b where b.slot.id = :slotId"
          + " and b.status = apex.stellar.rigel.model.enums.BookingStatus.WAITLISTED"
          + " and (b.waitlistedAt < :waitlistedAt or (b.waitlistedAt = :waitlistedAt and b.id < :id))")
  long countAhead(
      @Param("slotId") Long slotId,
      @Param("waitlistedAt") Instant waitlistedAt,
      @Param("id") Long id);

  /**
   * A member's waitlist entries in other scheduled classes overlapping a time range: withdrawn when
   * they get a place (D292).
   *
   * @param userId The member.
   * @param startsAt Start of the range.
   * @param endsAt End of the range.
   * @param exceptSlotId The class they got.
   * @return The rows.
   */
  @Query(
      "select b from Booking b join b.slot s where b.userId = :userId"
          + " and b.status = apex.stellar.rigel.model.enums.BookingStatus.WAITLISTED"
          + " and s.id <> :exceptSlotId and s.startsAt < :endsAt and s.endsAt > :startsAt")
  List<Booking> findWaitlistedOverlapping(
      @Param("userId") Long userId,
      @Param("startsAt") Instant startsAt,
      @Param("endsAt") Instant endsAt,
      @Param("exceptSlotId") Long exceptSlotId);

  /**
   * Classes not begun with members waiting (catch-up of the promotion, D292).
   *
   * @param now The current instant.
   * @return Their ids.
   */
  @Query(
      "select distinct s.id from Booking b join b.slot s where b.status = apex.stellar.rigel.model.enums.BookingStatus.WAITLISTED"
          + " and s.status = apex.stellar.rigel.model.enums.SlotStatus.SCHEDULED and s.startsAt > :now")
  List<Long> findSlotIdsWithWaitlist(@Param("now") Instant now);

  /**
   * Closes the waitlist of a class that began: nobody waiting got a place.
   *
   * @param slotId The class.
   * @param now The current instant.
   * @return Rows closed.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = false)
  @Query(
      "update Booking b set b.status = apex.stellar.rigel.model.enums.BookingStatus.EXPIRED, b.updatedAt = :now, b.version = b.version + 1"
          + " where b.slot.id = :slotId and b.status = apex.stellar.rigel.model.enums.BookingStatus.WAITLISTED")
  int expireWaitlist(@Param("slotId") Long slotId, @Param("now") Instant now);

  /**
   * Local days of a member's missed classes in a box since a day (D293): absent, or cancelled
   * late, not excused.
   *
   * @param gymId The box.
   * @param userId The member.
   * @param from First local day.
   * @return The days, one per missed class.
   */
  @Query(
      "select s.localDate from Booking b join b.slot s where s.gymId = :gymId and b.userId = :userId"
          + " and b.excused = false and s.localDate >= :from and ("
          + "(b.status = apex.stellar.rigel.model.enums.BookingStatus.BOOKED and b.attendance = apex.stellar.rigel.model.enums.Attendance.ABSENT)"
          + " or (b.status = apex.stellar.rigel.model.enums.BookingStatus.CANCELLED and b.lateCancel = true))")
  List<LocalDate> findStrikeDays(
      @Param("gymId") Long gymId, @Param("userId") Long userId, @Param("from") LocalDate from);

  /**
   * A member's missed classes since a day, every box, excused ones included (D293).
   *
   * @param userId The member.
   * @param from First local day.
   * @return The rows with their class and track, latest first.
   */
  @Query(
      "select b from Booking b join fetch b.slot s join fetch s.track where b.userId = :userId"
          + " and s.localDate >= :from and ("
          + "(b.status = apex.stellar.rigel.model.enums.BookingStatus.BOOKED and b.attendance = apex.stellar.rigel.model.enums.Attendance.ABSENT)"
          + " or (b.status = apex.stellar.rigel.model.enums.BookingStatus.CANCELLED and b.lateCancel = true))"
          + " order by s.startsAt desc")
  List<Booking> findMissed(@Param("userId") Long userId, @Param("from") LocalDate from);

  /**
   * A member's next places: classes scheduled and not over, earliest first.
   *
   * @param userId The member.
   * @param status BOOKED or WAITLISTED.
   * @param now The current instant.
   * @param limit How many.
   * @return The rows with their class and track.
   */
  @Query(
      "select b from Booking b join fetch b.slot s join fetch s.track where b.userId = :userId"
          + " and b.status = :status"
          + " and s.status = apex.stellar.rigel.model.enums.SlotStatus.SCHEDULED and s.endsAt > :now"
          + " order by s.startsAt")
  List<Booking> findNext(
      @Param("userId") Long userId,
      @Param("status") apex.stellar.rigel.model.enums.BookingStatus status,
      @Param("now") Instant now,
      Limit limit);

  /**
   * A member's places in a box's classes over local days, whatever the source or the attendance
   * (D294: an absence uses its place).
   *
   * @param gymId The box.
   * @param userId The member.
   * @param from First day.
   * @param to Last day.
   * @return Classes booked.
   */
  @Query(
      "select count(b) from Booking b join b.slot s where s.gymId = :gymId and b.userId = :userId"
          + " and b.status = apex.stellar.rigel.model.enums.BookingStatus.BOOKED"
          + " and s.localDate between :from and :to")
  long countBookedBetween(
      @Param("gymId") Long gymId,
      @Param("userId") Long userId,
      @Param("from") LocalDate from,
      @Param("to") LocalDate to);

  /**
   * Same as {@link #countBookedBetween}, on some tracks only (a plan that opens some tracks counts them alone).
   *
   * @param gymId The box.
   * @param userId The member.
   * @param from First day.
   * @param to Last day.
   * @param trackIds The tracks counted, not empty.
   * @return Classes booked on those tracks.
   */
  @Query(
      "select count(b) from Booking b join b.slot s where s.gymId = :gymId and b.userId = :userId"
          + " and b.status = apex.stellar.rigel.model.enums.BookingStatus.BOOKED"
          + " and s.localDate between :from and :to and s.track.id in :trackIds")
  long countBookedBetweenOnTracks(
      @Param("gymId") Long gymId,
      @Param("userId") Long userId,
      @Param("from") LocalDate from,
      @Param("to") LocalDate to,
      @Param("trackIds") Collection<Long> trackIds);

  /**
   * Serializes a member's own bookings (overlap check, D265).
   *
   * @param userId The member.
   */
  @Query(
      value = "SELECT pg_advisory_xact_lock(hashtextextended('rigel.booking', :userId))",
      nativeQuery = true)
  Object lockMember(@Param("userId") Long userId);

  /**
   * Every booking row of some classes (attendance statistics, D298).
   *
   * @param slotIds The classes.
   * @return Their rows.
   */
  @Query("select b from Booking b where b.slot.id in :slotIds")
  List<Booking> findBySlotIds(@Param("slotIds") Collection<Long> slotIds);

  /**
   * Each member's last class done in a box: booked, not marked absent, begun (D298).
   *
   * @param gymId The box.
   * @param now The current instant.
   * @return Pairs {@code [userId, LocalDate]}.
   */
  @Query(
      "select b.userId, max(s.localDate) from Booking b join b.slot s where s.gymId = :gymId"
          + " and b.status = apex.stellar.rigel.model.enums.BookingStatus.BOOKED"
          + " and (b.attendance is null or b.attendance <> apex.stellar.rigel.model.enums.Attendance.ABSENT)"
          + " and s.status = apex.stellar.rigel.model.enums.SlotStatus.SCHEDULED"
          + " and s.startsAt < :now group by b.userId")
  List<Object[]> findLastClassDays(@Param("gymId") Long gymId, @Param("now") Instant now);

  /**
   * A member's rows in a box between two days, with their class and track, latest first.
   *
   * @param gymId The box.
   * @param userId The member.
   * @param from First local day.
   * @param to Last local day.
   * @return The rows.
   */
  @Query(
      "select b from Booking b join fetch b.slot s join fetch s.track where s.gymId = :gymId"
          + " and b.userId = :userId and s.localDate between :from and :to"
          + " order by s.startsAt desc")
  List<Booking> findMemberBetween(
      @Param("gymId") Long gymId,
      @Param("userId") Long userId,
      @Param("from") LocalDate from,
      @Param("to") LocalDate to);

  /**
   * A member's rows in every box between two days, with their class (summary, D299).
   *
   * @param userId The member.
   * @param from First local day.
   * @param to Last local day.
   * @return The rows.
   */
  @Query(
      "select b from Booking b join fetch b.slot s where b.userId = :userId"
          + " and s.localDate between :from and :to")
  List<Booking> findMineBetween(
      @Param("userId") Long userId, @Param("from") LocalDate from, @Param("to") LocalDate to);
}
