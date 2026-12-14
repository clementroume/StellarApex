package apex.stellar.rigel.controller;

import apex.stellar.rigel.dto.PlanningSettingsRequest;
import apex.stellar.rigel.dto.PlanningSettingsResponse;
import apex.stellar.rigel.service.PlanningSettingsService;
import apex.stellar.rigel.service.ScheduleService;
import apex.stellar.sol.identity.StellarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Planning settings of the boxes. */
@RestController
@RequestMapping("/rigel")
@RequiredArgsConstructor
@Tag(name = "Planning settings", description = "Booking window of a box")
public class PlanningSettingsController {

  private final PlanningSettingsService settingsService;
  private final ScheduleService scheduleService;

  /**
   * A box's planning settings ({@code MANAGE_SCHEDULE}).
   *
   * @param gymId The box.
   * @param principal The caller.
   * @return Its settings.
   */
  @Operation(summary = "Get the planning settings of a box")
  @GetMapping("/gyms/{gymId}/settings")
  @PreAuthorize("@planningSecurity.canManage(#gymId, principal)")
  public ResponseEntity<PlanningSettingsResponse> get(
      @PathVariable Long gymId, @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(settingsService.get(gymId, principal));
  }

  /**
   * Saves a box's planning settings ({@code MANAGE_SCHEDULE}); its classes are written over the new
   * horizon.
   *
   * @param gymId The box.
   * @param request The settings.
   * @param principal The caller.
   * @return Its settings.
   */
  @Operation(summary = "Update the planning settings of a box")
  @PutMapping("/gyms/{gymId}/settings")
  @PreAuthorize("@planningSecurity.canManage(#gymId, principal)")
  public ResponseEntity<PlanningSettingsResponse> update(
      @PathVariable Long gymId,
      @Valid @RequestBody PlanningSettingsRequest request,
      @AuthenticationPrincipal StellarPrincipal principal) {
    settingsService.update(gymId, request);
    scheduleService.generate(gymId);
    return ResponseEntity.ok(settingsService.get(gymId, principal));
  }
}
