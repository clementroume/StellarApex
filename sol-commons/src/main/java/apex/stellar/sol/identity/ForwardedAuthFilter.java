package apex.stellar.sol.identity;

import apex.stellar.sol.internal.InternalSecret;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates a downstream API request from the identity headers Traefik forwards after Antares'
 * forward-auth ({@link IdentityHeaders}).
 *
 * <ol>
 *   <li>Without the shared {@link IdentityHeaders#INTERNAL_SECRET} the request did not come through
 *       Traefik: 403, nothing else is read.
 *   <li>With a user id and a platform role, the principal is built ({@link #createPrincipal}) and
 *       put in the security context; malformed ids leave the request anonymous (logged).
 *   <li>Without them the request stays anonymous, and the service's rules decide.
 * </ol>
 *
 * <p>Membership parsing is tolerant ({@link MembershipsCodec#parse}). Paths starting with one of
 * the public prefixes (documentation, actuator) skip the filter.
 *
 * <p>Not a Spring bean on purpose: each service adds it to its own filter chain.
 */
public class ForwardedAuthFilter extends OncePerRequestFilter {

  private static final Logger log = LoggerFactory.getLogger(ForwardedAuthFilter.class);

  private final InternalSecret secret;
  private final List<String> publicPathPrefixes;

  /**
   * Creates the filter.
   *
   * @param internalSecret The shared secret; a blank secret rejects every request.
   * @param publicPathPrefixes Servlet path prefixes that skip the filter (e.g. {@code /actuator}).
   */
  public ForwardedAuthFilter(String internalSecret, String... publicPathPrefixes) {
    this.secret = new InternalSecret(internalSecret);
    this.publicPathPrefixes = List.of(publicPathPrefixes);
  }

  /**
   * Builds the principal of an identified request. Override it to read more headers.
   *
   * @param request The request (for service-specific headers).
   * @param userId The user id.
   * @param platformRole The platform role, trimmed.
   * @param memberships The parsed memberships.
   * @param actorId The support-session admin, or null.
   * @return The principal put in the security context.
   */
  protected StellarPrincipal createPrincipal(
      HttpServletRequest request,
      Long userId,
      String platformRole,
      Map<Long, GymAccess> memberships,
      @Nullable Long actorId) {
    return new StellarPrincipal(userId, platformRole, memberships, actorId);
  }

  @Override
  protected void doFilterInternal(
      @NonNull HttpServletRequest request,
      @NonNull HttpServletResponse response,
      @NonNull FilterChain chain)
      throws ServletException, IOException {

    if (!secret.matches(request.getHeader(IdentityHeaders.INTERNAL_SECRET))) {
      response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access Denied: Invalid Internal Secret");
      return;
    }

    String userIdStr = request.getHeader(IdentityHeaders.USER_ID);
    String platformRole = request.getHeader(IdentityHeaders.USER_ROLE);

    if (userIdStr != null && hasText(platformRole)) {
      try {
        Long userId = Long.parseLong(userIdStr.trim());
        String actorIdStr = request.getHeader(IdentityHeaders.ACTOR_ID);
        Long actorId = hasText(actorIdStr) ? Long.parseLong(actorIdStr.trim()) : null;

        StellarPrincipal principal =
            createPrincipal(
                request,
                userId,
                platformRole.trim(),
                MembershipsCodec.parse(request.getHeader(IdentityHeaders.MEMBERSHIPS)),
                actorId);

        var auth =
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
      } catch (NumberFormatException e) {
        log.warn(
            "Failed to parse identity headers. userId='{}', actorId='{}'. Error: {}",
            userIdStr,
            request.getHeader(IdentityHeaders.ACTOR_ID),
            e.getMessage());
      }
    }
    chain.doFilter(request, response);
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    String path = request.getServletPath();
    return publicPathPrefixes.stream().anyMatch(path::startsWith);
  }

  private static boolean hasText(String value) {
    return value != null && !value.isBlank();
  }
}
