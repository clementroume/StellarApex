package apex.stellar.sol.time;

import java.time.Clock;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * The clock of every time-based rule, replaceable in tests (a test or a service defining its own
 * {@link Clock} bean wins).
 */
@AutoConfiguration
public class SolClockAutoConfiguration {

  /**
   * System clock in UTC: instants are stored as such, local days are placed with each gym's time
   * zone.
   *
   * @return The clock.
   */
  @Bean
  @ConditionalOnMissingBean
  public Clock clock() {
    return Clock.systemUTC();
  }
}
