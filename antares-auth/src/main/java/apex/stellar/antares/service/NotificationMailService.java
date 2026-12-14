package apex.stellar.antares.service;

import apex.stellar.antares.model.NotificationKind;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

/**
 * Sends the notification e-mails (D297) after the transaction that wrote the notification commits,
 * asynchronously, through the SMTP server of the account e-mails. A failure is logged without the
 * address and never retried: the in-app notification stays.
 *
 * <p>Texts come from {@code messages*.properties} ({@code mail.notification.*}), in the recipient's
 * language, into {@code templates/mail/notification.html}, with a plain-text alternative. Days and
 * times are the box's local ones, written as sent. No tracking: no image, no rewritten link.
 */
@Slf4j
@Service
public class NotificationMailService {

  private final JavaMailSender mailSender;
  private final TemplateEngine templateEngine;
  private final MessageSource messageSource;
  private final String from;
  private final String frontendUrl;

  /**
   * Creates the service.
   *
   * @param mailSender The SMTP sender.
   * @param templateEngine Thymeleaf, for the HTML body.
   * @param messageSource The translated texts.
   * @param from The sender address ({@code application.mail.from}).
   * @param frontendUrl The Sirius base URL used in links.
   */
  public NotificationMailService(
      JavaMailSender mailSender,
      TemplateEngine templateEngine,
      MessageSource messageSource,
      @Value("${application.mail.from}") String from,
      @Value("${application.frontend.url}") String frontendUrl) {
    this.mailSender = mailSender;
    this.templateEngine = templateEngine;
    this.messageSource = messageSource;
    this.from = from;
    this.frontendUrl = frontendUrl;
  }

  /**
   * Sends a notification e-mail once the transaction that asked for it commits.
   *
   * @param mail The e-mail to send.
   */
  @Async
  @TransactionalEventListener(fallbackExecution = true)
  public void send(NotificationMail mail) {
    try {
      mailSender.send(build(mail));
      log.info("Notification e-mail {} sent", mail.kind());
    } catch (MessagingException | RuntimeException e) {
      log.error("Notification e-mail {} could not be sent: {}", mail.kind(), e.getMessage());
    }
  }

  /**
   * Builds the MIME message (HTML with a plain-text alternative).
   *
   * @param mail The e-mail to send.
   * @return The message.
   * @throws MessagingException If the message cannot be built.
   */
  MimeMessage build(NotificationMail mail) throws MessagingException {
    MailContent content = content(mail);
    MimeMessage message = mailSender.createMimeMessage();
    MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
    helper.setFrom(from);
    helper.setTo(mail.to());
    helper.setSubject(content.subject());
    helper.setText(content.plain(), content.html());
    return message;
  }

  /**
   * The texts of a notification e-mail.
   *
   * @param mail The e-mail.
   * @return Subject, plain text and HTML.
   */
  MailContent content(NotificationMail mail) {
    Locale locale = Locale.forLanguageTag(mail.locale() == null ? "en" : mail.locale());
    Map<String, Object> data = mail.data();
    String prefix = "mail.notification." + mail.kind().name();
    String track = String.valueOf(data.getOrDefault("trackName", ""));
    String day = day(data.get("date"), locale);
    String time = time(data.get("startTime"), locale);
    String gym = mail.gymName() == null ? "" : mail.gymName();
    Object[] facts = {track, day, time, gym};

    List<String> lines = new ArrayList<>();
    boolean waitlisted = Boolean.TRUE.equals(data.get("waitlisted"));
    lines.add(text(prefix + (waitlisted ? ".introWaitlisted" : ".intro"), locale, facts));
    if (mail.kind() == NotificationKind.BOOKING_PROMOTED) {
      Object cancelUntil = data.get("cancelUntil");
      lines.add(
          cancelUntil == null
              ? text(prefix + ".cancelFree", locale)
              : text(prefix + ".cancelUntil", locale, dateTime(cancelUntil, locale)));
      if (data.get("withdrawn") instanceof List<?> withdrawn && !withdrawn.isEmpty()) {
        lines.add(text(prefix + ".withdrawn", locale, classes(withdrawn, locale)));
      }
    }
    if (data.get("note") instanceof String note && !note.isBlank()) {
      lines.add(text(prefix + ".note", locale, note));
    }

    String name = mail.firstName() == null ? "" : mail.firstName().trim();
    String link = mail.link() == null ? frontendUrl : frontendUrl + mail.link();
    Context context = new Context(locale);
    String subject = text(prefix + ".subject", locale, facts);
    context.setVariable("lang", locale.getLanguage());
    context.setVariable("subject", subject);
    context.setVariable("greeting", text("mail.greeting", locale, name));
    context.setVariable("lines", lines);
    context.setVariable("action", text("mail.notification.action", locale));
    context.setVariable("link", link);
    context.setVariable("footer", text("mail.notification.footer", locale));
    context.setVariable("fallback", text("mail.linkFallback", locale));
    context.setVariable("signature", text("mail.signature", locale));
    List<String> plain = new ArrayList<>();
    plain.add(text("mail.greeting", locale, name));
    plain.addAll(lines);
    plain.add(text("mail.notification.action", locale) + ":\n" + link);
    plain.add(text("mail.notification.footer", locale));
    plain.add(text("mail.signature", locale));
    return new MailContent(
        subject,
        String.join("\n\n", plain),
        templateEngine.process("mail/notification", context));
  }

  private String classes(List<?> refs, Locale locale) {
    List<String> names = new ArrayList<>();
    for (Object ref : refs) {
      if (ref instanceof Map<?, ?> map) {
        names.add(
            text(
                "mail.notification.class",
                locale,
                String.valueOf(map.get("trackName")),
                day(map.get("date"), locale),
                time(map.get("startTime"), locale)));
      }
    }
    return String.join(", ", names);
  }

  private static String day(Object value, Locale locale) {
    if (value == null) {
      return "";
    }
    return LocalDate.parse(value.toString())
        .format(DateTimeFormatter.ofPattern("EEEE d MMMM", locale));
  }

  private static String time(Object value, Locale locale) {
    if (value == null) {
      return "";
    }
    return LocalTime.parse(value.toString())
        .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale));
  }

  private static String dateTime(Object value, Locale locale) {
    LocalDateTime at = LocalDateTime.parse(value.toString());
    return day(at.toLocalDate(), locale) + " " + time(at.toLocalTime(), locale);
  }

  private String text(String key, Locale locale, Object... args) {
    return messageSource.getMessage(key, args, locale);
  }

  /**
   * The texts of one e-mail.
   *
   * @param subject The subject.
   * @param plain The plain-text body.
   * @param html The HTML body.
   */
  record MailContent(String subject, String plain, String html) {}
}
