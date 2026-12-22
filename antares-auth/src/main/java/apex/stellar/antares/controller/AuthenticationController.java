package apex.stellar.antares.controller;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.text.Normalizer.Form.NFD;
import static java.text.Normalizer.normalize;

import apex.stellar.antares.config.CsrfTokenRotator;
import apex.stellar.antares.config.SupportSessionAuthentication;
import apex.stellar.antares.dto.AuthenticationRequest;
import apex.stellar.antares.dto.ForgotPasswordRequest;
import apex.stellar.antares.dto.RegisterRequest;
import apex.stellar.antares.dto.ResetPasswordRequest;
import apex.stellar.antares.dto.TokenRefreshResponse;
import apex.stellar.antares.dto.UserResponse;
import apex.stellar.antares.dto.VerifyEmailRequest;
import apex.stellar.antares.model.PlatformRole;
import apex.stellar.antares.model.User;
import apex.stellar.antares.service.AuthenticationService;
import apex.stellar.antares.service.ClientIpResolver;
import apex.stellar.antares.service.EmailVerificationService;
import apex.stellar.antares.service.GatewayIdentityService;
import apex.stellar.antares.service.JwtService;
import apex.stellar.antares.service.PasswordResetService;
import apex.stellar.sol.identity.IdentityHeaders;
import apex.stellar.sol.problem.ResourceNotFoundException;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.net.URLEncoder;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for handling user authentication endpoints such as registration, login, logout,
 * and token refresh.
 */
@RestController
@RequestMapping("/antares/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Registration, Logging in, and Token Management")
@Slf4j
public class AuthenticationController {

  private static final String HEADER_AUTH_USER_LOGIN = "X-Auth-User-Login";
  private static final String HEADER_AUTH_USER_NAME = "X-Auth-User-Name";
  private static final String HEADER_AUTH_USER_EMAIL = "X-Auth-User-Email";
  private static final String HEADER_FORWARDED_PROTO = "X-Forwarded-Proto";
  private static final String HEADER_FORWARDED_HOST = "X-Forwarded-Host";
  private static final String HEADER_FORWARDED_URI = "X-Forwarded-Uri";

  private final AuthenticationService authenticationService;
  private final JwtService jwtService;
  private final GatewayIdentityService gatewayIdentityService;
  private final PasswordResetService passwordResetService;
  private final EmailVerificationService emailVerificationService;
  private final ClientIpResolver clientIpResolver;
  private final CsrfTokenRotator csrfTokenRotator;

  @Value("${application.frontend.login.url}")
  private String loginBaseUrl;

  /**
   * Handles POST requests to register a new user.
   *
   * @param request The registration request DTO, validated.
   * @param response The HTTP response, used to set auth cookies.
   * @return A ResponseEntity with status 201 (Created) and the new {@link UserResponse}.
   */
  @PostMapping("/register")
  @Operation(
      summary = "Register a new user",
      description =
          "Creates a new user account (e-mail not verified yet, a verification link is mailed) and"
              + " returns the public profile. Throttled per client IP.")
  @SecurityRequirements()
  @ApiResponses(
      value = {
        @ApiResponse(responseCode = "201", description = "User successfully created"),
        @ApiResponse(
            responseCode = "400",
            description = "Validation error (e.g. invalid email format)",
            content = @Content(schema = @Schema(hidden = true))),
        @ApiResponse(
            responseCode = "409",
            description = "Conflict - Email address is already in use",
            content = @Content(schema = @Schema(hidden = true))),
        @ApiResponse(
            responseCode = "429",
            description = "Too many registrations from this client, Retry-After set",
            content = @Content(schema = @Schema(hidden = true)))
      })
  public ResponseEntity<@NonNull UserResponse> register(
      @Valid @RequestBody RegisterRequest request,
      HttpServletRequest httpRequest,
      HttpServletResponse response) {

    return ResponseEntity.status(HttpStatus.CREATED)
        .body(
            authenticationService.register(
                request, clientIpResolver.resolve(httpRequest), response));
  }

  /**
   * Mails a password-reset link when the address belongs to an account. The answer is the same
   * whether or not the account exists.
   *
   * @param request The account address.
   * @param httpRequest The HTTP request, for the client IP.
   * @return 202 Accepted.
   */
  @PostMapping("/password/forgot")
  @Operation(
      summary = "Request a password reset",
      description =
          "Mails a single-use reset link (30 min) if the address belongs to an account. Always 202,"
              + " never reveals whether the account exists. Throttled per client IP.")
  @SecurityRequirements()
  @ApiResponses(
      value = {
        @ApiResponse(responseCode = "202", description = "Request accepted"),
        @ApiResponse(
            responseCode = "400",
            description = "Validation error",
            content = @Content(schema = @Schema(hidden = true))),
        @ApiResponse(
            responseCode = "429",
            description = "Too many requests from this client, Retry-After set",
            content = @Content(schema = @Schema(hidden = true)))
      })
  public ResponseEntity<@NonNull Void> forgotPassword(
      @Valid @RequestBody ForgotPasswordRequest request, HttpServletRequest httpRequest) {

    passwordResetService.requestReset(request.email(), clientIpResolver.resolve(httpRequest));
    return ResponseEntity.accepted().build();
  }

