package apex.stellar.antares.repository.jpa;

import apex.stellar.antares.model.Notification;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.jspecify.annotations.NonNull;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** In-app notifications of the users (D307). */
@Repository
public interface NotificationRepository
    extends JpaRepository<@NonNull Notification, @NonNull Long> {

  /**
   * A page of a user's notifications, newest first, before a cursor.
   *
   * @param userId The user.
   * @param before Only ids below this one (the last id of the previous page).
   * @param pageable The page size.
   * @return The notifications.
   */
  @Query(
      "select n from Notification n where n.userId = :userId and n.id < :before"
          + " order by n.id desc")
  List<Notification> findPage(
      @Param("userId") Long userId, @Param("before") Long before, Pageable pageable);

  /**
   * @param userId The user.
   * @return Their unread notifications.
   */
  long countByUserIdAndReadAtIsNull(Long userId);

  /**
   * Marks some of a user's notifications read (never another user's).
   *
   * @param userId The user.
   * @param ids The notifications.
   * @param now When.
   * @return Rows changed.
   */
  @Modifying(clearAutomatically = true)
  @Query(
      "update Notification n set n.readAt = :now"
          + " where n.userId = :userId and n.id in :ids and n.readAt is null")
  int markRead(
      @Param("userId") Long userId, @Param("ids") Collection<Long> ids, @Param("now") Instant now);

  /**
   * Marks every notification of a user read.
   *
   * @param userId The user.
   * @param now When.
   * @return Rows changed.
   */
  @Modifying(clearAutomatically = true)
  @Query("update Notification n set n.readAt = :now where n.userId = :userId and n.readAt is null")
  int markAllRead(@Param("userId") Long userId, @Param("now") Instant now);

  /**
   * Deletes the notifications older than a moment (90-day retention).
   *
   * @param limit The oldest moment kept.
   * @return Rows deleted.
   */
  @Modifying
  @Query("delete from Notification n where n.createdAt < :limit")
  int deleteCreatedBefore(@Param("limit") Instant limit);

  /**
   * Takes a transaction-scoped advisory lock: one instance runs a daily task.
   *
   * @param key The task.
   * @return Whether this transaction holds it.
   */
  @Query(value = "SELECT pg_try_advisory_xact_lock(hashtextextended(:key, 0))", nativeQuery = true)
  boolean tryLockTask(@Param("key") String key);
}
