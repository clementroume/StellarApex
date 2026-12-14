package apex.stellar.antares.service;

import apex.stellar.antares.dto.NotificationResponse;
import apex.stellar.antares.model.Gym;
import apex.stellar.antares.model.Notification;
import apex.stellar.antares.model.NotificationKind;
import apex.stellar.antares.model.User;
import apex.stellar.antares.repository.jpa.GymRepository;
import apex.stellar.antares.repository.jpa.NotificationRepository;
import apex.stellar.antares.repository.jpa.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The notification centre of the platform (D307): writes one in-app notification per recipient
 * from the events of the other services, mails it when the user allows it (D297), lists and marks
 * them read, and purges them after 90 days.
 *
 * <p>No e-mail goes to an unverified address, to a demo account or to a user who turned the
 * planning e-mails off; the in-app copy is written anyway.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class NotificationService {

  /** How long a notification is kept. */
  static final Duration RETENTION = Duration.ofDays(90);

  /** Notifications returned per page. */
  static final int MAX_PAGE = 50;

  private final NotificationRepository notificationRepository;
  private final UserRepository userRepository;
  private final GymRepository gymRepository;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  /**
   * Writes a notification and asks for its e-mail. A user deleted since the fact gets nothing.
   *
   * @param eventId The event it comes from.
   * @param userId The recipient.
   * @param kind What it tells.
   * @param gymId The box, or null.
   * @param data The facts.
   * @param link Sirius path to open, or null.
   */
  public void record(
      UUID eventId,
      Long userId,
      NotificationKind kind,
      Long gymId,
      Map<String, Object> data,
      String link) {
    User user = userRepository.findById(userId).orElse(null);
    if (user == null) {
      log.debug("Notification {} dropped: user {} is gone", kind, userId);
      return;
    }
    notificationRepository.save(
        Notification.builder()
            .userId(userId)
            .kind(kind)
            .gymId(gymId)
            .data(data)
            .link(link)
            .createdAt(clock.instant())
            .sourceEventId(eventId)
            .build());
    if (mailed(user)) {
      String gymName =
          gymId == null ? null : gymRepository.findById(gymId).map(Gym::getName).orElse(null);
      events.publishEvent(
          new NotificationMail(
              kind, user.getEmail(), user.getLocale(), user.getFirstName(), gymName, data, link));
    }
  }

  /**
   * A page of the caller's notifications, newest first.
   *
   * @param userId The caller.
   * @param before The last id of the previous page, or null for the first page.
   * @param limit Page size (1 to 50).
   * @return The notifications.
   */
  @Transactional(readOnly = true)
  public List<NotificationResponse> list(Long userId, Long before, int limit) {
    List<Notification> page =
        notificationRepository.findPage(
            userId,
            before == null ? Long.MAX_VALUE : before,
            PageRequest.of(0, Math.clamp(limit, 1, MAX_PAGE)));
    Map<Long, String> gymNames =
        gymRepository
            .findAllById(
                page.stream().map(Notification::getGymId).filter(Objects::nonNull).distinct().toList())
            .stream()
            .collect(Collectors.toMap(Gym::getId, Gym::getName, (a, b) -> a));
    return page.stream()
        .map(
            n ->
                new NotificationResponse(
                    n.getId(),
                    n.getKind(),
                    n.getGymId(),
                    n.getGymId() == null ? null : gymNames.get(n.getGymId()),
                    n.getData(),
                    n.getLink(),
                    n.getCreatedAt(),
                    n.getReadAt() != null))
        .toList();
  }

  /**
   * @param userId The caller.
   * @return Their unread notifications.
   */
  @Transactional(readOnly = true)
  public long unreadCount(Long userId) {
    return notificationRepository.countByUserIdAndReadAtIsNull(userId);
  }

  /**
   * Marks the caller's notifications read: some, or all.
   *
   * @param userId The caller.
   * @param ids The notifications (others' ids are ignored).
   * @param all Every notification.
   * @return Their unread notifications left.
   */
  public long markRead(Long userId, Collection<Long> ids, boolean all) {
    Instant now = clock.instant();
    if (all) {
      notificationRepository.markAllRead(userId, now);
    } else if (ids != null && !ids.isEmpty()) {
      notificationRepository.markRead(userId, ids, now);
    }
    return notificationRepository.countByUserIdAndReadAtIsNull(userId);
  }

  /** Deletes the notifications past the retention, once a day on one instance. */
  @Scheduled(cron = "${application.notifications.purge-cron:0 41 3 * * *}")
  public void purge() {
    if (!notificationRepository.tryLockTask("antares.notifications.purge")) {
      return;
    }
    int deleted = notificationRepository.deleteCreatedBefore(clock.instant().minus(RETENTION));
    if (deleted > 0) {
      log.info("Notifications purged: {}", deleted);
    }
  }

  /**
   * The facts of an event payload kept in the notification: everything but the recipient and the
   * box (stored apart).
   *
   * @param payload The payload as a map.
   * @return The data.
   */
  public static Map<String, Object> dataOf(Map<String, Object> payload) {
    Map<String, Object> data = new LinkedHashMap<>(payload);
    data.remove("userId");
    data.remove("gymId");
    data.values().removeIf(Objects::isNull);
    return data;
  }

  private static boolean mailed(User user) {
    return user.isPlanningEmails() && user.isEmailVerified() && !user.isDemo();
  }
}