  /**
   * Sets a new password with the token of a reset link and ends every session of the account.
   *
   * @param request The token and the new password.
   * @return 204 No Content.
   */
  @PostMapping("/password/reset")
  @Operation(
      summary = "Reset the password",
      description =
          "Sets a new password with a reset token (single use). Signs the account out everywhere:"
              + " refresh token deleted, older access tokens refused. Also verifies the address.")
  @SecurityRequirements()
  @ApiResponses(
      value = {
        @ApiResponse(responseCode = "204", description = "Password changed"),
        @ApiResponse(
            responseCode = "400",
            description = "Invalid or expired token, or passwords mismatch",
            content = @Content(schema = @Schema(hidden = true)))
      })
  public ResponseEntity<@NonNull Void> resetPassword(
      @Valid @RequestBody ResetPasswordRequest request) {

    passwordResetService.resetPassword(request);
    return ResponseEntity.noContent().build();
  }

  /**
   * Confirms an e-mail address with the token of a verification link.
   *
   * @param request The token.
   * @return 204 No Content.
   */
  @PostMapping("/email/verify")
  @Operation(
      summary = "Verify the e-mail address",
      description =
          "Confirms the account address with a verification token (single use, 48 h). Works signed"
              + " out (link opened on another device).")
  @SecurityRequirements()
  @ApiResponses(
      value = {
        @ApiResponse(responseCode = "204", description = "Address verified"),
        @ApiResponse(
            responseCode = "400",
            description = "Invalid or expired token",
            content = @Content(schema = @Schema(hidden = true)))
      })
  public ResponseEntity<@NonNull Void> verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {

    emailVerificationService.verify(request.token());
    return ResponseEntity.noContent().build();
  }

  /**
   * Handles POST requests to authenticate (login) a user.
   *
   * @param request The authentication request DTO, validated.
   * @param response The HTTP response, used to set auth cookies.
   * @return A ResponseEntity with status 200 (OK) and the authenticated {@link UserResponse}.
   */
  @PostMapping("/login")
  @Operation(
      summary = "Authenticate user",
      description = "Validates credentials and sets HttpOnly cookies.")
  @SecurityRequirements()
  @ApiResponses(
      value = {
        @ApiResponse(responseCode = "200", description = "Authentication successful"),
        @ApiResponse(
            responseCode = "400",
            description = "Validation error (e.g. missing field)",
            content = @Content(schema = @Schema(hidden = true))),
        @ApiResponse(
            responseCode = "401",
            description = "Bad Credentials",
            content = @Content(schema = @Schema(hidden = true))),
        @ApiResponse(
            responseCode = "429",
            description = "Account locked due to too many failed attempts",
            content = @Content(schema = @Schema(hidden = true)))
      })
  public ResponseEntity<@NonNull UserResponse> login(
      @Valid @RequestBody AuthenticationRequest request, HttpServletResponse response) {

    UserResponse user = authenticationService.login(request, response);
    csrfTokenRotator.rotate(response);
    return ResponseEntity.ok(user);
  }

  /**
   * Handles POST requests to log out the current user: the authenticated one or, when the access
   * token has expired, the owner of the refresh token (D331). Always clears the cookies.
   *
   * @param authentication The Spring Security authentication object (injected), null if none.
   * @param request The HTTP request, used to read the refresh token cookie.
   * @param response The HTTP response, used to clear auth cookies.
   * @return A ResponseEntity with status 200 (OK).
   */
  @PostMapping("/logout")
  @Operation(
      summary = "Logout user",
      description = "Invalidates the session, ends any active support session and clears cookies.")
  @ApiResponses(
      value = {
        @ApiResponse(
            responseCode = "200",
            description = "Logged out (also when no session was open any more)")
      })
  public ResponseEntity<@NonNull Void> logout(
      Authentication authentication, HttpServletRequest request, HttpServletResponse response) {

    if (authentication != null && authentication.getPrincipal() instanceof User currentUser) {
      authenticationService.logout(currentUser, response);
    } else {
      authenticationService.logout(
          jwtService.getJwtFromCookies(request, jwtService.getRefreshTokenCookieName()), response);
    }
    csrfTokenRotator.rotate(response);

    return ResponseEntity.ok().build();
  }

  /**
   * Does nothing but let the CSRF filter write the {@code XSRF-TOKEN} cookie when the browser has
   * none. Sirius calls it once before retrying a request rejected with {@code CSRF_INVALID}.
   */
  @GetMapping("/csrf")
  @Operation(summary = "Ensure an XSRF-TOKEN cookie is set")
  public ResponseEntity<Void> csrf() {
    return ResponseEntity.noContent().build();
  }

