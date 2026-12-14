package apex.stellar.rigel.exception;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A booking cannot be made or changed now (409): class full, not open yet, started, cancelled, or
 * overlapping another class of the member. The ProblemDetail carries a stable {@code code} Sirius
 * reads.
 */
public class BookingRefusedException extends RuntimeException {

  private final String code;
  private final String messageKey;
  private final transient Object[] args;
  private final transient Map<String, Object> properties;

  /**
   * @param code Stable code ({@code CLASS_FULL}, {@code BOOKING_NOT_OPEN}...).
   * @param messageKey The message key.
   */
  public BookingRefusedException(String code, String messageKey) {
    this(code, messageKey, Map.of());
  }

  /**
   * @param code Stable code.
   * @param messageKey The message key.
   * @param properties Extra ProblemDetail properties (e.g. {@code blockedUntil}), also the message
   *     arguments in their order.
   */
  public BookingRefusedException(String code, String messageKey, Map<String, Object> properties) {
    super(code);
    this.code = code;
    this.messageKey = messageKey;
    this.properties = Collections.unmodifiableMap(new LinkedHashMap<>(properties));
    this.args = properties.values().toArray();
  }

  /**
   * @return The message arguments.
   */
  public Object[] getArgs() {
    return args.clone();
  }

  /**
   * @return Extra ProblemDetail properties.
   */
  public Map<String, Object> getProperties() {
    return properties;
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
