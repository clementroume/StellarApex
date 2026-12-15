package apex.stellar.aldebaran.repository;

import apex.stellar.aldebaran.model.entities.BalanceLineExclusion;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Validated exclusions of the balance control (D316). */
public interface BalanceLineExclusionRepository extends JpaRepository<BalanceLineExclusion, Long> {

  /**
   * The WOD of a line.
   *
   * @param wodMovementId The line.
   * @return Its WOD's id, empty when the line does not exist.
   */
  @Query(
      value = "SELECT wod_id FROM aldebaran.wod_movements WHERE id = :wodMovementId",
      nativeQuery = true)
  Optional<Long> findWodIdOfLine(@Param("wodMovementId") Long wodMovementId);

  /**
   * Validates a line, or validates it again with a new note and basis: one statement, so two
   * validations at once never collide on the key.
   *
   * @param wodMovementId The line.
   * @param note Why it counts nothing.
   * @param reason Its reason now.
   * @param repsScheme Its text now.
   * @param createdBy The admin.
   * @param createdAt Now.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value =
          "INSERT INTO aldebaran.balance_line_exclusions"
              + " (wod_movement_id, note, reason, reps_scheme, created_by, created_at)"
              + " VALUES (:wodMovementId, :note, :reason, :repsScheme, :createdBy, :createdAt)"
              + " ON CONFLICT (wod_movement_id) DO UPDATE SET note = EXCLUDED.note,"
              + " reason = EXCLUDED.reason, reps_scheme = EXCLUDED.reps_scheme,"
              + " created_by = EXCLUDED.created_by, created_at = EXCLUDED.created_at",
      nativeQuery = true)
  void upsert(
      @Param("wodMovementId") Long wodMovementId,
      @Param("note") String note,
      @Param("reason") String reason,
      @Param("repsScheme") @Nullable String repsScheme,
      @Param("createdBy") Long createdBy,
      @Param("createdAt") Instant createdAt);
}
