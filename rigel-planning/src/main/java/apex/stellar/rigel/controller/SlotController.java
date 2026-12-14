package apex.stellar.rigel.controller;

import apex.stellar.rigel.dto.AttendanceRequest;
import apex.stellar.rigel.dto.BookingRequest;
import apex.stellar.rigel.dto.SessionLinkRequest;
import apex.stellar.rigel.dto.SlotCancelRequest;
import apex.stellar.rigel.dto.SlotDetailResponse;
import apex.stellar.rigel.dto.SlotRequest;
import apex.stellar.rigel.dto.SlotResponse;
import apex.stellar.rigel.dto.SlotUpdateRequest;
import apex.stellar.rigel.service.BookingService;
import apex.stellar.rigel.service.SlotService;
import apex.stellar.sol.identity.StellarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Dated classes, bookings and attendance (D265, D266, D276). */
@RestController
@RequestMapping("/rigel")
@RequiredArgsConstructor
@Tag(name = "Classes", description = "Dated classes, bookings and attendance")
public class SlotController {

  private final SlotService slotService;
  private final BookingService bookingService;

  /**
   * Lists a box's classes over local days, 31 at most (members of the box).
   *
   * @param gymId The box.
   * @param from First day.
   * @param to Last day.
   * @param principal The caller.
   * @return The classes, with places taken and the caller's booking.
   */
  @Operation(summary = "List the classes of a box over a period")
  @GetMapping("/gyms/{gymId}/slots")
  @PreAuthorize("@planningSecurity.canRead(#gymId, principal)")
  public ResponseEntity<List<SlotResponse>> list(
      @PathVariable Long gymId,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(slotService.list(gymId, from, to, principal));
  }

  /**
   * A class (members of the box); who is booked for staff only (D282).
   *
   * @param id The class.
   * @param principal The caller.
   * @return Its detail.
   */
  @Operation(summary = "Get a class")
  @GetMapping("/slots/{id}")
  @PreAuthorize("@resourceSecurity.canReadSlot(#id, principal)")
  public ResponseEntity<SlotDetailResponse> get(
      @PathVariable Long id, @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(slotService.detail(id, principal));
  }

  /**
   * Adds a one-off class ({@code MANAGE_SCHEDULE}).
   *
   * @param gymId The box.
   * @param request The class.
   * @param principal The caller.
   * @return The class.
   */
  @Operation(summary = "Add a one-off class")
  @PostMapping("/gyms/{gymId}/slots")
  @PreAuthorize("@planningSecurity.canManage(#gymId, principal)")
  public ResponseEntity<SlotResponse> create(
      @PathVariable Long gymId,
      @Valid @RequestBody SlotRequest request,
      @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(slotService.create(gymId, request, principal));
  }

  /**
   * Changes one class: time, duration, capacity before it starts; coach and note at any time
   * ({@code MANAGE_SCHEDULE}).
   *
   * @param id The class.
   * @param request The changes.
   * @param principal The caller.
   * @return The class.
   */
  @Operation(summary = "Change one class")
  @PatchMapping("/slots/{id}")
  @PreAuthorize("@resourceSecurity.canManageSlot(#id, principal)")
  public ResponseEntity<SlotResponse> update(
      @PathVariable Long id,
      @Valid @RequestBody SlotUpdateRequest request,
      @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(slotService.update(id, request, principal));
  }

  /**
   * Cancels a class before it starts, with its bookings ({@code MANAGE_SCHEDULE}).
   *
   * @param id The class.
   * @param request Why (optional).
   * @param principal The caller.
   * @return The class.
   */
  @Operation(summary = "Cancel a class")
  @PostMapping("/slots/{id}/cancel")
  @PreAuthorize("@resourceSecurity.canManageSlot(#id, principal)")
  public ResponseEntity<SlotResponse> cancel(
      @PathVariable Long id,
      @Valid @RequestBody(required = false) SlotCancelRequest request,
      @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(
        slotService.cancel(id, request == null ? null : request.note(), principal));
  }

  /**
   * Deletes a one-off class nobody booked ({@code MANAGE_SCHEDULE}; 409 otherwise: cancel it).
   *
   * @param id The class.
   * @return No content.
   */
  @Operation(summary = "Delete an unbooked one-off class")
  @DeleteMapping("/slots/{id}")
  @PreAuthorize("@resourceSecurity.canManageSlot(#id, principal)")
  public ResponseEntity<Void> delete(@PathVariable Long id) {
    slotService.delete(id);
    return ResponseEntity.noContent().build();
  }

  /**
   * Links a class to a session by hand, or back to the automatic link ({@code WOD_WRITE}).
   *
   * @param id The class.
   * @param request The session, none, or automatic.
   * @param principal The caller.
   * @return The class.
   */
  @Operation(summary = "Link a class to a session")
  @PutMapping("/slots/{id}/session")
  @PreAuthorize("@resourceSecurity.canLinkSlot(#id, principal)")
  public ResponseEntity<SlotResponse> link(
      @PathVariable Long id,
      @RequestBody SessionLinkRequest request,
      @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(slotService.link(id, request, principal));
  }

  /**
   * Books a class: for oneself (member of the box), or for a member ({@code userId}, staff).
   *
   * @param id The class.
   * @param request Who (empty body: oneself).
   * @param principal The caller.
   * @return The class.
   */
  @Operation(summary = "Book a class")
  @PostMapping("/slots/{id}/bookings")
  @PreAuthorize("@resourceSecurity.canReadSlot(#id, principal)")
  public ResponseEntity<SlotDetailResponse> book(
      @PathVariable Long id,
      @RequestBody(required = false) BookingRequest request,
      @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(
        bookingService.book(id, request == null ? null : request.userId(), principal));
  }

  /**
   * Cancels a booking: one's own before the class starts, anyone's for staff.
   *
   * @param id The class.
   * @param userId The member.
   * @param principal The caller.
   * @return The class.
   */
  @Operation(summary = "Cancel a booking")
  @DeleteMapping("/slots/{id}/bookings/{userId}")
  @PreAuthorize("@resourceSecurity.canReadSlot(#id, principal)")
  public ResponseEntity<SlotDetailResponse> cancelBooking(
      @PathVariable Long id,
      @PathVariable Long userId,
      @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(bookingService.cancel(id, userId, principal));
  }

  /**
   * Takes attendance of a started class (staff of any role).
   *
   * @param id The class.
   * @param userId The member.
   * @param request PRESENT or ABSENT.
   * @param principal The caller.
   * @return The class.
   */
  @Operation(summary = "Take attendance")
  @PutMapping("/slots/{id}/bookings/{userId}/attendance")
  @PreAuthorize("@resourceSecurity.canReadSlot(#id, principal)")
  public ResponseEntity<SlotDetailResponse> attendance(
      @PathVariable Long id,
      @PathVariable Long userId,
      @Valid @RequestBody AttendanceRequest request,
      @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(
        bookingService.attendance(id, userId, request.attendance(), principal));
  }

  /**
   * The caller's bookings over local days, every box, 31 days at most.
   *
   * @param from First day.
   * @param to Last day.
   * @param principal The caller.
   * @return Their classes.
   */
  @Operation(summary = "List my bookings")
  @GetMapping("/bookings/me")
  public ResponseEntity<List<SlotResponse>> mine(
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(bookingService.mine(from, to, principal));
  }
}
