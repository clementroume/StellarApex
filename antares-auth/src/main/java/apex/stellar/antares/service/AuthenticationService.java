package apex.stellar.antares.service;

import apex.stellar.antares.dto.AuthenticationRequest;
import apex.stellar.antares.dto.RegisterRequest;
import apex.stellar.antares.dto.TokenRefreshResponse;
import apex.stellar.antares.dto.UserResponse;
import apex.stellar.antares.exception.AccountLockedException;
import apex.stellar.antares.exception.BusinessRuleException;
import apex.stellar.antares.exception.TooManyAttemptsException;
import apex.stellar.antares.mapper.UserMapper;
import apex.stellar.antares.model.PlatformRole;
import apex.stellar.antares.model.User;
import apex.stellar.antares.repository.jpa.UserRepository;
import apex.stellar.antares.service.RefreshTokenService.Renewal;
import apex.stellar.sol.problem.DataConflictException;
import apex.stellar.sol.problem.ResourceNotFoundException;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Service for handling user authentication, registration, token issuance, and logout. */
@Service
@RequiredArgsConstructor
public class AuthenticationService {

  static final String REGISTRATION_KEY_PREFIX = "registrations_ip:";

  private final UserRepository repository;
  private final PasswordEncoder passwordEncoder;
  private final JwtService jwtService;
  private final AuthenticationManager authenticationManager;
  private final UserMapper userMapper;
  private final RefreshTokenService refreshTokenService;
  private final CookieService cookieService;
  private final LoginAttemptService loginAttemptService;
  private final SupportSessionService supportSessionService;
  private final EmailVerificationService emailVerificationService;
  private final SlidingWindowLimiter limiter;
  private final Clock clock;

  @Value("${application.security.registration.max-per-ip:10}")
  private int maxRegistrationsPerIp;

  @Value("${application.security.registration.window:PT1H}")
  private Duration registrationWindow;

  /**
   * Registers a new user, issues JWT tokens and mails an e-mail verification link.
   *
   * <p>Registrations are throttled per client IP (every attempt counts, conflicts included), so one
   * client cannot multiply accounts to get around per-user limits.
   *
   * @param request The registration request containing user details.
   * @param clientIp The client IP (see {@link ClientIpResolver}).
   * @param response The HTTP response to set cookies.
   * @return UserResponse containing the registered user's details.
   * @throws DataConflictException if the email is already in use.
   * @throws TooManyAttemptsException if this IP registered too often recently.
   */
  @Transactional
  public UserResponse register(
      RegisterRequest request, String clientIp, HttpServletResponse response) {

    long now = clock.millis();
    String throttleKey = REGISTRATION_KEY_PREFIX + clientIp;
    long retryAfter =
        limiter.retryAfterSeconds(throttleKey, maxRegistrationsPerIp, registrationWindow, now);
    if (retryAfter > 0) {
      throw new TooManyAttemptsException(
          "error.registration.too.many", retryAfter, SlidingWindowLimiter.minutes(retryAfter));
    }
    limiter.record(throttleKey, registrationWindow, now);

    // The reserved .test domain belongs to the demo accounts (roadmap D68): nobody else registers there,
    // so a seeded address can never be taken before the seeder runs. No mail can reach it anyway.
    if (request.email().toLowerCase(Locale.ROOT).endsWith(".test")) {
      throw new BusinessRuleException("error.email.reserved.domain");
    }
    if (repository.findByEmail(request.email()).isPresent()) {
      throw new DataConflictException("error.email.in.use", request.email());
    }

    User savedUser =
        repository.save(
            User.builder()
                .firstName(request.firstName())
                .lastName(request.lastName())
                .email(request.email())
                .password(passwordEncoder.encode(request.password()))
                .platformRole(PlatformRole.USER)
                .locale(request.locale() != null ? request.locale() : "en")
                .emailVerified(false)
                .build());

    emailVerificationService.sendVerification(savedUser);
    openSession(savedUser, response);

    return userMapper.toUserResponse(savedUser);
  }

  /**
   * Authenticates a user and issues JWT tokens.
   *
   * @param request The authentication request containing user credentials.
   * @param response The HTTP response to set cookies.
   * @return UserResponse containing the authenticated user's details.
   * @throws ResourceNotFoundException if the user email does not exist.
   */
  @Transactional
  public UserResponse login(AuthenticationRequest request, HttpServletResponse response) {

    // Vérifier si le compte est verrouillé
    if (loginAttemptService.isBlocked(request.email())) {
      long secondsRemaining = loginAttemptService.getBlockTimeRemaining(request.email());
      throw new AccountLockedException("error.account.locked", secondsRemaining / 60);
    }

    try {
      authenticationManager.authenticate(
          new UsernamePasswordAuthenticationToken(request.email(), request.password()));

      User user =
          repository
              .findByEmail(request.email())
              .orElseThrow(
                  () ->
                      new ResourceNotFoundException("error.user.not.found.email", request.email()));

      // Réinitialiser les tentatives en cas de succès
      loginAttemptService.loginSucceeded(request.email());

      openSession(user, response);
      return userMapper.toUserResponse(user);

    } catch (BadCredentialsException e) {
      // Enregistrer l'échec
      loginAttemptService.loginFailed(request.email());
      throw e;
    }
  }

