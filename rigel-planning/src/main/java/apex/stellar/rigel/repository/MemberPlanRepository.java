package apex.stellar.rigel.repository;

import apex.stellar.rigel.model.entities.MemberPlan;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Plans given to the members (D294). */
public interface MemberPlanRepository extends JpaRepository<MemberPlan, Long> {

  /**
   * @param gymId The box.
   * @param userId The member.
   * @return Their plans in the box, latest first, with the plan.
   */
  @Query(
      "select m from MemberPlan m join fetch m.plan where m.gymId = :gymId and m.userId = :userId"
          + " order by m.validFrom desc")
  List<MemberPlan> findOfMember(@Param("gymId") Long gymId, @Param("userId") Long userId);

  /**
   * @param gymId The box.
   * @param userId The member.
   * @param day A local day.
   * @return Their plan holding on that day, with the plan.
   */
  @Query(
      "select m from MemberPlan m join fetch m.plan where m.gymId = :gymId and m.userId = :userId"
          + " and m.validFrom <= :day and (m.validUntil is null or m.validUntil >= :day)")
  Optional<MemberPlan> findCovering(
      @Param("gymId") Long gymId, @Param("userId") Long userId, @Param("day") LocalDate day);

  /**
   * @param gymId The box.
   * @param userId The member.
   * @param from First day.
   * @param to Last day ({@code PlanRules.NO_END} for none).
   * @param exceptId A plan left out (the one changed), or -1.
   * @return Whether another plan of the member holds on one of those days.
   */
  @Query(
      "select count(m) > 0 from MemberPlan m where m.gymId = :gymId and m.userId = :userId"
          + " and m.id <> :exceptId and m.validFrom <= :to"
          + " and (m.validUntil is null or m.validUntil >= :from)")
  boolean existsOverlapping(
      @Param("gymId") Long gymId,
      @Param("userId") Long userId,
      @Param("from") LocalDate from,
      @Param("to") LocalDate to,
      @Param("exceptId") Long exceptId);

  /**
   * @param gymId The box.
   * @param day A local day.
   * @return The plans holding on that day in the box, with the plan (member list).
   */
  @Query(
      "select m from MemberPlan m join fetch m.plan where m.gymId = :gymId"
          + " and m.validFrom <= :day and (m.validUntil is null or m.validUntil >= :day)")
  List<MemberPlan> findCoveringInGym(@Param("gymId") Long gymId, @Param("day") LocalDate day);

  /**
   * @param userId The member.
   * @param gymIds Their boxes.
   * @param from A local day.
   * @return Their plans not over before that day, in those boxes, with the plan, earliest first.
   */
  @Query(
      "select m from MemberPlan m join fetch m.plan where m.userId = :userId and m.gymId in :gymIds"
          + " and (m.validUntil is null or m.validUntil >= :from) order by m.validFrom")
  List<MemberPlan> findNotOver(
      @Param("userId") Long userId,
      @Param("gymIds") Collection<Long> gymIds,
      @Param("from") LocalDate from);

  /**
   * @param planId A plan.
   * @return Whether it was ever given.
   */
  boolean existsByPlanId(Long planId);

  /**
   * Deletes the plans given to members of a deleted gym (D315).
   *
   * @param gymId The gym.
   * @return Rows deleted.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(value = "DELETE FROM rigel.member_plans WHERE gym_id = :gymId", nativeQuery = true)
  int deleteAllOfGym(@Param("gymId") Long gymId);
}
