package apex.stellar.antares.service;

import apex.stellar.antares.config.JwtProperties;
import apex.stellar.antares.model.RefreshToken;
import apex.stellar.antares.model.User;
import apex.stellar.antares.repository.jpa.UserRepository;
import apex.stellar.antares.repository.redis.RefreshTokenRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service for managing the lifecycle of refresh tokens using Spring Data Redis.
 *
 * <p>A user has one session, hence one refresh token. Every write first locks the user's row for the
 * transaction ({@link UserRepository#lockById}): two parallel refreshes would otherwise leave two
 * live tokens, one of them surviving the logout, and a refresh in flight would bring back a session
 * that has just ended (D330).
 */
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

  private final RefreshTokenRepository refreshTokenRepository;
  private final UserRepository userRepository;
  private final JwtProperties jwtProperties;
  private final StringRedisTemplate redisTemplate;

  /** Key of a refresh token just replaced (hashed), to the hash of its successor. */
  static final String ROTATED_PREFIX = "refresh_token_rotated:";

  /**
   * How long a replaced token still identifies its session: the parallel requests of one page or of
   * several tabs, sent with the same cookies, arrive while the first one renews it (D313, D330).
   */
  static final Duration ROTATION_GRACE = Duration.ofSeconds(30);

  /**
   * A renewed session.
   *
   * @param user The user.
   * @param refreshToken The new raw refresh token; empty when a parallel request has just replaced
   *     the token: only that one hands out the new cookie, so the browser ends up with the live token
   *     whatever the order of the responses.
   */
  public record Renewal(User user, Optional<String> refreshToken) {}

  /**
   * Creates a new refresh token for the given user.
   * Enforces "one session per user" by invalidating any existing token.
   *
   * @param user The user.
   * @return The raw token string.
   */
  @Transactional
  public String createRefreshToken(User user) {
    // Invalidate previous session (locks the user)
    deleteTokenForUser(user);
    return saveNewToken(user);
  }

  /** Generates a token and saves its hash; the user's row is locked. */
  private String saveNewToken(User user) {
    String rawToken = UUID.randomUUID().toString();
    String hashedToken = hashValue(rawToken);

    RefreshToken token = RefreshToken.builder()
        .id(hashedToken)
        .userId(user.getId())
        .expiration(jwtProperties.refreshToken().expiration() / 1000) // Seconds
        .build();

    refreshTokenRepository.save(token);

    return rawToken;
  }

  /**
   * Renews a session with its refresh token: the token is replaced, or left alone when a parallel
   * request replaced it less than {@link #ROTATION_GRACE} ago.
   *
   * @param rawToken The raw token from the cookie.
   * @param allowed Whether this user may renew here; otherwise their token is left untouched.
   * @return The renewal, or empty when the token opens no session.
   */
  @Transactional
  public Optional<Renewal> renew(String rawToken, Predicate<User> allowed) {
    String hashedToken = hashValue(rawToken);

    Optional<User> user =
        findUserId(hashedToken)
            .flatMap(userRepository::lockById)
            .flatMap(userRepository::findById)
            .filter(allowed);
    // Read again under the lock: the session may have been renewed or ended while waiting for it
    if (user.isEmpty() || findUserId(hashedToken).isEmpty()) {
      return Optional.empty();
    }
    if (!refreshTokenRepository.existsById(hashedToken)) {
      return Optional.of(new Renewal(user.get(), Optional.empty()));
    }

    // In this order: a parallel request looks the old token up before waiting for the lock, so it
    // must lead to a live one at every moment
    List<RefreshToken> previous = refreshTokenRepository.findAllByUserId(user.get().getId());
    String newToken = saveNewToken(user.get());
    redisTemplate
        .opsForValue()
        .set(ROTATED_PREFIX + hashedToken, hashValue(newToken), ROTATION_GRACE);
    refreshTokenRepository.deleteAll(previous);
    return Optional.of(new Renewal(user.get(), Optional.of(newToken)));
  }

  /**
   * Finds the user whose live session a raw refresh token belongs to, just replaced or not.
   *
   * @param rawToken The raw token from cookie.
   * @return The User if found and valid.
   */
  public Optional<User> findUserByToken(String rawToken) {
    return findUserId(hashValue(rawToken)).flatMap(userRepository::findById);
  }

  /**
   * Ends the session of a user: deletes their refresh token, which also ends the grace of the one it
   * replaced. Inside a transaction, no refresh can run until it is over.
   *
   * @param user The user.
   */
  @Transactional
  public void deleteTokenForUser(User user) {
    userRepository.lockById(user.getId());
    refreshTokenRepository.deleteAll(refreshTokenRepository.findAllByUserId(user.getId()));
  }

  /**
   * The user id behind a live token, or behind a replaced one as long as the session goes on: its
   * successors are followed (each for {@link #ROTATION_GRACE}) up to the live token.
   */
  private Optional<Long> findUserId(String hashedToken) {
    String hash = hashedToken;
    while (hash != null) {
      Optional<RefreshToken> live = refreshTokenRepository.findById(hash);
      if (live.isPresent()) {
        return live.map(RefreshToken::getUserId);
      }
      hash = redisTemplate.opsForValue().get(ROTATED_PREFIX + hash);
    }
    return Optional.empty();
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