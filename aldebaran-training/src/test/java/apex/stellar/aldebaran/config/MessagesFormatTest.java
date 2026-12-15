package apex.stellar.aldebaran.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Spring formats a message with MessageFormat only when it has arguments: a message with a
 * {@code {0}} needs its apostrophes doubled ({@code d''un}), one without keeps them single, or the
 * user reads {@code d''un} or a broken text.
 */
class MessagesFormatTest {

  private static final Pattern ARGUMENT = Pattern.compile("\\{\\d+}");
  private static final Pattern SINGLE_QUOTE = Pattern.compile("(?<!')'(?!')");

  @ParameterizedTest
  @ValueSource(strings = {"messages.properties", "messages_fr.properties"})
  void apostrophesFollowTheArguments(String file) throws IOException {
    Properties messages = new Properties();
    try (InputStream in = getClass().getClassLoader().getResourceAsStream(file)) {
      assertThat(in).as(file).isNotNull();
      messages.load(in);
    }
    List<String> wrong = new ArrayList<>();
    for (String key : messages.stringPropertyNames()) {
      String value = messages.getProperty(key);
      boolean formatted = ARGUMENT.matcher(value).find();
      if (formatted ? SINGLE_QUOTE.matcher(value).find() : value.contains("''")) {
        wrong.add(key);
      }
    }
    assertThat(wrong).as(file).isEmpty();
  }
}
