package apex.stellar.antares.config;

import static org.springframework.security.config.Customizer.withDefaults;

import apex.stellar.sol.internal.InternalSecretFilter;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Main security configuration for the Antares API.
 *
 * <p>This configuration establishes a stateless security architecture using JWTs (JSON Web Tokens)
 * stored in HttpOnly cookies, reinforced by Double-Submit Cookie CSRF protection. It integrates
 * with Spring Security's OAuth2 Resource Server to handle token validation and principal
 * extraction.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

  private final JwtAuthenticationFilter jwtAuthenticationFilter;
  private final ProblemDetailAuthenticationEntryPoint authenticationEntryPoint;
  private final ProblemDetailAccessDeniedHandler accessDeniedHandler;

  @Value("${cors.allowed-origins}")
  private String allowedOrigins;

  @Value("${application.security.internal-secret}")
  private String internalSecret;

  /**
   * Filter chain of the internal API ({@code /antares/internal/**}), called by Aldebaran on the
   * Docker network: no cookie, only the shared secret checked by {@link InternalSecretFilter} (404
   * without it). Evaluated before the main chain. CSRF protection stays on: the internal API is
   * read-only (GET), which CSRF never blocks.
   *
   * @param http The {@link HttpSecurity} builder.
   * @return The configured {@link SecurityFilterChain}.
   */
  @Bean
  @Order(1)
  public SecurityFilterChain internalFilterChain(HttpSecurity http) {

    http.securityMatcher("/antares/internal/**")
        .addFilterBefore(
            new InternalSecretFilter(internalSecret), UsernamePasswordAuthenticationFilter.class)
        .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

    return http.build();
  }

  /**
   * Configures the primary security filter chain for the application.
   *
   * @param http The {@link HttpSecurity} builder.
   * @return The configured {@link SecurityFilterChain}.
   */
  @Bean
  @Order(2)
  public SecurityFilterChain securityFilterChain(
      HttpSecurity http, CsrfTokenRepository csrfTokenRepository) {

    http.cors(withDefaults()) // Delegate to the corsConfigurationSource bean
        .csrf(
            csrf ->
                csrf.spa()
                    .csrfTokenRepository(csrfTokenRepository)
                    // Keep the XSRF-TOKEN stable: the default strategy rotates it on every request
                    // authenticated by JwtAuthenticationFilter (no session), so a GET answered
                    // while a POST is in flight invalidated the POST's header.
                    .sessionAuthenticationStrategy((authentication, request, response) -> {})
                    .ignoringRequestMatchers(
                        "/antares/auth/register",
                        "/antares/auth/login",
                        "/antares/auth/refresh-token",
                        // Anonymous, token-based flows: no ambient credential to protect
                        "/antares/auth/password/forgot",
                        "/antares/auth/password/reset",
                        "/antares/auth/email/verify",
                        "/actuator/**"))
        .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
        .authorizeHttpRequests(
            auth ->
                auth
                    // Allow unauthenticated access to auth endpoints, docs, and actuators
                    .requestMatchers(
                        "/antares/auth/**", "/antares-docs", "/antares-docs/**", "/actuator/**")
                    .permitAll()
                    // Require authentication for all other endpoints
                    .anyRequest()
                    .authenticated())
        // Missing/expired access token: 401 (lets Sirius refresh), never the default 403
        .exceptionHandling(
            exceptions ->
                exceptions
                    .authenticationEntryPoint(authenticationEntryPoint)
                    // CSRF rejection: 403 ProblemDetail CSRF_INVALID, not a sendError via /error
                    .accessDeniedHandler(accessDeniedHandler))
        .sessionManagement(
            session ->
                session
                    // Enforce statelessness; no HttpSession will be created or used
                    .sessionCreationPolicy(SessionCreationPolicy.STATELESS));

    return http.build();
  }

  /**
   * The CSRF token repository (cookie readable by Sirius), shared with {@link CsrfTokenRotator}.
   *
   * @return the cookie repository.
   */
  @Bean
  public CsrfTokenRepository csrfTokenRepository() {
    return CookieCsrfTokenRepository.withHttpOnlyFalse();
  }

  /**
   * Defines the Cross-Origin Resource Sharing (CORS) configuration.
   *
   * <p>Allows the Angular frontend to communicate with this API, exposing the necessary headers and
   * allowing credentials (cookies).
   *
   * @return The CORS configuration source.
   */
  @Bean
  public CorsConfigurationSource corsConfigurationSource() {
    CorsConfiguration configuration = new CorsConfiguration();
    configuration.setAllowedOriginPatterns(List.of(allowedOrigins));
    configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
    configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-XSRF-TOKEN"));
    configuration.setAllowCredentials(true); // Essential for Cookie-based auth

    UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/**", configuration);
    return source;
  }
}
