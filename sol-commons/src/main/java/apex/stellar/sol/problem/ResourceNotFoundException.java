package apex.stellar.sol.problem;

/**
 * Thrown when a requested resource cannot be found (a user, a WOD, a score...).
 *
 * <p>This results in an HTTP 404 Not Found status ({@link BaseExceptionHandler}).
 */
public class ResourceNotFoundException extends RuntimeException {

  private final String messageKey;
  private final transient Object[] args;

  /**
   * Constructs a new ResourceNotFoundException.
   *
   * @param messageKey The key for the i18n error message (e.g., "error.user.not.found.email").
   * @param args Optional arguments to be formatted into the message (e.g., the ID).
   */
  public ResourceNotFoundException(String messageKey, Object... args) {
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
