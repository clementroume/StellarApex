package apex.stellar.rigel.exception;

/**
 * Antares cannot answer a question Rigel needs (a gym's zone, a member's role): the request is
 * refused with 503, never authorized by default.
 */
public class AntaresUnavailableException extends RuntimeException {

  /**
   * @param message Technical description, logged only.
   * @param cause The underlying error, or null.
   */
  public AntaresUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
