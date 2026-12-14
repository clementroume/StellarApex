package apex.stellar.rigel.exception;

/** A planning request breaks a rule of the domain (400), with a message key. */
public class InvalidPlanningException extends RuntimeException {

  private final String messageKey;
  private final transient Object[] args;

  /**
   * @param messageKey The message key ({@code messages*.properties}).
   * @param args Its arguments.
   */
  public InvalidPlanningException(String messageKey, Object... args) {
    super(messageKey);
    this.messageKey = messageKey;
    this.args = args;
  }

  /**
   * @return The message key.
   */
  public String getMessageKey() {
    return messageKey;
  }

  /**
   * @return The message arguments.
   */
  public Object[] getArgs() {
    return args;
  }
}