  /**
   * Forward-auth of the admin tools (Traefik dashboard, Grafana): platform administrators only.
   *
   * <ol>
   *   <li>Authenticated administrator: 200 with the identity headers.
   *   <li>Authenticated, not an administrator: 403.
   *   <li>No valid access token but an administrator's refresh token: the session is renewed (new
   *       cookies in the response, copied to the browser by Traefik's {@code
   *       addAuthCookiesToResponse}), then 200 (D313).
   *   <li>Otherwise: 302 to the Sirius login page, with the original URL as {@code returnUrl}.
   * </ol>
   */
  @GetMapping("/verify/admin")
  @Hidden
  public ResponseEntity<Void> verifyAdmin(
      HttpServletRequest request, HttpServletResponse response, Authentication authentication) {

    if (authentication == null || !authentication.isAuthenticated()) {
      String refreshToken =
          jwtService.getJwtFromCookies(request, jwtService.getRefreshTokenCookieName());
      return (refreshToken == null
              ? Optional.<User>empty()
              : authenticationService.refreshAdminSession(refreshToken, response))
          .map(AuthenticationController::adminGranted)
          .orElseGet(
              () ->
                  ResponseEntity.status(HttpStatus.FOUND)
                      .header(HttpHeaders.LOCATION, buildLoginRedirectUrl(request))
                      .build());
    }

    if (authentication.getPrincipal() instanceof User user
        && user.getPlatformRole() == PlatformRole.ADMIN) {
      return adminGranted(user);
    }
    return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
  }

  /** 200 with the identity headers Grafana reads (login, name, e-mail, role). */
  private static ResponseEntity<Void> adminGranted(User user) {
    return ResponseEntity.ok()
        .header(
            HEADER_AUTH_USER_LOGIN,
            (user.getFirstName().charAt(0) + user.getLastName()).toLowerCase().trim())
        .header(
            HEADER_AUTH_USER_NAME,
            normalize(user.getFirstName() + " " + user.getLastName(), NFD).replaceAll("\\p{M}", ""))
        .header(HEADER_AUTH_USER_EMAIL, user.getUsername())
        .header(
            IdentityHeaders.USER_ROLE,
            StringUtils.capitalize(user.getPlatformRole().name().toLowerCase()))
        .build();
  }

  /**
   * Forward Auth endpoint for the API (Aldebaran), called by Traefik before each API request.
   *
   * <p>The header contract (platform role, usable memberships with effective permissions, support
   * session actor) is documented and implemented in {@link GatewayIdentityService}. During a
   * support session the identity is the target user's, plus {@code X-Auth-Actor-Id}; an unusable
   * support session is rejected upstream by the JWT filter (401 {@code SUPPORT_SESSION_EXPIRED}).
   *
   * @param authentication the authentication object containing the user's authentication details
   * @return a ResponseEntity with an HTTP 200 status and identity headers, or 401 when
   *     unauthenticated
   */
  @GetMapping("/verify/api")
  @Hidden
  public ResponseEntity<Void> verifyApi(Authentication authentication) {

    if (authentication == null || !authentication.isAuthenticated()) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }

    if (authentication.getPrincipal() instanceof User principal) {
      Long actorId =
          authentication instanceof SupportSessionAuthentication support
              ? support.getActor().getId()
              : null;
      return gatewayIdentityService.verify(principal, actorId);
    }
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
  }

  /**
   * Handles POST requests to refresh an expired access token using a refresh token. The refresh
   * token is read from an HttpOnly cookie.
   *
   * @param request The HTTP request, used to read cookies.
   * @param response The HTTP response, used to set new auth cookies.
   * @return A ResponseEntity with status 200 (OK) and the {@link TokenRefreshResponse}.
   * @throws ResourceNotFoundException if the refresh token cookie is missing.
   */
  @PostMapping("/refresh-token")
  @Hidden
  public ResponseEntity<@NonNull TokenRefreshResponse> refreshToken(
      HttpServletRequest request, HttpServletResponse response) {

    String oldRefreshToken =
        jwtService.getJwtFromCookies(request, jwtService.getRefreshTokenCookieName());

    if (oldRefreshToken == null) {
      throw new ResourceNotFoundException("error.token.refresh.missing");
    }

    return ResponseEntity.ok(authenticationService.refreshToken(oldRefreshToken, response));
  }

  /**
   * Helper to construct the Angular login URL with a returnUrl parameter. It uses the X-Forwarded-*
   * headers provided by Traefik to know where the user came from.
   */
  private String buildLoginRedirectUrl(HttpServletRequest request) {

    String proto = request.getHeader(HEADER_FORWARDED_PROTO);
    String host = request.getHeader(HEADER_FORWARDED_HOST);
    String uri = request.getHeader(HEADER_FORWARDED_URI);

    if (proto != null && host != null) {
      String originalUrl = proto + "://" + host + (uri != null ? uri : "");
      String encodedUrl = URLEncoder.encode(originalUrl, UTF_8);
      return loginBaseUrl + "?returnUrl=" + encodedUrl;
    }

    return loginBaseUrl;
  }
}
