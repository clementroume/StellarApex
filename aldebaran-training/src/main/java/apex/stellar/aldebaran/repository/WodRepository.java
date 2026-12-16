package apex.stellar.aldebaran.repository;

import apex.stellar.aldebaran.model.entities.Wod.WodCategory;
import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.repository.projection.WodSummary;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Repository interface for managing {@link Wod} entities.
 *
 * <p>Provides access to the workout definitions ("The Recipe").
 *
 * <p>Performance optimization strategy:
 *
 * <ul>
 *   <li><b>Full Entities:</b> Use {@link EntityGraph} to eagerly load the {@code movements} and
 *       their nested {@code movement} definitions in a single query, avoiding N+1 issues.
 *   <li><b>Summaries:</b> Use database projections ({@link WodSummary}) for list views and search
 *       operations to minimize bandwidth and memory usage.
 * </ul>
 */
@Repository
public interface WodRepository extends JpaRepository<Wod, Long> {

  /**
   * Whether a catalog WOD already holds this code.
   *
   * @param code The catalog code.
   * @return true when taken.
   */
  boolean existsByCode(String code);

  /**
   * Finds the latest copy of a WOD in a gym (copy of a linked WOD: 18.2a follows the box's 18.2).
   *
   * @param gymId The gym.
   * @param sourceWodId The WOD copied.
   * @return The latest copy, if any.
   */
  Optional<Wod> findFirstByGymIdAndSourceWodIdOrderByIdDesc(Long gymId, Long sourceWodId);

  /**
   * The WODs that follow a WOD (18.2a after 18.2), the oldest first.
   *
   * @param wodId The WOD followed.
   * @return Their IDs.
   */
  @Query("SELECT w.id FROM Wod w WHERE w.rules.followsWodId = :wodId ORDER BY w.id")
  List<Long> findIdsFollowing(@Param("wodId") Long wodId);

  // -------------------------------------------------------------------------
  // FULL ENTITY QUERIES (Eager Loading)
  // -------------------------------------------------------------------------

  /**
   * Retrieves a WOD with its movements eagerly loaded.
   *
   * <p>Essential for detailed views or editing where the complete structure is required. The {@code
   * attributePaths} ensures we join Wod -> WodMovement -> Movement. The variant collections
   * (equipment, techniques) are not part of the graph: joining them with the movements list would
   * duplicate a movement once per variant combination; they are batch-loaded instead
   * ({@code @BatchSize} on {@link apex.stellar.aldebaran.model.entities.WodMovement}).
   *
   * @param id The unique identifier of the WOD.
   * @return An {@link Optional} containing the WOD if found.
   */
  @EntityGraph(
      attributePaths = {"movements", "movements.movement"})
  @Query("SELECT w FROM Wod w WHERE w.id = :id")
  Optional<Wod> findByIdWithMovements(@Param("id") Long id);

  /**
   * Retrieves the public "N RM" tests with their movement (canonical lifts, D51); the caller keeps
   * the single-movement base versions.
   *
   * @return The WODs, oldest first.
   */
  @EntityGraph(attributePaths = {"movements", "movements.movement"})
  @Query(
      "SELECT w FROM Wod w WHERE w.isPublic = true AND w.standalone = true"
          + " AND w.repMax IS NOT NULL ORDER BY w.id")
  List<Wod> findPublicRepMaxTests();

  /**
   * Retrieves the public standalone WODs with their lines, oldest first (benchmark index, A12).
   *
   * @return The public WODs.
   */
  @EntityGraph(attributePaths = {"movements", "movements.movement"})
  @Query("SELECT w FROM Wod w WHERE w.isPublic = true AND w.standalone = true ORDER BY w.id")
  List<Wod> findPublicForBenchmarks();

  /**
   * Retrieves every WOD with its movements, ordered by title (admin control of the balance, D121).
   *
   * @return All the WODs.
   */
  @EntityGraph(attributePaths = {"movements", "movements.movement"})
  @Query("SELECT w FROM Wod w ORDER BY w.title, w.id")
  List<Wod> findAllWithMovements();

  /**
   * Checks whether at least one public WOD exists (seeding guard).
   *
   * @return true if a public WOD exists.
   */
  @Query("SELECT COUNT(w) > 0 FROM Wod w WHERE w.isPublic = true")
  boolean existsPublic();

  /**
   * Checks whether a gym already owns WODs (dev seeding guard).
   *
   * @param gymId The gym ID.
   * @return true if the gym has at least one WOD.
   */
  boolean existsByGymId(Long gymId);

