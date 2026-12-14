package apex.stellar.rigel;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point of Rigel, the planning service (lot F): tracks, the recurring week, dated classes,
 * bookings and attendance of physical boxes. Talks to Aldebaran through events only, to Antares
 * through its internal API.
 */
@SpringBootApplication(exclude = {UserDetailsServiceAutoConfiguration.class})
@EnableCaching
@EnableScheduling
@SuppressWarnings("java:S1118")
public class RigelPlanning {

  /**
   * Starts the service.
   *
   * @param args Command line arguments.
   */
  static void main(String[] args) {
    SpringApplication.run(RigelPlanning.class, args);
  }
}
