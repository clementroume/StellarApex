package apex.stellar.antares.controller;

import apex.stellar.antares.dto.NotificationReadRequest;
import apex.stellar.antares.dto.NotificationResponse;
import apex.stellar.antares.dto.UnreadCountResponse;
import apex.stellar.antares.model.User;
import apex.stellar.antares.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The caller's in-app notifications (D307): newest first by pages, the unread count of the bell,
 * marking them read. Only one's own; marking read is refused during a support session.
 */
@RestController
@RequestMapping("/antares/notifications")
@RequiredArgsConstructor
@Tag(name = "Notifications", description = "In-app notifications of the current user.")
public class NotificationController {

  private final NotificationService notificationService;

  /**
   * A page of the caller's notifications.
   *
   * @param before The last id of the previous page (absent: the first page).
   * @param limit Page size (1 to 50, default 20).
   * @param user The caller.
   * @return The notifications, newest first.
   */
  @Operation(summary = "List my notifications")
  @GetMapping("/me")
  public ResponseEntity<List<NotificationResponse>> list(
      @RequestParam(required = false) Long before,
      @RequestParam(defaultValue = "20") int limit,
      @AuthenticationPrincipal User user) {
    return ResponseEntity.ok(notificationService.list(user.getId(), before, limit));
  }

  /**
   * @param user The caller.
   * @return Their unread notifications (the bell).
   */
  @Operation(summary = "Count my unread notifications")
  @GetMapping("/me/unread-count")
  public ResponseEntity<UnreadCountResponse> unreadCount(@AuthenticationPrincipal User user) {
    return ResponseEntity.ok(new UnreadCountResponse(notificationService.unreadCount(user.getId())));
  }

  /**
   * Marks notifications read: some ({@code ids}, one's own only) or all.
   *
   * @param request What to mark.
   * @param user The caller.
   * @return The unread notifications left.
   */
  @Operation(summary = "Mark my notifications read")
  @PostMapping("/me/read")
  public ResponseEntity<UnreadCountResponse> markRead(
      @Valid @RequestBody NotificationReadRequest request, @AuthenticationPrincipal User user) {
    return ResponseEntity.ok(
        new UnreadCountResponse(
            notificationService.markRead(
                user.getId(), request.ids(), Boolean.TRUE.equals(request.all()))));
  }
}