  // -------------------------------------------------------------------------
  // SECURE PROJECTION QUERIES
  // -------------------------------------------------------------------------

  /**
   * Shared filters of the secure list and facet queries.
   *
   * <p><b>Security clause:</b> admin OR public OR authored by the user OR owned by one of the
   * user's member gyms. Session WODs ({@code standalone = false}) are never listed: they are read
   * through their session.
   *
   * <p><b>Scopes:</b>
   *
   * <ul>
   *   <li>{@code ALL}: everything readable;
   *   <li>{@code MINE}: personal WODs authored by the user (no gym);
   *   <li>{@code GYM}: WODs of the member gyms (admins: any gym), narrowed to {@code gymId} if
   *       given;
   *   <li>{@code PUBLIC}: public WODs.
   * </ul>
   *
   * <p>{@code authorId} narrows to the personal WODs (no gym) of that author. Optional parameters
   * are never wrapped in SQL functions so PostgreSQL can always infer their type when bound as
   * {@code null}; the search pattern is lower-cased by the caller.
   */
  String SECURE_FILTERS =
      """
      w.standalone = true
      AND (:isAdmin = true
         OR w.isPublic = true
         OR w.authorId = :userId
         OR w.gymId IN :memberGymIds)
      AND (:searchPattern IS NULL OR LOWER(w.title) LIKE :searchPattern)
      AND (:wodType IS NULL OR w.wodType = :wodType)
      AND (:category IS NULL OR w.category = :category)
      AND (:movementId IS NULL OR EXISTS (
            SELECT 1 FROM WodMovement wm WHERE wm.wod = w AND wm.movement.id = :movementId))
      AND (:scope = 'ALL'
         OR (:scope = 'MINE' AND w.authorId = :userId AND w.gymId IS NULL)
         OR (:scope = 'GYM'
             AND (w.gymId IN :memberGymIds OR (:isAdmin = true AND w.gymId IS NOT NULL))
             AND (:gymId IS NULL OR w.gymId = :gymId))
         OR (:scope = 'PUBLIC' AND w.isPublic = true)
         OR (:scope = 'LINKABLE'
             AND (w.isPublic = true
                OR (:gymId IS NOT NULL AND w.gymId = :gymId)
                OR (:gymId IS NULL AND w.authorId = :userId AND w.gymId IS NULL))))
      AND (:authorId IS NULL OR (w.authorId = :authorId AND w.gymId IS NULL))
      """;

  /**
   * Distinct WOD types among the readable WODs matching the filters (dynamic type filter).
   *
   * @return The WOD types present (unordered).
   */
  @Query("SELECT DISTINCT w.wodType FROM Wod w WHERE " + SECURE_FILTERS)
  List<WodType> findSecureWodTypes(
      @Param("searchPattern") String searchPattern,
      @Param("wodType") WodType wodType,
      @Param("category") WodCategory category,
      @Param("movementId") Long movementId,
      @Param("scope") String scope,
      @Param("gymId") Long gymId,
      @Param("authorId") Long authorId,
      @Param("userId") Long userId,
      @Param("memberGymIds") Collection<Long> memberGymIds,
      @Param("isAdmin") boolean isAdmin);

  /**
   * Distinct WOD categories among the readable WODs matching the filters (dynamic category
   * filter).
   *
   * @return The WOD categories present (unordered, without null).
   */
  @Query("SELECT DISTINCT w.category FROM Wod w WHERE w.category IS NOT NULL AND " + SECURE_FILTERS)
  List<WodCategory> findSecureCategories(
      @Param("searchPattern") String searchPattern,
      @Param("wodType") WodType wodType,
      @Param("category") WodCategory category,
      @Param("movementId") Long movementId,
      @Param("scope") String scope,
      @Param("gymId") Long gymId,
      @Param("authorId") Long authorId,
      @Param("userId") Long userId,
      @Param("memberGymIds") Collection<Long> memberGymIds,
      @Param("isAdmin") boolean isAdmin);

  /**
   * Distinct gyms owning readable WODs matching the filters (admin gym selector).
   *
   * @return The gym IDs (unordered).
   */
  @Query("SELECT DISTINCT w.gymId FROM Wod w WHERE w.gymId IS NOT NULL AND " + SECURE_FILTERS)
  List<Long> findSecureGymIds(
      @Param("searchPattern") String searchPattern,
      @Param("wodType") WodType wodType,
      @Param("category") WodCategory category,
      @Param("movementId") Long movementId,
      @Param("scope") String scope,
      @Param("gymId") Long gymId,
      @Param("authorId") Long authorId,
      @Param("userId") Long userId,
      @Param("memberGymIds") Collection<Long> memberGymIds,
      @Param("isAdmin") boolean isAdmin);

