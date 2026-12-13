package apex.stellar.sol.problem;

/**
 * Thrown when a request conflicts with the current state of the resource (e.g. an e-mail
 * already in use, a WOD locked by its scores).
 *
 * <p>This results in an HTTP 409 Conflict status ({@link BaseExceptionHandler}).
 */
public class DataConflictException extends RuntimeException {

  private final String messageKey;
  private final transient Object[] args;

  /**
   * Constructs a new DataConflictException.
   *
   * @param messageKey The key for the i18n error message (e.g., "error.email.in.use").
   * @param args Optional arguments to be formatted into the message (e.g., the ID).
   */
  public DataConflictException(String messageKey, Object... args) {
    super(messageKey);
    this.messageKey = messageKey;
    this.args = args;
  }

  /**
   * Returns the message key.
   *
   * @return The key for the i18n error message.
   */
  public String getMessageKey() {
    return messageKey;
  }

  /**
   * Returns the message arguments.
   *
   * @return The arguments formatted into the message.
   */
  public Object[] getArgs() {
    return args;
  }
}
