package apex.stellar.rigel.service;

import apex.stellar.rigel.dto.MemberPlanRequest;
import apex.stellar.rigel.dto.MemberPlanResponse;
import apex.stellar.rigel.dto.MyPlanResponse;
import apex.stellar.rigel.dto.PlanRequest;
import apex.stellar.rigel.dto.PlanResponse;
import apex.stellar.rigel.exception.BookingRefusedException;
import apex.stellar.rigel.exception.InvalidPlanningException;
import apex.stellar.rigel.mapper.PlanningMapper;
import apex.stellar.rigel.model.entities.MemberPlan;
import apex.stellar.rigel.model.entities.Plan;
import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.rigel.model.entities.Track;
import apex.stellar.rigel.model.enums.PlanKind;
import apex.stellar.rigel.repository.BookingRepository;
import apex.stellar.rigel.repository.MemberPlanRepository;
import apex.stellar.rigel.repository.PlanRepository;
import apex.stellar.rigel.repository.TrackRepository;
import apex.stellar.rigel.security.PlanningSecurity;
import apex.stellar.rigel.service.PlanRules.Period;
import apex.stellar.rigel.service.PlanRules.Refusal;
import apex.stellar.sol.identity.StellarPrincipal;
import apex.stellar.sol.problem.ResourceNotFoundException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Plans of the boxes and plans given to their members (D294, D295), and the plan check of a
 * member's own booking ({@link #checker}).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PlanService {

  private final PlanRepository planRepository;
  private final MemberPlanRepository memberPlanRepository;
  private final TrackRepository trackRepository;
  private final BookingRepository bookingRepository;
  private final GymFactsService gymFactsService;
  private final PlanningSettingsService settingsService;
  private final MemberCheckService memberCheckService;
  private final PlanningSecurity security;
  private final Clock clock;

  // --- Plans of a box ---

  /**
   * @param gymId The box.
   * @param principal The caller.
   * @return Its plans not archived.
   */
  @Transactional(readOnly = true)
  public List<PlanResponse> listPlans(Long gymId, StellarPrincipal principal) {
    boolean manage = security.canManagePlans(gymId, principal);
    return planRepository.findByGymIdAndArchivedAtIsNullOrderBySortOrderAscNameAsc(gymId).stream()
        .map(p -> PlanningMapper.toResponse(p, manage))
        .toList();
  }

  /**
   * @param gymId The box.
   * @param request The plan.
   * @return The plan created.
   */
  public PlanResponse createPlan(Long gymId, PlanRequest request) {
    GymFactsService.requirePhysical(gymFactsService.factsOf(gymId));
    Plan plan = Plan.builder().gymId(gymId).build();
    apply(plan, request);
    return PlanningMapper.toResponse(planRepository.save(plan), true);
  }

  /**
   * Updates a plan; its kind changes only while it was never given (the plans given would count
   * differently).
   *
   * @param id The plan.
   * @param request The plan.
   * @return The plan.
   */
  public PlanResponse updatePlan(Long id, PlanRequest request) {
    Plan plan = findPlan(id);
    if (plan.getKind() != request.kind() && memberPlanRepository.existsByPlanId(id)) {
      throw new InvalidPlanningException("error.plan.kind.in.use");
    }
    apply(plan, request);
    return PlanningMapper.toResponse(plan, true);
  }

  /**
   * Deletes a plan never given, archives one given (the members keep it).
   *
   * @param id The plan.
   */
  public void deletePlan(Long id) {
    Plan plan = findPlan(id);
    if (memberPlanRepository.existsByPlanId(id)) {
      plan.setArchivedAt(clock.instant());
    } else {
      planRepository.delete(plan);
    }
  }

  // --- Plans given to the members ---

  /**
   * @param gymId The box.
   * @param userId The member.
   * @param principal The caller.
   * @return Their plans in the box, latest first.
   */
  @Transactional(readOnly = true)
  public List<MemberPlanResponse> memberPlans(
      Long gymId, Long userId, StellarPrincipal principal) {
    boolean give = security.canGivePlans(gymId, principal);
    return memberPlanRepository.findOfMember(gymId, userId).stream()
        .map(m -> PlanningMapper.toResponse(m, give))
        .toList();
  }

  /**
   * The plans holding today in a box (list of the members).
   *
   * @param gymId The box.
   * @param principal The caller.
   * @return One per member who has one.
   */
  @Transactional(readOnly = true)
  public List<MemberPlanResponse> currentPlans(Long gymId, StellarPrincipal principal) {
    boolean give = security.canGivePlans(gymId, principal);
    LocalDate today = GymFactsService.today(gymFactsService.factsOf(gymId), clock);
    return memberPlanRepository.findCoveringInGym(gymId, today).stream()
        .map(m -> PlanningMapper.toResponse(m, give))
        .toList();
  }

  /**
   * Gives a plan to a usable member of the box (checked by Antares), over days no other plan of
   * theirs covers.
   *
   * @param gymId The box.
   * @param userId The member.
   * @param request The plan and its days.
   * @param principal The caller.
   * @return The plan given.
   */
  public MemberPlanResponse give(
      Long gymId, Long userId, MemberPlanRequest request, StellarPrincipal principal) {
    GymFactsService.requirePhysical(gymFactsService.factsOf(gymId));
    if (request.planId() == null) {
      throw new InvalidPlanningException("validation.memberPlan.plan.required");
    }
    Plan plan = findPlan(request.planId());
    if (!plan.getGymId().equals(gymId) || plan.getArchivedAt() != null) {
      throw new InvalidPlanningException("error.plan.invalid");
    }
    memberCheckService.requireMember(gymId, userId);
    bookingRepository.lockMember(userId);
    checkDays(gymId, userId, plan, request, -1L);
    var now = clock.instant();
    MemberPlan given =
        memberPlanRepository.save(
            MemberPlan.builder()
                .gymId(gymId)
                .userId(userId)
                .plan(plan)
                .validFrom(request.validFrom())
                .validUntil(request.validUntil())
                .createdBy(principal.getId())
                .createdAt(now)
                .updatedBy(principal.getId())
                .updatedAt(now)
                .build());
    return PlanningMapper.toResponse(given, true);
  }

  /**
   * Changes the days of a plan given (closing it = setting its last day).
   *
   * @param id The plan given.
   * @param request The new days (the plan is kept).
   * @param principal The caller.
   * @return The plan given.
   */
  public MemberPlanResponse changeDays(
      Long id, MemberPlanRequest request, StellarPrincipal principal) {
    MemberPlan given = findMemberPlan(id);
    bookingRepository.lockMember(given.getUserId());
    checkDays(given.getGymId(), given.getUserId(), given.getPlan(), request, id);
    given.setValidFrom(request.validFrom());
    given.setValidUntil(request.validUntil());
    given.setUpdatedBy(principal.getId());
    given.setUpdatedAt(clock.instant());
    return PlanningMapper.toResponse(given, true);
  }

  /**
   * Deletes a plan given by mistake (the bookings stay).
   *
   * @param id The plan given.
   */
  public void deleteMemberPlan(Long id) {
    memberPlanRepository.delete(findMemberPlan(id));
  }

  /**
   * A membership ended (D294): the member's plans end today, those not begun are deleted.
   *
   * @param gymId The box.
   * @param userId The member.
   * @param today The box's day.
   */
  public void endMemberPlans(Long gymId, Long userId, LocalDate today) {
    for (MemberPlan given : memberPlanRepository.findOfMember(gymId, userId)) {
      if (given.getValidFrom().isAfter(today)) {
        memberPlanRepository.delete(given);
      } else if (given.getValidUntil() == null || given.getValidUntil().isAfter(today)) {
        given.setValidUntil(today);
        given.setUpdatedAt(clock.instant());
      }
    }
  }

  /**
   * The caller's plans, every box: the one of today with what they used of its period, and the
   * next one.
   *
   * @param principal The caller.
   * @return One entry per box with a plan, or requiring one.
   */
  @Transactional(readOnly = true)
  public List<MyPlanResponse> myPlans(StellarPrincipal principal) {
    Set<Long> gymIds = principal.getMemberships().keySet();
    if (gymIds.isEmpty()) {
      return List.of();
    }
    // The day before in UTC covers every zone; each box then uses its own day
    LocalDate from = LocalDate.now(clock.withZone(ZoneOffset.UTC)).minusDays(1);
    Map<Long, List<MemberPlan>> byGym =
        memberPlanRepository.findNotOver(principal.getId(), gymIds, from).stream()
            .collect(
                Collectors.groupingBy(MemberPlan::getGymId, LinkedHashMap::new, Collectors.toList()));
    List<MyPlanResponse> result = new ArrayList<>();
    for (Map.Entry<Long, List<MemberPlan>> entry : byGym.entrySet()) {
      Long gymId = entry.getKey();
      LocalDate today = GymFactsService.today(gymFactsService.factsOf(gymId), clock);
      MemberPlan current =
          entry.getValue().stream().filter(m -> m.covers(today)).findFirst().orElse(null);
      MemberPlan next =
          entry.getValue().stream().filter(m -> m.getValidFrom().isAfter(today)).findFirst().orElse(null);
      if (current == null && next == null) {
        continue;
      }
      Period period =
          current == null
              ? null
              : PlanRules.period(
                  current.getPlan().getKind(), today, current.getValidFrom(), current.getValidUntil());
      result.add(
          new MyPlanResponse(
              gymId,
              settingsService.settingsOf(gymId).plansRequired(),
              current == null ? null : PlanningMapper.toResponse(current, false),
              period == null
                  ? null
                  : countUsed(gymId, principal.getId(), current.getPlan(), period),
              period == null ? null : period.from(),
              period == null ? null : period.to(),
              next == null ? null : PlanningMapper.toResponse(next, false)));
    }
    return result;
  }

  // --- Check of a member's own booking ---

  /**
   * The plan check of a member in a box, keeping their plans and the counts of each period for a
   * list of classes.
   *
   * @param gymId The box.
   * @param userId The member.
   * @param settings The box's rules.
   * @param staff Whether the member is staff of the box (no plan needed).
   * @return The check.
   */
  @Transactional(readOnly = true)
  public Checker checker(Long gymId, Long userId, BookingSettings settings, boolean staff) {
    return new Checker(
        gymId, userId, settings.plansRequired(), staff, memberPlanRepository.findOfMember(gymId, userId));
  }

  /**
   * Refuses a member's own booking (or wait) of a class their plan does not allow (409).
   *
   * @param slot The class.
   * @param userId The member.
   * @param settings The box's rules.
   * @param staff Whether the member is staff of the box.
   */
  public void requireAllowed(Slot slot, Long userId, BookingSettings settings, boolean staff) {
    Refusal refusal = checker(slot.getGymId(), userId, settings, staff).refusal(slot);
    if (refusal != null) {
      throw refused(refusal);
    }
  }

  /**
   * @param refusal A plan refusal.
   * @return Its 409.
   */
  public static BookingRefusedException refused(Refusal refusal) {
    return switch (refusal) {
      case NO_PLAN -> new BookingRefusedException(refusal.code(), "error.plan.none");
      case TRACK_NOT_IN_PLAN -> new BookingRefusedException(refusal.code(), "error.plan.track");
      case QUOTA_REACHED -> new BookingRefusedException(refusal.code(), "error.plan.quota");
    };
  }

  /** Plan check of one member in one box, for one class or a list. */
  /** Classes a plan counted over a period: every track, or only the tracks it opens. */
  private long countUsed(Long gymId, Long userId, Plan plan, Period period) {
    return plan.getTrackIds().isEmpty()
        ? bookingRepository.countBookedBetween(gymId, userId, period.from(), period.to())
        : bookingRepository.countBookedBetweenOnTracks(
            gymId, userId, period.from(), period.to(), plan.getTrackIds());
  }

  public final class Checker {

    private final Long gymId;
    private final Long userId;
    private final boolean plansRequired;
    private final boolean staff;
    private final List<MemberPlan> plans;
    private final Map<Period, Long> used = new HashMap<>();

    private Checker(
        Long gymId, Long userId, boolean plansRequired, boolean staff, List<MemberPlan> plans) {
      this.gymId = gymId;
      this.userId = userId;
      this.plansRequired = plansRequired;
      this.staff = staff;
      this.plans = plans;
    }

    /**
     * @param slot A class of the box, not booked by the member.
     * @return Why their plan refuses it, or null.
     */
    public Refusal refusal(Slot slot) {
      LocalDate day = slot.getLocalDate();
      MemberPlan given = plans.stream().filter(m -> m.covers(day)).findFirst().orElse(null);
      if (given == null) {
        return PlanRules.check(plansRequired, staff, null, null, Set.of(), null, 0);
      }
      Plan plan = given.getPlan();
      Period period =
          PlanRules.period(plan.getKind(), day, given.getValidFrom(), given.getValidUntil());
      long count =
          period == null
              ? 0
              : used.computeIfAbsent(
                  period,
                  p -> countUsed(gymId, userId, plan, p));
      return PlanRules.check(
          plansRequired,
          staff,
          plan.getKind(),
          plan.getMaxBookings(),
          plan.getTrackIds(),
          slot.getTrack().getId(),
          count);
    }
  }

  // --- Helpers ---

  private void checkDays(
      Long gymId, Long userId, Plan plan, MemberPlanRequest request, Long exceptId) {
    if (request.validUntil() != null && request.validUntil().isBefore(request.validFrom())) {
      throw new InvalidPlanningException("error.memberPlan.days");
    }
    if (plan.getKind() == PlanKind.PACK && request.validUntil() == null) {
      throw new InvalidPlanningException("error.memberPlan.pack.end");
    }
    LocalDate to = request.validUntil() == null ? PlanRules.NO_END : request.validUntil();
    if (memberPlanRepository.existsOverlapping(gymId, userId, request.validFrom(), to, exceptId)) {
      throw new InvalidPlanningException("error.memberPlan.overlap");
    }
  }

  private void apply(Plan plan, PlanRequest request) {
    boolean unlimited = request.kind() == PlanKind.UNLIMITED;
    if (!unlimited && request.maxBookings() == null) {
      throw new InvalidPlanningException("validation.plan.maxBookings.range");
    }
    Set<Long> trackIds = request.trackIds() == null ? Set.of() : request.trackIds();
    Set<Long> tracks =
        trackRepository.findByGymIdAndArchivedAtIsNullOrderBySortOrderAscNameAsc(plan.getGymId())
            .stream()
            .map(Track::getId)
            .collect(Collectors.toSet());
    if (!tracks.containsAll(trackIds)) {
      throw new InvalidPlanningException("error.plan.track.invalid");
    }
    plan.setName(request.name().trim());
    plan.setKind(request.kind());
    plan.setMaxBookings(unlimited ? null : request.maxBookings());
    plan.setTrackIds(new HashSet<>(trackIds));
    plan.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
  }

  private Plan findPlan(Long id) {
    return planRepository
        .findById(id)
        .orElseThrow(() -> new ResourceNotFoundException("error.plan.not.found", id));
  }

  private MemberPlan findMemberPlan(Long id) {
    return memberPlanRepository
        .findById(id)
        .orElseThrow(() -> new ResourceNotFoundException("error.memberPlan.not.found", id));
  }
}
