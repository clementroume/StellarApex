package apex.stellar.antares.exception;

import apex.stellar.sol.problem.BaseExceptionHandler;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.Locale;
import java.util.stream.Collectors;
import org.jspecify.annotations.NonNull;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;

/**
 * Centralized exception handler for the Antares API.
 *
 * <p>This component intercepts exceptions thrown by Controllers and Services to generate
 * standardized HTTP responses compliant with <b>RFC 7807 (Problem Details for HTTP APIs)</b>.
 *
 * <p>Not Found, Conflict, Access Denied and unexpected errors come from {@link
 * BaseExceptionHandler} (shared by the backends); this class adds the account and authentication
 * errors of Antares and its validation format (field errors joined in the detail).
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends BaseExceptionHandler {

  /**
   * Creates the handler.
   *
   * @param messageSource The localized messages.
   */
  public GlobalExceptionHandler(MessageSource messageSource) {
    super(messageSource);
  }

  /**
   * Handles {@link InvalidPasswordException}.
   *
   * <p>Occurs when password validation fails (e.g., mismatch or complexity rules).
   *
   * @param ex The exception details.
   * @param request The current HTTP request.
   * @param locale The locale for message translation.
   * @return A {@link ResponseEntity} with status <b>400 Bad Request</b>.
   */
  @ExceptionHandler(InvalidPasswordException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleInvalidPassword(
      InvalidPasswordException ex, HttpServletRequest request, Locale locale) {
    log.info("Invalid password attempt for {}", request.getRequestURI());
    String message = getLocalizedMessage(ex.getMessageKey(), null, locale);
    return createProblemResponse(HttpStatus.BAD_REQUEST, "Invalid Input", message, request);
  }

  /**
   * Handles {@link BusinessRuleException}.
   *
   * @param ex The exception containing the broken rule.
   * @param request The current HTTP request.
   * @param locale The locale for message translation.
   * @return A {@link ResponseEntity} with status <b>400 Bad Request</b>.
   */
  @ExceptionHandler(BusinessRuleException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleBusinessRule(
      BusinessRuleException ex, HttpServletRequest request, Locale locale) {
    log.info("Business rule violated on [{}]: {}", request.getRequestURI(), ex.getMessage());
    String message = getLocalizedMessage(ex.getMessageKey(), ex.getArgs(), locale);
    return createProblemResponse(HttpStatus.BAD_REQUEST, "Invalid Request", message, request);
  }

  /**
   * Handles {@link BadCredentialsException}.
   *
   * <p>Occurs during failed login attempts. Returns a generic message to prevent user enumeration.
   *
   * @param request The current HTTP request.
   * @param locale The locale for message translation.
   * @return A {@link ResponseEntity} with status <b>401 Unauthorized</b>.
   */
  @ExceptionHandler(BadCredentialsException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleBadCredentials(
      HttpServletRequest request, Locale locale) {
    log.info("Failed login attempt for {}", request.getRequestURI());
    String message = getLocalizedMessage("error.credentials.bad", null, locale);
    return createProblemResponse(HttpStatus.UNAUTHORIZED, "Bad Credentials", message, request);
  }

  /**
   * Handles {@link EmailNotVerifiedException}: the action needs a verified e-mail address.
   *
   * @param ex The exception.
   * @param request The current HTTP request.
   * @param locale The locale for message translation.
   * @return A {@link ResponseEntity} with status <b>403 Forbidden</b> and {@code code =
   *     EMAIL_NOT_VERIFIED}.
   */
  @ExceptionHandler(EmailNotVerifiedException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleEmailNotVerified(
      EmailNotVerifiedException ex, HttpServletRequest request, Locale locale) {
    log.info("Unverified e-mail refused on {}", request.getRequestURI());
    String message = getLocalizedMessage(ex.getMessage(), null, locale);
    ResponseEntity<@NonNull ProblemDetail> response =
        createProblemResponse(HttpStatus.FORBIDDEN, "Email Not Verified", message, request);
    ProblemDetail body = response.getBody();
    if (body != null) {
      body.setProperty("code", "EMAIL_NOT_VERIFIED");
    }
    return response;
  }

  /**
   * Handles {@link AccountLockedException}.
   *
   * <p>Occurs when the user has exceeded the maximum number of login attempts.
   *
   * @param ex The exception containing lock duration details.
   * @param request The current HTTP request.
   * @param locale The locale for message translation.
   * @return A {@link ResponseEntity} with status <b>429 Too Many Requests</b>.
   */
  @ExceptionHandler(AccountLockedException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleAccountLocked(
      AccountLockedException ex, HttpServletRequest request, Locale locale) {
    log.warn("Login blocked for locked account on request {}", request.getRequestURI());
    String message = getLocalizedMessage(ex.getMessageKey(), ex.getArgs(), locale);
    return createProblemResponse(HttpStatus.TOO_MANY_REQUESTS, "Account Locked", message, request);
  }

  /**
   * Handles {@link TooManyAttemptsException} (e.g. too many wrong enrollment codes).
   *
   * @param ex The exception with the time to wait.
   * @param request The current HTTP request.
   * @param locale The locale for message translation.
   * @return A {@link ResponseEntity} with status <b>429 Too Many Requests</b>, a {@code
   *     Retry-After} header and a {@code retryAfter} property (seconds).
   */
  @ExceptionHandler(TooManyAttemptsException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleTooManyAttempts(
      TooManyAttemptsException ex, HttpServletRequest request, Locale locale) {
    log.warn(
        "Too many attempts on {}: retry in {}s", request.getRequestURI(), ex.getRetryAfterSeconds());
    String message = getLocalizedMessage(ex.getMessageKey(), ex.getArgs(), locale);
    ResponseEntity<@NonNull ProblemDetail> response =
        createProblemResponse(HttpStatus.TOO_MANY_REQUESTS, "Too Many Attempts", message, request);
    ProblemDetail body = response.getBody();
    if (body != null) {
      body.setProperty("retryAfter", ex.getRetryAfterSeconds());
    }
    return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
        .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
        .body(body);
  }

  /**
   * Customizes the handling of {@link MethodArgumentNotValidException} (Validation errors).
   *
   * <p>Aggregates all field errors into a single string for the 'detail' field of the
   * ProblemDetail.
   *
   * @param ex The validation exception.
   * @param headers The HTTP headers.
   * @param status The HTTP status code.
   * @param request The current request.
   * @return A {@link ResponseEntity} with status <b>400 Bad Request</b> and detailed error
   *     messages.
   */
  @Override
  protected ResponseEntity<@NonNull Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex,
      @NonNull HttpHeaders headers,
      @NonNull HttpStatusCode status,
      WebRequest request) {

    String errors =
        ex.getBindingResult().getAllErrors().stream()
            .map(
                error -> {
                  if (error instanceof FieldError fieldError) {
                    return fieldError.getField() + ": " + error.getDefaultMessage();
                  }
                  return error.getDefaultMessage();
                })
            .collect(Collectors.joining("; "));

    String requestUri = ((ServletWebRequest) request).getRequest().getRequestURI();
    log.info("Validation errors on [{}]: {}", requestUri, errors);

    ProblemDetail problemDetail = ex.getBody();
    problemDetail.setTitle(getLocalizedMessage("error.validation", null, request.getLocale()));
    problemDetail.setDetail(errors);
    problemDetail.setInstance(URI.create(requestUri));

    return createResponseEntity(problemDetail, headers, status, request);
  }
}
