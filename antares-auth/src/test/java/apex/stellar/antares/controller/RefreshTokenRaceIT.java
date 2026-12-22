package apex.stellar.antares.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import apex.stellar.antares.config.BaseIntegrationTest;
import apex.stellar.antares.dto.ResetPasswordRequest;
import apex.stellar.antares.model.User;
import apex.stellar.antares.repository.redis.RefreshTokenRepository;
import apex.stellar.antares.service.AccountTokenService;
import apex.stellar.antares.service.AccountTokenService.Purpose;
import apex.stellar.antares.service.RefreshTokenService;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Parallel refreshes sent with the same cookies (several tabs, responses in any order) keep one live
 * session, which a logout or a password reset ends at once, grace period included (D330, D331).
 */
class RefreshTokenRaceIT extends BaseIntegrationTest {

  private static final String EMAIL = "race@example.com";
  private static final String PASSWORD = "password123";
  private static final String ACCESS = "stellar_access_token";
  private static final String REFRESH = "stellar_refresh_token";

  @Autowired private RefreshTokenRepository refreshTokenRepository;
  @Autowired private AccountTokenService accountTokenService;
  @Autowired private RefreshTokenService refreshTokenService;
  @Autowired private TransactionTemplate transactionTemplate;

  private Cookie[] cookies;
  private Cookie old;
  private User user;

  @BeforeEach
  void signIn() throws Exception {
    cookies = registerAndLogin(EMAIL, PASSWORD);
    old = Arrays.stream(cookies).filter(c -> REFRESH.equals(c.getName())).findFirst().orElseThrow();
    user = userRepository.findByEmail(EMAIL).orElseThrow();
  }

  @RepeatedTest(5)
  @DisplayName("Parallel refreshes: all succeed, a single one hands out the refresh cookie")
  void parallelRefreshes_keepOneSession() throws Exception {
    List<MockHttpServletResponse> responses = refreshInParallel(4);

    assertThat(responses).allSatisfy(r -> {
      assertThat(r.getStatus()).isEqualTo(200);
      assertThat(r.getCookie(ACCESS)).isNotNull();
    });
    List<Cookie> handedOut =
        responses.stream().map(r -> r.getCookie(REFRESH)).filter(c -> c != null).toList();
    // One cookie written, so the browser holds it whatever the order of the responses
    assertThat(handedOut).hasSize(1);
    assertThat(refreshTokenRepository.findAllByUserId(user.getId())).hasSize(1);

    assertThat(refresh(handedOut.getFirst()).getCookie(REFRESH)).isNotNull();
  }

  @Test
  @DisplayName("The replaced token follows its session, and opens nothing once it is replaced")
  void graceEndsWithTheSession() throws Exception {
    Cookie next = refresh(refresh(old).getCookie(REFRESH)).getCookie(REFRESH);
    // Replaced twice within the grace period: still the same session
    assertThat(refresh(old).getStatus()).isEqualTo(200);

    // A new sign-in replaces the session: neither token of the previous one opens it
    login(EMAIL, PASSWORD);

    assertThat(refresh(old).getStatus()).isEqualTo(404);
    assertThat(refresh(next).getStatus()).isEqualTo(404);
  }

  @Test
  @DisplayName("Logout ends the session at once, grace period included")
  void logout_endsGrace() throws Exception {
    List<MockHttpServletResponse> responses = refreshInParallel(2);

    logout(responses.getFirst().getCookie(ACCESS));

    assertNoSession(responses);
  }

  @Test
  @DisplayName("Password reset ends the session at once, grace period included")
  void passwordReset_endsGrace() throws Exception {
    List<MockHttpServletResponse> responses = refreshInParallel(2);

    postJson(
        "/antares/auth/password/reset",
        new ResetPasswordRequest(
            accountTokenService.issue(user, Purpose.PASSWORD_RESET), "brandNewPass1", "brandNewPass1"),
        204);

    assertNoSession(responses);
  }

