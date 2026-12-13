package apex.stellar.sol.problem;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.Locale;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.context.NoSuchMessageException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Base of each service's {@code @RestControllerAdvice}: the errors every StellarApex API answers the
 * same way, as RFC 7807 Problem Details with an English title and a localized detail.
 *
 * <ul>
 *   <li>{@link ResourceNotFoundException}: 404;
 *   <li>{@link DataConflictException}: 409;
 *   <li>{@link AccessDeniedException}: 403, detail from the exception message when it is an
 *       {@code error.*} key, else {@code error.access.denied};
 *   <li>any other exception: 500 with {@code error.internal.server}, stack trace logged.
 * </ul>
 *
 * <p>Each service adds its own exceptions and its validation format, and provides the message
 * keys above in its {@code messages*.properties}.
 */
public abstract class BaseExceptionHandler extends ResponseEntityExceptionHandler {

  /** Logger named after the concrete handler, so each service keeps its own log category. */
  protected final Logger log = LoggerFactory.getLogger(getClass());

  /** The service's localized messages. */
  protected final MessageSource messageSource;

  /**
   * Creates the handler.
   *
   * @param messageSource The service's localized messages.
   */
  protected BaseExceptionHandler(MessageSource messageSource) {
    this.messageSource = messageSource;
  }

  /**
   * Handles {@link ResourceNotFoundException}.
   *
   * @param ex The exception containing the error key and arguments.
   * @param request The current HTTP request.
   * @param locale The locale for message translation.
   * @return A {@link ResponseEntity} with status <b>404 Not Found</b>.
   */
  @ApiResponse(
      responseCode = "404",
      description = "Resource Not Found",
      content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
  @ExceptionHandler(ResourceNotFoundException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleNotFound(
      ResourceNotFoundException ex, HttpServletRequest request, Locale locale) {
    log.debug("Resource not found: {}", ex.getMessage());
    String message = getLocalizedMessage(ex.getMessageKey(), ex.getArgs(), locale);
    return createProblemResponse(HttpStatus.NOT_FOUND, "Resource Not Found", message, request);
  }

  /**
   * Handles {@link DataConflictException}.
   *
   * @param ex The exception containing the conflict details.
   * @param request The current HTTP request.
   * @param locale The locale for message translation.
   * @return A {@link ResponseEntity} with status <b>409 Conflict</b>.
   */
  @ApiResponse(
      responseCode = "409",
      description = "Data Conflict (e.g., unique constraint violation)",
      content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
  @ExceptionHandler(DataConflictException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleConflict(
      DataConflictException ex, HttpServletRequest request, Locale locale) {
    log.warn("Data conflict on request [{}]: {}", request.getRequestURI(), ex.getMessage());
    String message = getLocalizedMessage(ex.getMessageKey(), ex.getArgs(), locale);
    return createProblemResponse(HttpStatus.CONFLICT, "Data Conflict", message, request);
  }

  /**
   * Handles {@link AccessDeniedException} when a user lacks the necessary permissions.
   *
   * @param ex The security exception.
   * @param request The current HTTP request.
   * @param locale The locale for message translation.
   * @return A {@link ResponseEntity} with status <b>403 Forbidden</b>.
   */
  @ApiResponse(
      responseCode = "403",
      description = "Access Denied",
      content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
  @ExceptionHandler(AccessDeniedException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleAccessDenied(
      AccessDeniedException ex, HttpServletRequest request, Locale locale) {
    log.warn("Access denied for {}: {}", request.getRequestURI(), ex.getMessage());

    String defaultMessage = getLocalizedMessage("error.access.denied", null, locale);
    String message = defaultMessage;

    if (ex.getMessage() != null && ex.getMessage().startsWith("error.")) {
      message = messageSource.getMessage(ex.getMessage(), null, defaultMessage, locale);
    }

    return createProblemResponse(HttpStatus.FORBIDDEN, "Access Denied", message, request);
  }

  /**
   * Global fallback for unexpected exceptions: logs the stack trace, returns a generic message.
   *
   * @param ex The unexpected exception.
   * @param request The current HTTP request.
   * @param locale The locale for message translation.
   * @return A {@link ResponseEntity} with status <b>500 Internal Server Error</b>.
   */
  @ApiResponse(
      responseCode = "500",
      description = "Unexpected Internal Server Error",
      content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
  @ExceptionHandler(Exception.class)
  public ResponseEntity<@NonNull ProblemDetail> handleGeneric(
      Exception ex, HttpServletRequest request, Locale locale) {
    log.error("Unhandled exception caught for request {}", request.getRequestURI(), ex);
    String message = getLocalizedMessage("error.internal.server", null, locale);
    return createProblemResponse(
        HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error", message, request);
  }

  // --- Helpers ---

  /**
   * Builds a {@link ResponseEntity} holding a standard {@link ProblemDetail}.
   *
   * @param status The HTTP status.
   * @param title The English title.
   * @param detail The localized detail.
   * @param request The current request (its URI becomes the instance).
   * @return The response.
   */
  protected ResponseEntity<@NonNull ProblemDetail> createProblemResponse(
      HttpStatus status, String title, String detail, HttpServletRequest request) {
    ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, detail);
    problemDetail.setTitle(title);
    problemDetail.setInstance(URI.create(request.getRequestURI()));
    return ResponseEntity.status(status).body(problemDetail);
  }

  /**
   * Reads a localized message, falling back to the key itself (logged) when it is missing.
   *
   * @param key The message key.
   * @param args The message arguments, or null.
   * @param locale The locale.
   * @return The message, or the key.
   */
  protected String getLocalizedMessage(String key, Object[] args, Locale locale) {
    try {
      return messageSource.getMessage(key, args, locale);
    } catch (NoSuchMessageException e) {
      log.warn("No message found for key '{}'", key, e);
      return key;
    }
  }
}
