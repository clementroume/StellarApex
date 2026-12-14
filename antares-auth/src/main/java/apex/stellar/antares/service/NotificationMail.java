package apex.stellar.antares.service;

import apex.stellar.antares.model.NotificationKind;
import java.util.Map;

/**
 * A notification e-mail to send once the transaction that wrote the notification commits (see
 * {@link NotificationMailService}).
 *
 * @param kind What it tells.
 * @param to The recipient address.
 * @param locale The recipient's language ("fr", "en").
 * @param firstName The recipient's first name, for the greeting.
 * @param gymName The box's name, or null.
 * @param data The facts of the notification.
 * @param link Sirius path to open, or null.
 */
public record NotificationMail(
    NotificationKind kind,
    String to,
    String locale,
    String firstName,
    String gymName,
    Map<String, Object> data,
    String link) {

  /** Keeps the address out of logs and debuggers. */
  @Override
  public String toString() {
    return "NotificationMail{kind=" + kind + "}";
  }
}
