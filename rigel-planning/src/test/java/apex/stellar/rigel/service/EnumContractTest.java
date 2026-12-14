package apex.stellar.rigel.service;

import static org.assertj.core.api.Assertions.assertThat;

import apex.stellar.rigel.model.enums.Discipline;
import apex.stellar.rigel.model.enums.SessionType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Rigel copies Aldebaran's session type and discipline (D263: no code dependency between
 * services). This test reads Aldebaran's source in the monorepo and compares the lists, so that a
 * value added on one side fails the build until the other follows.
 */
class EnumContractTest {

  private static final Path ALDEBARAN_SESSION =
      Path.of(
          "../aldebaran-training/src/main/java/apex/stellar/aldebaran/model/entities/Session.java");

  private static List<String> aldebaranValues(String enumName) throws IOException {
    String source = Files.readString(ALDEBARAN_SESSION);
    Matcher m =
        Pattern.compile("enum " + enumName + "\\s*\\{([^;}]*)[;}]", Pattern.DOTALL).matcher(source);
    assertThat(m.find()).as("enum %s in Aldebaran's Session", enumName).isTrue();
    return Arrays.stream(m.group(1).split(","))
        .map(v -> v.replaceAll("(?s)/\\*.*?\\*/", "").strip())
        .filter(v -> !v.isEmpty())
        .toList();
  }

  private static List<String> names(Enum<?>[] values) {
    return Arrays.stream(values).map(Enum::name).toList();
  }

  @Test
  void disciplinesMatchAldebaran() throws IOException {
    assertThat(names(Discipline.values())).isEqualTo(aldebaranValues("Discipline"));
  }

  @Test
  void sessionTypesMatchAldebaran() throws IOException {
    assertThat(names(SessionType.values())).isEqualTo(aldebaranValues("SessionType"));
  }
}
