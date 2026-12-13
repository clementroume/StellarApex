package apex.stellar.sol.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * The secret shared by the StellarApex services ({@code application.security.internal-secret},
 * sent in {@link apex.stellar.sol.identity.IdentityHeaders#INTERNAL_SECRET}). Compared in constant
 * time; a blank configured secret matches nothing, so a service missing its configuration refuses
 * every call instead of accepting them.
 */
public final class InternalSecret {

  private final byte[] expected;

  /**
   * Creates the matcher.
   *
   * @param secret The configured secret; null or empty rejects everything.
   */
  public InternalSecret(String secret) {
    this.expected = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
  }

  /**
   * Checks a provided value.
   *
   * @param provided The value received (may be null).
   * @return true only when a secret is configured and the value equals it.
   */
  public boolean matches(String provided) {
    return expected.length > 0
        && provided != null
        && MessageDigest.isEqual(expected, provided.getBytes(StandardCharsets.UTF_8));
  }
}
