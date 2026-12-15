package apex.stellar.antares.service;

import apex.stellar.antares.config.JwtProperties;
import apex.stellar.antares.model.RefreshToken;
import apex.stellar.antares.model.User;
import apex.stellar.antares.repository.jpa.UserRepository;
import apex.stellar.antares.repository.redis.RefreshTokenRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Optional;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Service for managing the lifecycle of refresh tokens using Spring Data Redis.
 */
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

  private final RefreshTokenRepository refreshTokenRepository;
  private final UserRepository userRepository;
  private final JwtProperties jwtProperties;
  private final StringRedisTemplate redisTemplate;

  /** Key of a refresh token just replaced by the admin forward-auth (D313), to its user id. */
  static final String ROTATED_PREFIX = "refresh_token_rotated:";

  /**
   * How long a replaced token still opens the admin tools: the parallel requests of one page,
   * sent with the same cookies, arrive while the first one renews the session.
   */
  static final Duration ROTATION_GRACE = Duration.ofSeconds(30);

  /**
   * Creates a new refresh token for the given user.
   * Enforces "one session per user" by invalidating any existing token.
   *
   * @param user The user.
   * @return The raw token string.
   */
  public String createRefreshToken(User user) {
    // 1. Invalidate previous session
    deleteTokenForUser(user);

    // 2. Generate and Hash token
    String rawToken = UUID.randomUUID().toString();
    String hashedToken = hashValue(rawToken);

    // 3. Save to Redis via Repository
    RefreshToken token = RefreshToken.builder()
        .id(hashedToken)
        .userId(user.getId())
        .expiration(jwtProperties.refreshToken().expiration() / 1000) // Seconds
        .build();

    refreshTokenRepository.save(token);

    return rawToken;
  }

  /**
   * Finds a user associated with a raw refresh token.
   *
   * @param rawToken The raw token from cookie.
   * @return The User if found and valid.
   */
  public Optional<User> findUserByToken(String rawToken) {
    String hashedToken = hashValue(rawToken);

    return refreshTokenRepository.findById(hashedToken)
        .flatMap(refreshToken -> userRepository.findById(refreshToken.getUserId()));
  }

  /**
   * Remembers a refresh token about to be replaced by the admin forward-auth, for {@link
   * #ROTATION_GRACE} (D313).
   *
   * @param rawToken The raw token being replaced.
   * @param user Its user.
   */
  public void rememberRotated(String rawToken, User user) {
    redisTemplate
        .opsForValue()
        .set(ROTATED_PREFIX + hashValue(rawToken), user.getId().toString(), ROTATION_GRACE);
  }

  /**
   * The user of a refresh token replaced less than {@link #ROTATION_GRACE} ago by the admin
   * forward-auth, while their session still exists (a logout or a password reset ends it at once).
   *
   * @param rawToken The raw token from the cookie.
   * @return The user, or empty.
   */
  public Optional<User> findUserByRecentlyRotatedToken(String rawToken) {
    String userId = redisTemplate.opsForValue().get(ROTATED_PREFIX + hashValue(rawToken));
    if (userId == null) {
      return Optional.empty();
    }
    Long id = Long.valueOf(userId);
    return refreshTokenRepository.findByUserId(id).flatMap(current -> userRepository.findById(id));
  }

  /**
   * Deletes the refresh token associated with a user.
   *
   * @param user The user.
   */
  public void deleteTokenForUser(User user) {
    // Thanks to @Indexed on userId, we can find the token by user ID efficiently
    refreshTokenRepository.findByUserId(user.getId())
        .ifPresent(refreshTokenRepository::delete);
  }

  private String hashValue(String value) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
      return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 algorithm not available", e);
    }
  }
}