  /**
   * Refreshes JWT tokens using the provided refresh token. When a parallel request (another tab, for
   * instance) has just replaced this token, only a new access token is issued: the refresh cookie
   * comes from the request that replaced it (D330).
   *
   * @param oldRefreshToken The (raw) old refresh token from the user's cookie.
   * @param response The HTTP response to set new cookies.
   * @return TokenRefreshResponse containing the new access token.
   * @throws ResourceNotFoundException if the refresh token opens no session.
   */
  @Transactional
  public TokenRefreshResponse refreshToken(String oldRefreshToken, HttpServletResponse response) {

    Renewal renewal =
        refreshTokenService
            .renew(oldRefreshToken, user -> true)
            .orElseThrow(() -> new ResourceNotFoundException("error.token.refresh.notfound"));

    return new TokenRefreshResponse(setRenewedCookies(renewal, response));
  }

  /**
   * Renews the session of a platform administrator whose access token expired, for the forward-auth
   * of the admin tools (D313): Grafana and the Traefik dashboard never call the refresh endpoint, so
   * without this they sent the admin back to the login page every 15 minutes. Only an administrator's
   * tokens are rotated: Traefik copies the new cookies to the browser on a granted request only, so
   * rotating another user's refresh token would sign them out of Sirius. A page fires its requests
   * in parallel with the same cookies: the token replaced by the first one still grants the others
   * for a few seconds ({@link RefreshTokenService#ROTATION_GRACE}).
   *
   * @param refreshToken The (raw) refresh token from the user's cookie.
   * @param response The HTTP response to set the new cookies.
   * @return The administrator, or empty when the token is unknown or not an administrator's.
   */
  @Transactional
  public Optional<User> refreshAdminSession(String refreshToken, HttpServletResponse response) {
    Optional<Renewal> renewal =
        refreshTokenService.renew(
            refreshToken, user -> user.getPlatformRole() == PlatformRole.ADMIN);
    renewal.ifPresent(renewed -> setRenewedCookies(renewed, response));
    return renewal.map(Renewal::user);
  }

  /**
   * Logs out the owner of a refresh token, for a browser whose access token has expired (D331). The
   * cookies are cleared even when the token opens no session any more.
   *
   * @param refreshToken The (raw) refresh token from the cookie, or null.
   * @param response The HTTP response to clear cookies.
   */
  public void logout(String refreshToken, HttpServletResponse response) {
    Optional.ofNullable(refreshToken)
        .flatMap(refreshTokenService::findUserByToken)
        .ifPresentOrElse(
            user -> logout(user, response),
            () -> {
              cookieService.clearCookie(SupportSessionService.COOKIE_NAME, response);
              clearSessionCookies(response);
            });
  }

  /**
   * Logs out the user by deleting their refresh token from Redis, ending any active support session
   * they started, and clearing cookies.
   *
   * @param currentUser The currently authenticated user.
   * @param response The HTTP response to clear cookies.
   */
  public void logout(User currentUser, HttpServletResponse response) {

    refreshTokenService.deleteTokenForUser(currentUser);
    supportSessionService.endActiveSessions(currentUser, response);
    clearSessionCookies(response);
  }

  private void clearSessionCookies(HttpServletResponse response) {
    cookieService.clearCookie(jwtService.getAccessTokenCookieName(), response);
    cookieService.clearCookie(jwtService.getRefreshTokenCookieName(), response);
  }

  /**
   * Issues fresh cookies for the current session after a password change: the new access token is
   * accepted (not older than the change), and the new refresh token replaces the user's previous
   * one, so other devices are signed out.
   *
   * @param user The user who changed their password.
   * @param response The HTTP response to set cookies.
   */
  public void reissueSession(User user, HttpServletResponse response) {
    issueTokensAndSetCookies(user, response);
  }

  /**
   * Opens a session after a sign-in or a registration. A support cookie left by whoever used this
   * browser before would make every request of the new session fail (D332): it is cleared.
   */
  private void openSession(User user, HttpServletResponse response) {
    cookieService.clearCookie(SupportSessionService.COOKIE_NAME, response);
    issueTokensAndSetCookies(user, response);
  }

  /**
   * Centralized method to issue new tokens and set them in cookies.
   *
   * @param user The user for whom to issue tokens.
   * @param response The HTTP response.
   * @return The newly generated access token.
   */
  private String issueTokensAndSetCookies(User user, HttpServletResponse response) {

    String accessToken = setAccessCookie(user, response);
    setRefreshCookie(refreshTokenService.createRefreshToken(user), response);
    return accessToken;
  }

  /** A new access token, plus the new refresh token when this request is the one that rotated it. */
  private String setRenewedCookies(Renewal renewal, HttpServletResponse response) {
    renewal.refreshToken().ifPresent(token -> setRefreshCookie(token, response));
    return setAccessCookie(renewal.user(), response);
  }

  private String setAccessCookie(User user, HttpServletResponse response) {
    String accessToken = jwtService.generateToken(user);
    cookieService.addCookie(
        jwtService.getAccessTokenCookieName(),
        accessToken,
        jwtService.getAccessTokenDurationMs(),
        response);
    return accessToken;
  }

  private void setRefreshCookie(String refreshToken, HttpServletResponse response) {
    cookieService.addCookie(
        jwtService.getRefreshTokenCookieName(),
        refreshToken,
        jwtService.getRefreshTokenDurationMs(),
        response);
  }
}
