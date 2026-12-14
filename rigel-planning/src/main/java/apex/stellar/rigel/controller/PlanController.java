package apex.stellar.rigel.controller;

import apex.stellar.rigel.dto.MemberPlanRequest;
import apex.stellar.rigel.dto.MemberPlanResponse;
import apex.stellar.rigel.dto.MyPlanResponse;
import apex.stellar.rigel.dto.PlanRequest;
import apex.stellar.rigel.dto.PlanResponse;
import apex.stellar.rigel.service.PlanService;
import apex.stellar.sol.identity.StellarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Plans of the boxes and plans given to their members (D294, D295). */
@RestController
@RequestMapping("/rigel")
@RequiredArgsConstructor
@Tag(name = "Plans", description = "Plans of a box, plans given to its members, quotas")
public class PlanController {

  private final PlanService planService;

  /**
   * Lists a box's plans (members of the box).
   *
   * @param gymId The box.
   * @param principal The caller.
   * @return Its plans not archived.
   */
  @Operation(summary = "List the plans of a box")
  @GetMapping("/gyms/{gymId}/plans")
  @PreAuthorize("@planningSecurity.canRead(#gymId, principal)")
  public ResponseEntity<List<PlanResponse>> list(
      @PathVariable Long gymId, @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(planService.listPlans(gymId, principal));
  }

  /**
   * Creates a plan ({@code MANAGE_SETTINGS}).
   *
   * @param gymId The box.
   * @param request The plan.
   * @return The plan created.
   */
  @Operation(summary = "Create a plan")
  @PostMapping("/gyms/{gymId}/plans")
  @PreAuthorize("@planningSecurity.canManagePlans(#gymId, principal)")
  public ResponseEntity<PlanResponse> create(
      @PathVariable Long gymId, @Valid @RequestBody PlanRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED).body(planService.createPlan(gymId, request));
  }

  /**
   * Updates a plan ({@code MANAGE_SETTINGS}; its kind only while never given).
   *
   * @param id The plan.
   * @param request The plan.
   * @return The plan.
   */
  @Operation(summary = "Update a plan")
  @PutMapping("/plans/{id}")
  @PreAuthorize("@resourceSecurity.canManagePlan(#id, principal)")
  public ResponseEntity<PlanResponse> update(
      @PathVariable Long id, @Valid @RequestBody PlanRequest request) {
    return ResponseEntity.ok(planService.updatePlan(id, request));
  }

  /**
   * Deletes a plan never given, archives one given ({@code MANAGE_SETTINGS}).
   *
   * @param id The plan.
   * @return 204.
   */
  @Operation(summary = "Delete or archive a plan")
  @DeleteMapping("/plans/{id}")
  @PreAuthorize("@resourceSecurity.canManagePlan(#id, principal)")
  public ResponseEntity<Void> delete(@PathVariable Long id) {
    planService.deletePlan(id);
    return ResponseEntity.noContent().build();
  }

  /**
   * The plans holding today in a box (staff of any role).
   *
   * @param gymId The box.
   * @param principal The caller.
   * @return One per member who has one.
   */
  @Operation(summary = "List the members' plans of today")
  @GetMapping("/gyms/{gymId}/member-plans")
  @PreAuthorize("@planningSecurity.isStaff(#gymId, principal)")
  public ResponseEntity<List<MemberPlanResponse>> current(
      @PathVariable Long gymId, @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(planService.currentPlans(gymId, principal));
  }

  /**
   * A member's plans in a box (the member, staff of any role).
   *
   * @param gymId The box.
   * @param userId The member.
   * @param principal The caller.
   * @return Their plans, latest first.
   */
  @Operation(summary = "List a member's plans")
  @GetMapping("/gyms/{gymId}/members/{userId}/plans")
  @PreAuthorize("@planningSecurity.canReadMemberPlans(#gymId, #userId, principal)")
  public ResponseEntity<List<MemberPlanResponse>> ofMember(
      @PathVariable Long gymId,
      @PathVariable Long userId,
      @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(planService.memberPlans(gymId, userId, principal));
  }

  /**
   * Gives a plan to a member ({@code MANAGE_MEMBERSHIPS}).
   *
   * @param gymId The box.
   * @param userId The member.
   * @param request The plan and its days.
   * @param principal The caller.
   * @return The plan given.
   */
  @Operation(summary = "Give a plan to a member")
  @PostMapping("/gyms/{gymId}/members/{userId}/plans")
  @PreAuthorize("@planningSecurity.canGivePlans(#gymId, principal)")
  public ResponseEntity<MemberPlanResponse> give(
      @PathVariable Long gymId,
      @PathVariable Long userId,
      @Valid @RequestBody MemberPlanRequest request,
      @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(planService.give(gymId, userId, request, principal));
  }

  /**
   * Changes the days of a plan given, e.g. closes it ({@code MANAGE_MEMBERSHIPS}).
   *
   * @param id The plan given.
   * @param request The new days.
   * @param principal The caller.
   * @return The plan given.
   */
  @Operation(summary = "Change the days of a plan given")
  @PutMapping("/member-plans/{id}")
  @PreAuthorize("@resourceSecurity.canGiveMemberPlan(#id, principal)")
  public ResponseEntity<MemberPlanResponse> changeDays(
      @PathVariable Long id,
      @Valid @RequestBody MemberPlanRequest request,
      @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(planService.changeDays(id, request, principal));
  }

  /**
   * Deletes a plan given by mistake ({@code MANAGE_MEMBERSHIPS}).
   *
   * @param id The plan given.
   * @return 204.
   */
  @Operation(summary = "Delete a plan given")
  @DeleteMapping("/member-plans/{id}")
  @PreAuthorize("@resourceSecurity.canGiveMemberPlan(#id, principal)")
  public ResponseEntity<Void> deleteGiven(@PathVariable Long id) {
    planService.deleteMemberPlan(id);
    return ResponseEntity.noContent().build();
  }

  /**
   * The caller's plans, every box, with what they used of today's period.
   *
   * @param principal The caller.
   * @return One entry per box with a plan.
   */
  @Operation(summary = "My plans and their use")
  @GetMapping("/me/plans")
  public ResponseEntity<List<MyPlanResponse>> mine(
      @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(planService.myPlans(principal));
  }
}
