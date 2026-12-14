package apex.stellar.rigel.config;

import static org.springframework.security.config.Customizer.withDefaults;

import apex.stellar.sol.identity.IdentityHeaders;
import java.util.ArrayList;
import java.util.List;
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
 * Spring Security of Rigel: no login here, the identity comes from the headers Antares sets through
 * Traefik (sol-commons {@code ForwardedAuthFilter}, checked with the internal secret).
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
   * The filter chain: documentation and actuator open, everything else authenticated.
   *
   * @param http The {@link HttpSecurity} to configure.
   * @return The chain.
   */
  @Bean
  public SecurityFilterChain securityFilterChain(HttpSecurity http) {
    var forwardedAuthFilter =
        new apex.stellar.sol.identity.ForwardedAuthFilter(
            internalSecret, "/actuator", "/rigel-docs");
    http.cors(withDefaults())
        .csrf(AbstractHttpConfigurer::disable)
        .authorizeHttpRequests(
            auth ->
                auth.requestMatchers("/rigel-docs", "/rigel-docs/**", "/actuator/**")
                    .permitAll()
                    .anyRequest()
                    .authenticated())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .addFilterBefore(forwardedAuthFilter, UsernamePasswordAuthenticationFilter.class);
    return http.build();
  }

  /**
   * CORS settings.
   *
   * @return The CORS source.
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
}
