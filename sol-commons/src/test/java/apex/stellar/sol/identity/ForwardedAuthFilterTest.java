package apex.stellar.sol.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Unit tests of the shared forward-auth filter (secret, identity, public paths). */
class ForwardedAuthFilterTest {

  private static final String SECRET = "secret";

  private final ForwardedAuthFilter filter = new ForwardedAuthFilter(SECRET, "/actuator", "/docs");

  @AfterEach
  void clearContext() {
    SecurityContextHolder.clearContext();
  }

  private static MockHttpServletRequest request(String path) {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
    request.setServletPath(path);
    return request;
  }

  private static MockHttpServletRequest identified() {
    MockHttpServletRequest request = request("/api/things");
    request.addHeader(IdentityHeaders.INTERNAL_SECRET, SECRET);
    request.addHeader(IdentityHeaders.USER_ID, " 42 ");
    request.addHeader(IdentityHeaders.USER_ROLE, " USER ");
    return request;
  }

  private static Authentication authentication() {
    return SecurityContextHolder.getContext().getAuthentication();
  }

  @Test
  @DisplayName("Builds the principal: id, platform role, memberships, actor")
  void shouldAuthenticate() throws Exception {
    MockHttpServletRequest request = identified();
    request.addHeader(IdentityHeaders.MEMBERSHIPS, "12:COACH:WOD_WRITE");
    request.addHeader(IdentityHeaders.ACTOR_ID, "7");
    MockFilterChain chain = new MockFilterChain();

    filter.doFilter(request, new MockHttpServletResponse(), chain);

    StellarPrincipal principal = assertInstanceOf(StellarPrincipal.class, authentication().getPrincipal());
    assertEquals(42L, principal.getId());
    assertEquals("42", principal.getUsername());
    assertEquals("USER", principal.getPlatformRole());
    assertEquals(Map.of(12L, new GymAccess("COACH", Set.of("WOD_WRITE"))), principal.getMemberships());
    assertTrue(principal.isMemberOf(12L));
    assertFalse(principal.isMemberOf(null));
    assertTrue(principal.hasGymPermission(12L, "WOD_WRITE"));
    assertFalse(principal.hasGymPermission(null, "WOD_WRITE"));
    assertEquals(7L, principal.getActorId());
    assertEquals(
        List.of("ROLE_USER"),
        principal.getAuthorities().stream().map(a -> a.getAuthority()).toList());
    assertNotNull(chain.getRequest());
  }

  @Test
  @DisplayName("Wrong or missing secret: 403, chain not called, nothing authenticated")
  void shouldRefuseWithoutSecret() throws Exception {
    for (String secret : new String[] {null, "", "other"}) {
      MockHttpServletRequest request = request("/api/things");
      if (secret != null) {
        request.addHeader(IdentityHeaders.INTERNAL_SECRET, secret);
      }
      request.addHeader(IdentityHeaders.USER_ID, "42");
      request.addHeader(IdentityHeaders.USER_ROLE, "ADMIN");
      MockHttpServletResponse response = new MockHttpServletResponse();
      MockFilterChain chain = new MockFilterChain();

      filter.doFilter(request, response, chain);

      assertEquals(403, response.getStatus(), String.valueOf(secret));
      assertNull(chain.getRequest());
      assertNull(authentication());
    }
  }

  @Test
  @DisplayName("No configured secret: every request refused")
  void shouldRefuseEverythingWithoutConfiguredSecret() throws Exception {
    ForwardedAuthFilter unconfigured = new ForwardedAuthFilter("");
    MockHttpServletRequest request = request("/api/things");
    request.addHeader(IdentityHeaders.INTERNAL_SECRET, "");
    MockHttpServletResponse response = new MockHttpServletResponse();

    unconfigured.doFilter(request, response, new MockFilterChain());

    assertEquals(403, response.getStatus());
  }

  @Test
  @DisplayName("Secret without identity: anonymous request passed on")
  void shouldStayAnonymousWithoutIdentity() throws Exception {
    MockHttpServletRequest request = request("/api/things");
    request.addHeader(IdentityHeaders.INTERNAL_SECRET, SECRET);
    MockFilterChain chain = new MockFilterChain();

    filter.doFilter(request, new MockHttpServletResponse(), chain);

    assertNull(authentication());
    assertNotNull(chain.getRequest());
  }

  @Test
  @DisplayName("Malformed user or actor id: anonymous request passed on")
  void shouldStayAnonymousOnMalformedIds() throws Exception {
    MockHttpServletRequest badUser = identified();
    badUser.removeHeader(IdentityHeaders.USER_ID);
    badUser.addHeader(IdentityHeaders.USER_ID, "x");
    filter.doFilter(badUser, new MockHttpServletResponse(), new MockFilterChain());
    assertNull(authentication());

    MockHttpServletRequest badActor = identified();
    badActor.addHeader(IdentityHeaders.ACTOR_ID, "admin");
    filter.doFilter(badActor, new MockHttpServletResponse(), new MockFilterChain());
    assertNull(authentication());
  }

  @Test
  @DisplayName("Public paths skip the filter, even without secret")
  void shouldSkipPublicPaths() throws Exception {
    MockHttpServletResponse response = new MockHttpServletResponse();
    MockFilterChain chain = new MockFilterChain();

    filter.doFilter(request("/actuator/health"), response, chain);

    assertEquals(200, response.getStatus());
    assertNotNull(chain.getRequest());
  }

  @Test
  @DisplayName("A service can build its own principal from more headers")
  void shouldLetServicesExtendThePrincipal() throws Exception {
    ForwardedAuthFilter custom =
        new ForwardedAuthFilter(SECRET) {
          @Override
          protected StellarPrincipal createPrincipal(
              jakarta.servlet.http.HttpServletRequest request,
              Long userId,
              String platformRole,
              Map<Long, GymAccess> memberships,
              Long actorId) {
            return new StellarPrincipal(userId, "ADMIN", memberships, actorId);
          }
        };

    custom.doFilter(identified(), new MockHttpServletResponse(), new MockFilterChain());

    assertEquals(
        "ADMIN", ((StellarPrincipal) authentication().getPrincipal()).getPlatformRole());
  }
}