  @Test
  @DisplayName("A refresh waiting for a session that is ending does not bring it back")
  void refreshDuringSessionEnd_isRefused() throws Exception {
    CountDownLatch ended = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      Future<?> ending =
          pool.submit(
              () ->
                  transactionTemplate.executeWithoutResult(
                      tx -> {
                        // Takes the lock while the token is still there, as a slow logout would
                        userRepository.lockById(user.getId());
                        ended.countDown();
                        await(release);
                        refreshTokenService.deleteTokenForUser(user);
                      }));
      assertThat(ended.await(5, TimeUnit.SECONDS)).isTrue();
      Future<MockHttpServletResponse> refresh = pool.submit(() -> refresh(old));
      Thread.sleep(300);
      assertThat(refresh.isDone()).isFalse();
      release.countDown();
      ending.get(5, TimeUnit.SECONDS);

      assertThat(refresh.get(5, TimeUnit.SECONDS).getStatus()).isEqualTo(404);
    }
    assertThat(refreshTokenRepository.findAllByUserId(user.getId())).isEmpty();
  }

  @Test
  @DisplayName("Redis never holds a raw token")
  void redisHoldsHashesOnly() throws Exception {
    String next = refresh(old).getCookie(REFRESH).getValue();

    Set<String> rotated = redisTemplate.keys("refresh_token_rotated:*");
    assertThat(rotated).hasSize(1);
    assertThat(redisTemplate.keys("*")).noneMatch(k -> k.contains(next) || k.contains(old.getValue()));
    assertThat(redisTemplate.opsForValue().get(rotated.iterator().next()))
        .doesNotContain(next, old.getValue());
  }

  @Test
  @DisplayName("Logout with an expired access token ends the session of the refresh token (D331)")
  void logout_withRefreshTokenOnly() throws Exception {
    logout(old);

    assertThat(refresh(old).getStatus()).isEqualTo(404);
  }

  @Test
  @DisplayName("Logout without any live session still clears the cookies (D331)")
  void logout_withoutSession() throws Exception {
    logout(new Cookie(REFRESH, "unknown"));
    logout(null);

    // Someone else's session is untouched
    assertThat(refresh(old).getStatus()).isEqualTo(200);
  }

  // --- helpers ---

  private MockHttpServletResponse refresh(Cookie token) throws Exception {
    return mockMvc
        .perform(post("/antares/auth/refresh-token").secure(true).cookie(token))
        .andReturn()
        .getResponse();
  }

  private List<MockHttpServletResponse> refreshInParallel(int requests) throws Exception {
    CyclicBarrier start = new CyclicBarrier(requests);
    Callable<MockHttpServletResponse> request =
        () -> {
          start.await(5, TimeUnit.SECONDS);
          return refresh(old);
        };
    List<MockHttpServletResponse> responses = new ArrayList<>();
    try (ExecutorService pool = Executors.newFixedThreadPool(requests)) {
      List<Future<MockHttpServletResponse>> running = new ArrayList<>();
      for (int i = 0; i < requests; i++) {
        running.add(pool.submit(request));
      }
      for (Future<MockHttpServletResponse> response : running) {
        responses.add(response.get(20, TimeUnit.SECONDS));
      }
    }
    return responses;
  }

  private void logout(Cookie session) throws Exception {
    String xsrf = getXsrfToken(cookies);
    var request =
        post("/antares/auth/logout")
            .secure(true)
            .cookie(new Cookie("XSRF-TOKEN", xsrf))
            .header("X-XSRF-TOKEN", xsrf);
    if (session != null) {
      request.cookie(session);
    }
    mockMvc
        .perform(request)
        .andExpect(status().isOk())
        .andExpect(cookie().maxAge(ACCESS, 0))
        .andExpect(cookie().maxAge(REFRESH, 0))
        .andExpect(cookie().maxAge("support_token", 0));
  }

  private void assertNoSession(List<MockHttpServletResponse> responses) throws Exception {
    assertThat(refresh(old).getStatus()).isEqualTo(404);
    for (MockHttpServletResponse response : responses) {
      if (response.getCookie(REFRESH) != null) {
        assertThat(refresh(response.getCookie(REFRESH)).getStatus()).isEqualTo(404);
      }
    }
    assertThat(refreshTokenRepository.findAllByUserId(user.getId())).isEmpty();
  }

  private void postJson(String url, Object body, int expected) throws Exception {
    mockMvc
        .perform(
            post(url)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(body)))
        .andExpect(status().is(expected));
  }

  private static void await(CountDownLatch latch) {
    try {
      assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }
}