  /**
   * Distinct authors of readable personal WODs matching the filters (admin athlete selector).
   *
   * @return The author IDs (unordered).
   */
  @Query(
      "SELECT DISTINCT w.authorId FROM Wod w WHERE w.authorId IS NOT NULL AND w.gymId IS NULL AND "
          + SECURE_FILTERS)
  List<Long> findSecureAuthorIds(
      @Param("searchPattern") String searchPattern,
      @Param("wodType") WodType wodType,
      @Param("category") WodCategory category,
      @Param("movementId") Long movementId,
      @Param("scope") String scope,
      @Param("gymId") Long gymId,
      @Param("authorId") Long authorId,
      @Param("userId") Long userId,
      @Param("memberGymIds") Collection<Long> memberGymIds,
      @Param("isAdmin") boolean isAdmin);

  /** Sub-category filter, appended to {@link #SECURE_FILTERS} by the catalogue queries. */
  String STRUCTURE_FILTER = " AND (:structure IS NULL OR w.structure = :structure)";

  /**
   * Retrieves authorized WODs as lightweight projections, with optional combinable filters (see
   * {@link #SECURE_FILTERS}) and a sub-category.
   *
   * @param searchPattern Lower-cased {@code LIKE} pattern on the title, or {@code null}.
   * @param wodType WOD format filter, or {@code null}.
   * @param category WOD category filter, or {@code null}.
   * @param movementId Movement contained in the WOD, or {@code null}.
   * @param scope Scope name (see {@code WodScope}).
   * @param gymId Gym filter for the {@code GYM} scope, or {@code null}.
   * @param authorId Author of personal WODs, or {@code null}.
   * @param userId Current user ID.
   * @param memberGymIds Gyms readable by the user (never empty, use {@code {-1}} as a sentinel).
   * @param isAdmin Whether the user is a platform admin.
   * @param structure Sub-category of the format, or {@code null}.
   * @param pageable Pagination information.
   * @return A slice of WOD summaries matching the filters and the security context.
   */
  @Query("SELECT w FROM Wod w WHERE " + SECURE_FILTERS + STRUCTURE_FILTER)
  Slice<WodSummary> findSecure(
      @Param("searchPattern") String searchPattern,
      @Param("wodType") WodType wodType,
      @Param("category") WodCategory category,
      @Param("movementId") Long movementId,
      @Param("scope") String scope,
      @Param("gymId") Long gymId,
      @Param("authorId") Long authorId,
      @Param("userId") Long userId,
      @Param("memberGymIds") Collection<Long> memberGymIds,
      @Param("isAdmin") boolean isAdmin,
      @Param("structure") WodStructure structure,
      Pageable pageable);

  /**
   * Number of readable WODs matching the filters (numbered pagination of the catalogue).
   *
   * @return The count.
   */
  @Query("SELECT COUNT(w) FROM Wod w WHERE " + SECURE_FILTERS + STRUCTURE_FILTER)
  long countSecure(
      @Param("searchPattern") String searchPattern,
      @Param("wodType") WodType wodType,
      @Param("category") WodCategory category,
      @Param("movementId") Long movementId,
      @Param("scope") String scope,
      @Param("gymId") Long gymId,
      @Param("authorId") Long authorId,
      @Param("userId") Long userId,
      @Param("memberGymIds") Collection<Long> memberGymIds,
      @Param("isAdmin") boolean isAdmin,
      @Param("structure") WodStructure structure);

  /**
   * Number of readable WODs per category (family chips of the catalogue), WODs without category
   * under {@code null}.
   *
   * @return Rows of [category, count].
   */
  @Query("SELECT w.category, COUNT(w) FROM Wod w WHERE " + SECURE_FILTERS + " GROUP BY w.category")
  List<Object[]> countSecureByCategory(
      @Param("searchPattern") String searchPattern,
      @Param("wodType") WodType wodType,
      @Param("category") WodCategory category,
      @Param("movementId") Long movementId,
      @Param("scope") String scope,
      @Param("gymId") Long gymId,
      @Param("authorId") Long authorId,
      @Param("userId") Long userId,
      @Param("memberGymIds") Collection<Long> memberGymIds,
      @Param("isAdmin") boolean isAdmin);

