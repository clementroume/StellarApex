package apex.stellar.sol.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import apex.stellar.sol.identity.IdentityHeaders;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Unit tests of the internal API guard and of the shared secret comparison. */
class InternalSecretFilterTest {

  private static MockHttpServletResponse call(InternalSecretFilter filter, String secret)
      throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/internal/things");
    if (secret != null) {
      request.addHeader(IdentityHeaders.INTERNAL_SECRET, secret);
    }
    MockHttpServletResponse response = new MockHttpServletResponse();
    MockFilterChain chain = new MockFilterChain();
    filter.doFilter(request, response, chain);
    if (response.getStatus() == 200) {
      assertNotNull(chain.getRequest());
    } else {
      assertNull(chain.getRequest());
    }
    return response;
  }

  @Test
  @DisplayName("The right secret goes through; anything else gets a bare 404")
  void shouldHideTheInternalApi() throws Exception {
    InternalSecretFilter filter = new InternalSecretFilter("s3cret");

    assertEquals(200, call(filter, "s3cret").getStatus());
    assertEquals(404, call(filter, "other").getStatus());
    assertEquals(404, call(filter, "").getStatus());
    assertEquals(404, call(filter, null).getStatus());
  }

  @Test
  @DisplayName("A blank configured secret refuses every call")
  void shouldRefuseWithoutConfiguredSecret() throws Exception {
    assertEquals(404, call(new InternalSecretFilter(""), "").getStatus());
    assertEquals(404, call(new InternalSecretFilter(null), "x").getStatus());
  }

  @Test
  @DisplayName("Secret comparison")
  void shouldMatchOnlyTheConfiguredSecret() {
    assertTrue(new InternalSecret("a").matches("a"));
    assertFalse(new InternalSecret("a").matches("b"));
    assertFalse(new InternalSecret("a").matches(null));
    assertFalse(new InternalSecret(null).matches(""));
  }
}
