package apex.stellar.antares.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import apex.stellar.antares.config.BaseIntegrationTest;
import apex.stellar.antares.model.Gym;
import apex.stellar.antares.model.Gym.GymStatus;
import apex.stellar.antares.model.Notification;
import apex.stellar.antares.model.NotificationKind;
import apex.stellar.antares.model.User;
import apex.stellar.antares.repository.jpa.GymRepository;
import apex.stellar.antares.repository.jpa.NotificationRepository;
import apex.stellar.antares.service.NotificationService;
import apex.stellar.sol.events.EventEnvelope;
import apex.stellar.sol.events.EventHandler;
import apex.stellar.sol.events.contract.BookingPromoted;
import apex.stellar.sol.events.contract.EventTypes;
import apex.stellar.sol.events.contract.PlaceFreedForMember;
import apex.stellar.sol.events.contract.SlotCancelledForMember;
import jakarta.mail.internet.MimeMessage;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/** Lot G, PR 3: the notification centre fed by Rigel's events (D296-D297, D307). */
class NotificationIT extends BaseIntegrationTest {

  private static final String PASSWORD = "password123";
  private static final LocalDate DAY = LocalDate.of(2026, 12, 16);

  @Autowired private List<EventHandler> handlers;
  @Autowired private GymRepository gymRepository;
  @Autowired private NotificationRepository notificationRepository;
  @Autowired private NotificationService notificationService;

  private Gym gym;
  private User alice;
  private Cookie[] aliceCookies;

  @BeforeEach
  void setUp() throws Exception {
    gym =
        gymRepository.save(
            Gym.builder()
                .name("Notif Box")
                .status(GymStatus.ACTIVE)
                .enrollmentCode("NOTIF1")
                .isAutoSubscription(false)
                .build());
    aliceCookies = registerAndLogin("alice.notif@example.com", PASSWORD);
    alice = userRepository.findByEmail("alice.notif@example.com").orElseThrow();
  }

  private void deliver(String type, Object payload) {
    EventHandler handler =
        handlers.stream().filter(h -> h.type().equals(type)).findFirst().orElseThrow();
    handler.handle(
        new EventEnvelope(
            UUID.randomUUID(), type, 1, Instant.now(), "rigel", jsonMapper.valueToTree(payload)));
  }

  private BookingPromoted promoted(long userId) {
    return new BookingPromoted(
        userId,
        gym.getId(),
        42L,
        DAY,
        LocalTime.of(18, 0),
        "WOD",
        LocalDateTime.of(2026, 12, 16, 16, 0),
        List.of(new BookingPromoted.ClassRef(43L, DAY, LocalTime.of(18, 30), "Haltéro")));
  }

  /** The planning e-mails sent so far (the registration also mails a verification link). */
  private List<MimeMessage> planningMails(String subjectPart) throws Exception {
    List<MimeMessage> sent =
        mockingDetails(mailSender).getInvocations().stream()
            .filter(i -> i.getMethod().getName().equals("send"))
            .map(i -> (MimeMessage) i.getArgument(0))
            .toList();
    List<MimeMessage> matching = new java.util.ArrayList<>();
    for (MimeMessage message : sent) {
      if (message.getSubject() != null && message.getSubject().contains(subjectPart)) {
        matching.add(message);
      }
    }
    return matching;
  }

  /** Waits for the asynchronous e-mail (sent after the commit). */
  private List<MimeMessage> awaitMails(String subjectPart) throws Exception {
    long until = System.currentTimeMillis() + 5000;
    List<MimeMessage> mails = planningMails(subjectPart);
    while (mails.isEmpty() && System.currentTimeMillis() < until) {
      Thread.sleep(50);
      mails = planningMails(subjectPart);
    }
    return mails;
  }

  @Test
  @DisplayName("a place obtained: in-app notification with the box name, e-mail in the user's language")
  void promotedIsWrittenAndMailed() throws Exception {
    deliver(EventTypes.BOOKING_PROMOTED, promoted(alice.getId()));

    mockMvc
        .perform(get("/antares/notifications/me/unread-count").cookie(aliceCookies))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.unread").value(1));
    mockMvc
        .perform(get("/antares/notifications/me").cookie(aliceCookies))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].kind").value("BOOKING_PROMOTED"))
        .andExpect(jsonPath("$[0].gymName").value("Notif Box"))
        .andExpect(jsonPath("$[0].link").value("/box/schedule/classes/42"))
        .andExpect(jsonPath("$[0].data.trackName").value("WOD"))
        .andExpect(jsonPath("$[0].data.slotId").value(42))
        .andExpect(jsonPath("$[0].data.withdrawn[0].trackName").value("Haltéro"))
        .andExpect(jsonPath("$[0].data.userId").doesNotExist())
        .andExpect(jsonPath("$[0].read").value(false));

