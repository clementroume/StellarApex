package apex.stellar.rigel.controller;

import apex.stellar.rigel.dto.RecurringSlotRequest;
import apex.stellar.rigel.dto.RecurringSlotResponse;
import apex.stellar.rigel.service.ScheduleService;
import apex.stellar.sol.identity.StellarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The recurring week of the boxes (D262, D265). */
@RestController
@RequestMapping("/rigel")
@RequiredArgsConstructor
@Tag(name = "Recurring week", description = "Classes repeated every week")
public class RecurringSlotController {

  private final ScheduleService scheduleService;

  /**
   * Lists a box's recurring week (members of the box).
   *
   * @param gymId The box.
   * @param principal The caller.
   * @return Rows valid from today.
   */
  @Operation(summary = "List the recurring week of a box")
  @GetMapping("/gyms/{gymId}/recurring-slots")
  @PreAuthorize("@planningSecurity.canRead(#gymId, principal)")
  public ResponseEntity<List<RecurringSlotResponse>> list(
      @PathVariable Long gymId, @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(scheduleService.listRecurring(gymId, principal));
  }

  /**
   * Adds a class to the recurring week ({@code MANAGE_SCHEDULE}).
   *
   * @param gymId The box.
   * @param request The class (from {@code validFrom}, today by default).
   * @return The row created.
   */
  @Operation(summary = "Add a class to the recurring week")
  @PostMapping("/gyms/{gymId}/recurring-slots")
  @PreAuthorize("@planningSecurity.canManage(#gymId, principal)")
  public ResponseEntity<RecurringSlotResponse> create(
      @PathVariable Long gymId, @Valid @RequestBody RecurringSlotRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(scheduleService.createRecurring(gymId, request));
  }

  /**
   * Changes a class of the recurring week from a day ({@code MANAGE_SCHEDULE}).
   *
   * @param id The row.
   * @param from First day of the change (today by default).
   * @param request The new values.
   * @return The row valid from that day.
   */
  @Operation(summary = "Change a class of the recurring week from a day")
  @PutMapping("/recurring-slots/{id}")
  @PreAuthorize("@resourceSecurity.canManageRecurring(#id, principal)")
  public ResponseEntity<RecurringSlotResponse> update(
      @PathVariable Long id,
      @RequestParam(required = false) LocalDate from,
      @Valid @RequestBody RecurringSlotRequest request) {
    return ResponseEntity.ok(scheduleService.updateRecurring(id, request, from));
  }

  /**
   * Removes a class from the recurring week from a day ({@code MANAGE_SCHEDULE}).
   *
   * @param id The row.
   * @param from First day without the class (today by default).
   * @return No content.
   */
  @Operation(summary = "Remove a class from the recurring week from a day")
  @DeleteMapping("/recurring-slots/{id}")
  @PreAuthorize("@resourceSecurity.canManageRecurring(#id, principal)")
  public ResponseEntity<Void> delete(
      @PathVariable Long id, @RequestParam(required = false) LocalDate from) {
    scheduleService.deleteRecurring(id, from);
    return ResponseEntity.noContent().build();
  }
}
