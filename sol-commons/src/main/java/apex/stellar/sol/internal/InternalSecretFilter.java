package apex.stellar.sol.internal;

import apex.stellar.sol.identity.IdentityHeaders;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.jspecify.annotations.NonNull;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Guards a service's internal API (e.g. {@code /antares/internal/**}): only callers presenting the
 * shared {@link IdentityHeaders#INTERNAL_SECRET} get through. Anyone else receives a bare 404, so
 * the API does not reveal that it exists. The secret is compared in constant time.
 *
 * <p>Not a Spring bean on purpose: it is only added to the internal filter chain, never registered
 * as a global servlet filter.
 */
public class InternalSecretFilter extends OncePerRequestFilter {

  private final InternalSecret secret;

  /**
   * Creates the filter.
   *
   * @param internalSecret The shared secret; a blank secret rejects every request.
   */
  public InternalSecretFilter(String internalSecret) {
    this.secret = new InternalSecret(internalSecret);
  }

  @Override
  protected void doFilterInternal(
      @NonNull HttpServletRequest request,
      @NonNull HttpServletResponse response,
      @NonNull FilterChain filterChain)
      throws ServletException, IOException {

    if (!secret.matches(request.getHeader(IdentityHeaders.INTERNAL_SECRET))) {
      response.sendError(HttpServletResponse.SC_NOT_FOUND);
      return;
    }
    filterChain.doFilter(request, response);
  }
}