    List<MimeMessage> mails = awaitMails("You got a place");
    assertThat(mails).hasSize(1);
    String body = mails.getFirst().getContent().toString();
    assertThat(mails.getFirst().getSubject()).contains("WOD").contains("Wednesday 16 December");
    assertThat(mails.getFirst().getAllRecipients()[0].toString())
        .isEqualTo("alice.notif@example.com");
    assertThat(body).isNotBlank();
  }

  @Test
  @DisplayName("no planning e-mail when turned off, unverified or demo; the in-app copy stays")
  void mailsFollowTheUserAndTheAddress() throws Exception {
    mockMvc
        .perform(
            patch("/antares/users/me/preferences")
                .with(csrf())
                .cookie(aliceCookies)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"locale\": \"fr\", \"theme\": \"light\", \"planningEmails\": false}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.planningEmails").value(false));
    registerUnverified("bob.notif@example.com", PASSWORD);
    User bob = userRepository.findByEmail("bob.notif@example.com").orElseThrow();

    deliver(
        EventTypes.SLOT_CANCELLED_FOR_MEMBER,
        new SlotCancelledForMember(
            alice.getId(), gym.getId(), 42L, DAY, LocalTime.of(18, 0), "WOD", "Coach malade", false));
    deliver(
        EventTypes.PLACE_FREED,
        new PlaceFreedForMember(bob.getId(), gym.getId(), 42L, DAY, LocalTime.of(18, 0), "WOD"));

    assertThat(notificationRepository.countByUserIdAndReadAtIsNull(alice.getId())).isEqualTo(1);
    assertThat(notificationRepository.countByUserIdAndReadAtIsNull(bob.getId())).isEqualTo(1);
    verify(mailSender, after(1000).atLeast(0)).send(any(MimeMessage.class));
    assertThat(planningMails("Cours annulé")).isEmpty();
    assertThat(planningMails("Class cancelled")).isEmpty();
    assertThat(planningMails("place freed")).isEmpty();

    // Back on: the next notice is mailed, in French
    mockMvc
        .perform(
            patch("/antares/users/me/preferences")
                .with(csrf())
                .cookie(aliceCookies)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"locale\": \"fr\", \"theme\": \"light\", \"planningEmails\": true}"))
        .andExpect(jsonPath("$.planningEmails").value(true));
    deliver(
        EventTypes.SLOT_CANCELLED_FOR_MEMBER,
        new SlotCancelledForMember(
            alice.getId(), gym.getId(), 44L, DAY, LocalTime.of(19, 0), "WOD", "Coach malade", false));
    List<MimeMessage> mails = awaitMails("Cours annulé");
    assertThat(mails).hasSize(1);
    assertThat(mails.getFirst().getSubject()).contains("mercredi 16 décembre").contains("19:00");
  }

  @Test
  @DisplayName("read marks: one's own only, or all; refused to a missing body")
  void markRead() throws Exception {
    registerAndLogin("carol.notif@example.com", PASSWORD);
    User carol = userRepository.findByEmail("carol.notif@example.com").orElseThrow();
    deliver(EventTypes.BOOKING_PROMOTED, promoted(alice.getId()));
    deliver(EventTypes.BOOKING_PROMOTED, promoted(alice.getId()));
    deliver(EventTypes.BOOKING_PROMOTED, promoted(carol.getId()));
    Long carolsId =
        notificationRepository.findAll().stream()
            .filter(n -> n.getUserId().equals(carol.getId()))
            .findFirst()
            .orElseThrow()
            .getId();
    Long alicesFirst =
        notificationRepository.findAll().stream()
            .filter(n -> n.getUserId().equals(alice.getId()))
            .map(Notification::getId)
            .min(Long::compare)
            .orElseThrow();

    // Carol's id is ignored for Alice
    mockMvc
        .perform(
            post("/antares/notifications/me/read")
                .with(csrf())
                .cookie(aliceCookies)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"ids\": [" + alicesFirst + ", " + carolsId + "]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.unread").value(1));
    assertThat(notificationRepository.countByUserIdAndReadAtIsNull(carol.getId())).isEqualTo(1);

    // Pages by cursor, newest first
    mockMvc
        .perform(get("/antares/notifications/me?limit=1").cookie(aliceCookies))
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].read").value(false));
    mockMvc
        .perform(
            get("/antares/notifications/me?limit=5&before=" + (alicesFirst + 1))
                .cookie(aliceCookies))
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].id").value(alicesFirst))
        .andExpect(jsonPath("$[0].read").value(true));

    mockMvc
        .perform(
            post("/antares/notifications/me/read")
                .with(csrf())
                .cookie(aliceCookies)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"all\": true}"))
        .andExpect(jsonPath("$.unread").value(0));
    mockMvc
        .perform(get("/antares/notifications/me/unread-count"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("a deleted user gets nothing; notifications older than 90 days are purged")
  void deletedUsersAndPurge() {
    deliver(EventTypes.BOOKING_PROMOTED, promoted(999_999L));
    assertThat(notificationRepository.count()).isZero();

    notificationRepository.save(
        Notification.builder()
            .userId(alice.getId())
            .kind(NotificationKind.PLACE_FREED)
            .gymId(gym.getId())
            .data(Map.of("slotId", 1))
            .createdAt(Instant.now().minus(91, ChronoUnit.DAYS))
            .sourceEventId(UUID.randomUUID())
            .build());
    deliver(EventTypes.BOOKING_PROMOTED, promoted(alice.getId()));
    notificationService.purge();
    assertThat(notificationRepository.findAll())
        .extracting(Notification::getKind)
        .containsExactly(NotificationKind.BOOKING_PROMOTED);
  }
}
