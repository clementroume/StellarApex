package apex.stellar.rigel.exception;

/**
 * A booking cannot be made or changed now (409): class full, not open yet, started, cancelled, or
 * overlapping another class of the member. The ProblemDetail carries a stable {@code code} Sirius
 * reads.
 */
public class BookingRefusedException extends RuntimeException {

  private final String code;
  private final String messageKey;

  /**
   * @param code Stable code ({@code CLASS_FULL}, {@code BOOKING_NOT_OPEN}...).
   * @param messageKey The message key.
   */
  public BookingRefusedException(String code, String messageKey) {
    super(code);
    this.code = code;
    this.messageKey = messageKey;
  }

  /**
   * @return The stable code.
   */
  public String getCode() {
    return code;
  }

  /**
   * @return The message key.
   */
  public String getMessageKey() {
    return messageKey;
  }
}
