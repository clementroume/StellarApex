package apex.stellar.rigel.exception;

import apex.stellar.sol.problem.BaseExceptionHandler;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.NonNull;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;

/**
 * Turns Rigel's exceptions into localized {@link ProblemDetail}s; 404, 409, 403 and 500 come from
 * the shared {@link BaseExceptionHandler}.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends BaseExceptionHandler {

  /**
   * @param messageSource The localized messages.
   */
  public GlobalExceptionHandler(MessageSource messageSource) {
    super(messageSource);
  }

  /** A rule of the planning is broken: 400. */
  @ApiResponse(
      responseCode = "400",
      description = "Planning rule broken",
      content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
  @ExceptionHandler(InvalidPlanningException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleInvalidPlanning(
      InvalidPlanningException ex, HttpServletRequest request, Locale locale) {
    log.info("Invalid planning request: {}", ex.getMessageKey());
    String message = getLocalizedMessage(ex.getMessageKey(), ex.getArgs(), locale);
    return createProblemResponse(HttpStatus.BAD_REQUEST, "Bad Request", message, request);
  }

  /** A booking is refused: 409 with a stable {@code code}. */
  @ApiResponse(
      responseCode = "409",
      description = "Booking refused (code: CLASS_FULL, BOOKING_NOT_OPEN, CLASS_STARTED...)",
      content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
  @ExceptionHandler(BookingRefusedException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleBookingRefused(
      BookingRefusedException ex, HttpServletRequest request, Locale locale) {
    String message = getLocalizedMessage(ex.getMessageKey(), ex.getArgs(), locale);
    ResponseEntity<@NonNull ProblemDetail> response =
        createProblemResponse(HttpStatus.CONFLICT, "Conflict", message, request);
    response.getBody().setProperty("code", ex.getCode());
    ex.getProperties().forEach(response.getBody()::setProperty);
    return response;
  }

  /** Two writes raced on the same row: 409, the client reloads. */
  @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleOptimisticLock(
      ObjectOptimisticLockingFailureException ex, HttpServletRequest request, Locale locale) {
    log.info("Concurrent update: {}", ex.getMessage());
    String message = getLocalizedMessage("error.planning.concurrent", null, locale);
    return createProblemResponse(HttpStatus.CONFLICT, "Conflict", message, request);
  }

  /** Antares cannot answer: 503, never authorized by default. */
  @ApiResponse(
      responseCode = "503",
      description = "Antares unavailable: the request could not be authorized",
      content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
  @ExceptionHandler(AntaresUnavailableException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleAntaresUnavailable(
      AntaresUnavailableException ex, HttpServletRequest request, Locale locale) {
    log.warn("Antares unavailable: {}", ex.getMessage());
    String message = getLocalizedMessage("error.antares.unavailable", null, locale);
    return createProblemResponse(
        HttpStatus.SERVICE_UNAVAILABLE, "Service Unavailable", message, request);
  }

  /** Bean Validation errors on a request body: 400 with the field errors. */
  @ApiResponse(
      responseCode = "400",
      description = "Validation Error",
      content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
  @Override
  protected ResponseEntity<@NonNull Object> handleMethodArgumentNotValid(
      @NonNull MethodArgumentNotValidException ex,
      @NonNull HttpHeaders headers,
      @NonNull HttpStatusCode status,
      @NonNull WebRequest request) {
    List<FieldErrorDetail> errors =
        ex.getBindingResult().getFieldErrors().stream()
            .map(error -> new FieldErrorDetail(error.getField(), error.getDefaultMessage()))
            .toList();
    String requestUri = ((ServletWebRequest) request).getRequest().getRequestURI();
    log.info("Validation errors on [{}]: {}", requestUri, errors);
    ProblemDetail problemDetail = ex.getBody();
    problemDetail.setTitle(getLocalizedMessage("error.validation", null, request.getLocale()));
    problemDetail.setDetail("Validation failed");
    problemDetail.setInstance(URI.create(requestUri));
    problemDetail.setProperty("errors", errors);
    return createResponseEntity(problemDetail, headers, status, request);
  }

  /** A field error of a request body. */
  public record FieldErrorDetail(String field, String message) {}
}