  /**
   * Distinct sub-categories among the readable WODs matching the filters (sub-category chips).
   *
   * @return The sub-categories present (unordered, without null).
   */
  @Query("SELECT DISTINCT w.structure FROM Wod w WHERE w.structure IS NOT NULL AND " + SECURE_FILTERS)
  List<WodStructure> findSecureStructures(
      @Param("searchPattern") String searchPattern,
      @Param("wodType") WodType wodType,
      @Param("category") WodCategory category,
      @Param("movementId") Long movementId,
      @Param("scope") String scope,
      @Param("gymId") Long gymId,
      @Param("authorId") Long authorId,
      @Param("userId") Long userId,
      @Param("memberGymIds") Collection<Long> memberGymIds,
      @Param("isAdmin") boolean isAdmin);

  /**
   * Lines of the given WODs in order, with their movement (catalogue preview).
   *
   * @param wodIds The WODs of a page.
   * @return The lines, by WOD then order index.
   */
  @Query(
      "SELECT DISTINCT wm FROM WodMovement wm JOIN FETCH wm.wod JOIN FETCH wm.movement m"
          + " LEFT JOIN FETCH m.usualNames WHERE wm.wod.id IN :wodIds"
          + " ORDER BY wm.wod.id, wm.orderIndex")
  List<WodMovement> findPreviewLines(@Param("wodIds") Collection<Long> wodIds);

  // -------------------------------------------------------------------------
  // CATALOG CONSISTENCY
  // -------------------------------------------------------------------------

  /**
   * Counts the WODs (any visibility) with a movement prescribed with the given equipment. Used to
   * prevent removing a variant from a movement while WODs still use it.
   *
   * @param movementId The catalog movement ID.
   * @param equipment The equipment name (e.g. {@code RINGS}).
   * @return The number of distinct WODs.
   */
  @Query(
      "SELECT COUNT(DISTINCT wm.wod.id) FROM WodMovement wm JOIN wm.equipment e "
          + "WHERE wm.movement.id = :movementId AND e = :equipment")
  long countByMovementEquipment(
      @Param("movementId") Long movementId, @Param("equipment") String equipment);

  /**
   * Counts the WODs (any visibility) with a movement prescribed with the given technique.
   *
   * @param movementId The catalog movement ID.
   * @param technique The technique name (e.g. {@code KIPPING}).
   * @return The number of distinct WODs.
   */
  @Query(
      "SELECT COUNT(DISTINCT wm.wod.id) FROM WodMovement wm JOIN wm.techniques t "
          + "WHERE wm.movement.id = :movementId AND t = :technique")
  long countByMovementTechnique(
      @Param("movementId") Long movementId, @Param("technique") String technique);

  /**
   * Counts the distinct WODs with a chained line using a technique on a component that is this
   * movement ({@code 1:POWER} on a Clean and Jerk for the Clean).
   *
   * @param movementId The component movement.
   * @param technique The technique name.
   * @return The number of distinct WODs.
   */
  @Query(
      value =
          "SELECT COUNT(DISTINCT wm.wod_id) FROM aldebaran.wod_movements wm"
              + " JOIN aldebaran.wod_movement_component_techniques ct ON ct.wod_movement_id = wm.id"
              + " JOIN aldebaran.movement_components mc ON mc.chain_id = wm.movement_id"
              + " AND mc.component_order = ct.component_order"
              + " WHERE mc.component_id = :movementId AND ct.technique = :technique",
      nativeQuery = true)
  long countByComponentTechnique(
      @Param("movementId") Long movementId, @Param("technique") String technique);

  /**
   * Whether a user already has a personal WOD (no gym) of that title.
   *
   * @param authorId The author.
   * @param title The title.
   * @return True if one exists.
   */
  boolean existsByAuthorIdAndGymIdIsNullAndTitle(Long authorId, String title);

  /**
   * Ids of a gym's WODs, its session WODs included (gym deletion, D315).
   *
   * @param gymId The gym.
   * @return WOD ids.
   */
  @Query(value = "SELECT id FROM aldebaran.wods WHERE gym_id = :gymId", nativeQuery = true)
  List<Long> findIdsOfGym(@Param("gymId") Long gymId);

  /**
   * Deletes a gym's WODs, with their lines, scores and teams by cascade (D315). Their session
   * blocks must be gone first.
   *
   * @param gymId The gym.
   * @return WODs deleted.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(value = "DELETE FROM aldebaran.wods WHERE gym_id = :gymId", nativeQuery = true)
  int deleteAllOfGym(@Param("gymId") Long gymId);
}
