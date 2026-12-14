package apex.stellar.antares.model;

/**
 * What a notification tells (D296). Each kind has its texts in Sirius ({@code NOTIFICATIONS.*}) and,
 * for the e-mail, in {@code messages*.properties} ({@code mail.notification.*}).
 */
public enum NotificationKind {
  /** A member waiting got a place in a class. */
  BOOKING_PROMOTED,
  /** A class the member was booked on or waiting for was cancelled. */
  SLOT_CANCELLED,
  /** A place freed in a class the member waits for, after the automatic promotion ended. */
  PLACE_FREED
}
