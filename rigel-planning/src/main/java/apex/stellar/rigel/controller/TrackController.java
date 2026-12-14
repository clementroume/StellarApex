package apex.stellar.rigel.controller;

import apex.stellar.rigel.dto.TrackRequest;
import apex.stellar.rigel.dto.TrackResponse;
import apex.stellar.rigel.service.ScheduleService;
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

/** Tracks of the boxes (D263). */
@RestController
@RequestMapping("/rigel")
@RequiredArgsConstructor
@Tag(name = "Tracks", description = "Lines of classes of a box")
public class TrackController {

  private final ScheduleService scheduleService;

  /**
   * Lists a box's tracks (members of the box).
   *
   * @param gymId The box.
   * @param principal The caller.
   * @return Its tracks not archived.
   */
  @Operation(summary = "List the tracks of a box")
  @GetMapping("/gyms/{gymId}/tracks")
  @PreAuthorize("@planningSecurity.canRead(#gymId, principal)")
  public ResponseEntity<List<TrackResponse>> list(
      @PathVariable Long gymId, @AuthenticationPrincipal StellarPrincipal principal) {
    return ResponseEntity.ok(scheduleService.listTracks(gymId, principal));
  }

  /**
   * Creates a track ({@code MANAGE_SCHEDULE}).
   *
   * @param gymId The box.
   * @param request The track.
   * @return The track created.
   */
  @Operation(summary = "Create a track")
  @PostMapping("/gyms/{gymId}/tracks")
  @PreAuthorize("@planningSecurity.canManage(#gymId, principal)")
  public ResponseEntity<TrackResponse> create(
      @PathVariable Long gymId, @Valid @RequestBody TrackRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(scheduleService.createTrack(gymId, request));
  }

  /**
   * Updates a track ({@code MANAGE_SCHEDULE}).
   *
   * @param id The track.
   * @param request Its values.
   * @return The track.
   */
  @Operation(summary = "Update a track")
  @PutMapping("/tracks/{id}")
  @PreAuthorize("@resourceSecurity.canManageTrack(#id, principal)")
  public ResponseEntity<TrackResponse> update(
      @PathVariable Long id, @Valid @RequestBody TrackRequest request) {
    return ResponseEntity.ok(scheduleService.updateTrack(id, request));
  }

  /**
   * Archives a track with no recurring class left ({@code MANAGE_SCHEDULE}; 409 otherwise).
   *
   * @param id The track.
   * @return No content.
   */
  @Operation(summary = "Archive a track")
  @DeleteMapping("/tracks/{id}")
  @PreAuthorize("@resourceSecurity.canManageTrack(#id, principal)")
  public ResponseEntity<Void> archive(@PathVariable Long id) {
    scheduleService.archiveTrack(id);
    return ResponseEntity.noContent().build();
  }
}
