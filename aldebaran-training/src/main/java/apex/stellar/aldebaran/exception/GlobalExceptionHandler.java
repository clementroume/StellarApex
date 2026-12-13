package apex.stellar.aldebaran.exception;

import apex.stellar.sol.problem.BaseExceptionHandler;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.persistence.EntityNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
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
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;

/**
 * Centralized exception handler for Aldebaran Training API.
 *
 * <p>Converts application exceptions into standard RFC 7807 Problem Details. Titles are
 * standardized (English) while details are internationalized via {@link MessageSource}. Not Found,
 * Conflict, Access Denied and unexpected errors come from {@link BaseExceptionHandler} (shared by
 * the backends); this class adds Aldebaran's exceptions and its validation format.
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
   * Handles {@link EntityNotFoundException} (JPA standard 404). Acts as a fallback for standard JPA
   * errors.
   */
  @ApiResponse(
      responseCode = "404",
      description = "Entity Not Found (JPA Fallback)",
      content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
  @ExceptionHandler(EntityNotFoundException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleEntityNotFound(
      EntityNotFoundException ex, HttpServletRequest request) {

    log.debug("Entity not found: {}", ex.getMessage());
    return createProblemResponse(
        HttpStatus.NOT_FOUND, "Entity Not Found", ex.getMessage(), request);
  }

  /**
   * Handles {@link WodLockedException} when modification is attempted on a locked WOD. Returns 409
   * Conflict.
   */
  @ApiResponse(
      responseCode = "409",
      description = "Resource Locked (e.g., trying to modify a WOD with existing scores)",
      content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
  @ExceptionHandler(WodLockedException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleWodLocked(
      WodLockedException ex, HttpServletRequest request, Locale locale) {

    log.warn("WOD Locked: {}", ex.getMessage());
    String message = getLocalizedMessage(ex.getMessageKey(), ex.getArgs(), locale);
    return createProblemResponse(HttpStatus.CONFLICT, "Resource Locked", message, request);
  }

  /**
   * Handles {@link InvalidWodMovementException} when a WOD movement uses an equipment or a technique
   * that its movement does not allow. Returns 400 Bad Request.
   */
  @ApiResponse(
      responseCode = "400",
      description = "Invalid WOD movement (equipment or technique not allowed by the movement)",
      content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
  @ExceptionHandler(InvalidWodMovementException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleInvalidWodMovement(
      InvalidWodMovementException ex, HttpServletRequest request, Locale locale) {

    log.warn("Invalid WOD movement: {}", ex.getMessage());
    String message = getLocalizedMessage(ex.getMessageKey(), ex.getArgs(), locale);
    return createProblemResponse(HttpStatus.BAD_REQUEST, "Invalid WOD Movement", message, request);
  }

  /**
   * Handles {@link InvalidWodException} when a WOD breaks one of its own rules (e.g. a competition
   * WOD without a gym). Returns 400 Bad Request.
   */
  @ApiResponse(
      responseCode = "400",
      description = "Invalid WOD (e.g. competition WOD without a gym, or public)",
      content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
  @ExceptionHandler(InvalidWodException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleInvalidWod(
      InvalidWodException ex, HttpServletRequest request, Locale locale) {

    log.warn("Invalid WOD: {}", ex.getMessage());
    String message = getLocalizedMessage(ex.getMessageKey(), ex.getArgs(), locale);
    return createProblemResponse(HttpStatus.BAD_REQUEST, "Invalid WOD", message, request);
  }

  /**
   * Handles {@link InvalidSessionException} when a session breaks one of its rules (composition,
   * visibility, journal). Returns 400 Bad Request.
   */
  @ApiResponse(
      responseCode = "400",
      description = "Invalid session (e.g. WOD session without a Skill block, policy not allowed)",
      content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
  @ExceptionHandler(InvalidSessionException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleInvalidSession(
      InvalidSessionException ex, HttpServletRequest request, Locale locale) {

    log.warn("Invalid session: {}", ex.getMessage());
    String message = getLocalizedMessage(ex.getMessageKey(), ex.getArgs(), locale);
    return createProblemResponse(HttpStatus.BAD_REQUEST, "Invalid Session", message, request);
  }

  /**
   * Handles {@link AntaresUnavailableException} when Antares cannot confirm a fact needed to
   * authorize the request. The request is refused: 503 Service Unavailable.
   */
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

  /**
   * Handles {@link InvalidScoreException} when a score does not match its WOD. Returns 400 Bad
   * Request.
   */
  @ApiResponse(
      responseCode = "400",
      description = "Invalid score (value missing for the WOD's score type, or WOD mismatch)",
      content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
  @ExceptionHandler(InvalidScoreException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleInvalidScore(
      InvalidScoreException ex, HttpServletRequest request, Locale locale) {

    log.warn("Invalid score: {}", ex.getMessage());
    String message = getLocalizedMessage(ex.getMessageKey(), ex.getArgs(), locale);
    return createProblemResponse(HttpStatus.BAD_REQUEST, "Invalid Score", message, request);
  }

  /**
   * Handles {@link ConstraintViolationException} triggered by JPA/Hibernate Validator
   * (e.g., @ValidScore). Returns 400 Bad Request with a structured array of validation errors.
   */
  @ApiResponse(
      responseCode = "400",
      description = "Validation Error (Constraint Violation)",
      content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
  @ExceptionHandler(ConstraintViolationException.class)
  public ResponseEntity<@NonNull ProblemDetail> handleConstraintViolation(
      ConstraintViolationException ex, HttpServletRequest request, Locale locale) {

    List<FieldErrorDetail> errors =
        ex.getConstraintViolations().stream()
            .map(
                violation -> {
                  String path = violation.getPropertyPath().toString();
                  String field =
                      path.substring(path.lastIndexOf('.') + 1); // Extract final property name
                  return new FieldErrorDetail(field, violation.getMessage());
                })
            .toList();

    log.warn("Constraint violation: {}", errors);

    ProblemDetail problemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Validation failed");
    problemDetail.setTitle(getLocalizedMessage("error.validation", null, locale));
    problemDetail.setInstance(URI.create(request.getRequestURI()));

    problemDetail.setProperty("errors", errors);

    return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(problemDetail);
  }

  /**
   * Overrides the standard Spring MVC validation handler to provide detailed field error logging
   * and a customized ProblemDetail response with a structured array of errors.
   */
  @ApiResponse(
      responseCode = "400",
      description = "Validation Error (Method Argument Not Valid)",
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
    problemDetail.setDetail("Validation failed"); // Generic detail string
    problemDetail.setInstance(URI.create(requestUri));

    problemDetail.setProperty("errors", errors);

    return createResponseEntity(problemDetail, headers, status, request);
  }

  /** Structured representation of a validation error for a specific field. */
  public record FieldErrorDetail(String field, String message) {}
}
