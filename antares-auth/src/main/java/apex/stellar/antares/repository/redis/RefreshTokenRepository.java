package apex.stellar.antares.repository.redis;

import apex.stellar.antares.model.RefreshToken;
import java.util.List;
import org.jspecify.annotations.NonNull;
import org.springframework.data.repository.CrudRepository;
import org.springframework.stereotype.Repository;

/**
 * Redis Repository for managing {@link RefreshToken} entities.
 *
 * <p>Leverages Spring Data Redis to handle key-value storage, serialization, and secondary index
 * lookups (e.g., finding tokens by User ID).
 */
@Repository
public interface RefreshTokenRepository
    extends CrudRepository<@NonNull RefreshToken, @NonNull String> {

  /**
   * Retrieves the refresh tokens of a user (one at most, see {@code RefreshTokenService}) using the
   * secondary index on User ID.
   *
   * @param userId the ID of the user.
   * @return the tokens found.
   */
  List<RefreshToken> findAllByUserId(Long userId);
}
