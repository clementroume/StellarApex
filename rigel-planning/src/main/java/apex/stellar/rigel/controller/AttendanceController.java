package apex.stellar.rigel.controller;

import apex.stellar.rigel.dto.AttendanceStatsResponse;
import apex.stellar.rigel.dto.MemberAttendanceResponse;
import apex.stellar.rigel.dto.MemberPlanningResponse;
import apex.stellar.rigel.dto.MyAttendanceResponse;
import apex.stellar.rigel.service.AttendanceService;
import apex.stellar.sol.identity.StellarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Attendance of a box and of its members (lot G, D298-D299): facts computed when read. */
@RestController
@RequestMapping("/rigel")
@RequiredArgsConstructor
@Tag(name = "Attendance", description = "Attendance statistics and member planning sheets")
public class AttendanceController {

  private final AttendanceService attendanceService;

  /**
   * A box's attendance over a period: staff of any role (D298).
   *
   * @param gymId The box.
   * @param from First day.
   * @param to Last day (92 days at most).
   * @return Totals, per track, per class time and per week.
   */
  @Operation(summary = "Get a box's attendance statistics")
  @GetMapping("/gyms/{gymId}/stats")
  @PreAuthorize("@planningSecurity.isStaff(#gymId, principal)")
  public ResponseEntity<AttendanceStatsResponse> stats(
      @PathVariable Long gymId,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
    return ResponseEntity.ok(attendanceService.stats(gymId, from, to));
  }

  /**
   * Each usable member's attendance over a period: staff of any role (D298).
   *
   * @param gymId The box.
   * @param from First day.
   * @param to Last day (92 days at most).
   * @return One row per member, the longest without a class first.
   */
  @Operation(summary = "Get each member's attendance")
  @GetMapping("/gyms/{gymId}/stats/members")
  @PreAuthorize("@planningSecurity.isStaff(#gymId, principal)")
  public ResponseEntity<List<MemberAttendanceResponse>> members(
      @PathVariable Long gymId,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
    return ResponseEntity.ok(attendanceService.members(gymId, from, to));
  }

  /**
   * A member's planning sheet: staff of any role (D298).
   *
   * @param gymId The box.
   * @param userId The member.
   * @return Their recent and coming classes, their missed classes.
   */
  @Operation(summary = "Get a member's planning sheet")
  @GetMapping("/gyms/{gymId}/members/{userId}/planning")
  @PreAuthorize("@planningSecurity.isStaff(#gymId, principal)")
  public ResponseEntity<MemberPlanningResponse> sheet(
      @PathVariable Long gymId, @PathVariable Long userId) {
    return ResponseEntity.ok(attendanceService.sheet(gymId, userId));
  }

  /**
   * The caller's attendance week by week, every box (D299).
   *
   * @param weeks Weeks shown, the current one included (1 to 26).
   * @param principal The caller.
   * @return One entry per box where they booked.
   */
  @Operation(summary = "Get my attendance summary")
  @GetMapping("/bookings/me/summary")
  public ResponseEntity<List<MyAttendanceResponse>> mySummary(
      @RequestParam(defaultValue = "8") int weeks,
      @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(attendanceService.mySummary(weeks, principal));
  }
}
