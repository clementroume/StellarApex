package apex.stellar.aldebaran.config;

import static org.springframework.security.config.Customizer.withDefaults;

import apex.stellar.aldebaran.model.enums.AgeGroup;
import apex.stellar.aldebaran.model.enums.Division;
import apex.stellar.aldebaran.security.AldebaranUserPrincipal;
import apex.stellar.aldebaran.security.SupportSessionAuditFilter;
import apex.stellar.sol.identity.GymAccess;
import apex.stellar.sol.identity.IdentityHeaders;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Configuration class for Spring Security. Configures CORS, CSRF, session management, and custom
 * authentication filters to handle internal requests forwarded from the API Gateway.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

  @Value("${cors.allowed-origins}")
  private String allowedOrigins;

  @Value("${application.security.internal-secret}")
  private String internalSecret;

  /**
   * Configures the security filter chain.
   *
   * @param http the {@link HttpSecurity} to modify
   * @return the built {@link SecurityFilterChain}
   */
  @Bean
  public SecurityFilterChain securityFilterChain(HttpSecurity http) {

    ForwardedAuthFilter forwardedAuthFilter = new ForwardedAuthFilter(internalSecret);

    http.cors(withDefaults())
        .csrf(AbstractHttpConfigurer::disable)
        .authorizeHttpRequests(
            auth ->
                auth
                    // Allow unauthenticated access to documentation and actuator endpoints
                    .requestMatchers("/aldebaran-docs", "/aldebaran-docs/**", "/actuator/**")
                    .permitAll()
                    // All other endpoints require authentication
                    .anyRequest()
                    .authenticated())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .addFilterBefore(forwardedAuthFilter, UsernamePasswordAuthenticationFilter.class)
        // Support session: audit writes once the principal (and its actor) is known
        .addFilterAfter(new SupportSessionAuditFilter(), ForwardedAuthFilter.class);
    return http.build();
  }

  /**
   * Configures CORS settings for the application.
   *
   * @return a {@link CorsConfigurationSource} with the defined settings
   */
  @Bean
  public CorsConfigurationSource corsConfigurationSource() {
    CorsConfiguration configuration = new CorsConfiguration();
    configuration.setAllowedOriginPatterns(List.of(allowedOrigins));
    configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
    List<String> allowedHeaders = new ArrayList<>(List.of("Authorization", "Content-Type"));
    allowedHeaders.addAll(IdentityHeaders.FORWARDED);
    configuration.setAllowedHeaders(allowedHeaders);
    configuration.setAllowCredentials(true);

    UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/**", configuration);
    return source;
  }

  /**
   * The shared forward-auth filter ({@link apex.stellar.sol.identity.ForwardedAuthFilter}: internal
   * secret, user id, platform role, memberships, support-session actor), plus the two athlete facts
   * Aldebaran copies on the user's own scores:
   *
   * <ul>
   *   <li>{@code X-Auth-User-Division}: {@code MEN} or {@code WOMEN}, empty when not chosen
   *       (optional; unknown values are ignored);
   *   <li>{@code X-Auth-User-Birth-Year}: the birth year, empty when not given (optional; only used
   *       to derive the age group of the user's own scores, never stored).
   * </ul>
   */
  static class ForwardedAuthFilter extends apex.stellar.sol.identity.ForwardedAuthFilter {

    ForwardedAuthFilter(String internalSecret) {
      super(internalSecret, "/actuator", "/aldebaran-docs");
    }

    @Override
    protected AldebaranUserPrincipal createPrincipal(
        HttpServletRequest request,
        Long userId,
        String platformRole,
        Map<Long, GymAccess> memberships,
        @Nullable Long actorId) {
      return AldebaranUserPrincipal.builder()
          .id(userId)
          .platformRole(platformRole)
          .memberships(memberships)
          .division(Division.parse(request.getHeader(IdentityHeaders.USER_DIVISION)))
          .birthYear(AgeGroup.parseBirthYear(request.getHeader(IdentityHeaders.USER_BIRTH_YEAR)))
          .actorId(actorId)
          .build();
    }
  }
}
