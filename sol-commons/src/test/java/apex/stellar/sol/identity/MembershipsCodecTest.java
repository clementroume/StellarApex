package apex.stellar.sol.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Unit tests of the {@code X-Auth-Memberships} format, written by Antares and read downstream. */
class MembershipsCodecTest {

  @Test
  @DisplayName("Formats an entry with its permissions, or an empty permission part")
  void shouldFormatEntries() {
    assertEquals(
        "12:COACH:WOD_WRITE+SCORE_VERIFY",
        MembershipsCodec.formatEntry(
            12L, GymRole.COACH, List.of(Permission.WOD_WRITE, Permission.SCORE_VERIFY)));
    assertEquals("15:ATHLETE:", MembershipsCodec.formatEntry(15L, GymRole.ATHLETE, List.of()));
    assertEquals(
        "12:COACH:WOD_WRITE,15:ATHLETE:",
        MembershipsCodec.join(List.of("12:COACH:WOD_WRITE", "15:ATHLETE:")));
    assertEquals("", MembershipsCodec.join(List.of()));
  }

  @Test
  @DisplayName("Reads back what it writes")
  void shouldRoundTrip() {
    String header =
        MembershipsCodec.join(
            List.of(
                MembershipsCodec.formatEntry(12L, GymRole.OWNER, List.of(Permission.values())),
                MembershipsCodec.formatEntry(15L, GymRole.ATHLETE, List.of())));

    Map<Long, GymAccess> parsed = MembershipsCodec.parse(header);

    assertEquals(Set.of(12L, 15L), parsed.keySet());
    assertEquals("OWNER", parsed.get(12L).role());
    for (Permission permission : Permission.values()) {
      assertTrue(parsed.get(12L).hasPermission(permission.name()));
    }
    assertTrue(parsed.get(15L).permissions().isEmpty());
  }

  @Test
  @DisplayName("Blank header: no membership")
  void shouldReadBlankAsEmpty() {
    assertTrue(MembershipsCodec.parse(null).isEmpty());
    assertTrue(MembershipsCodec.parse(" ").isEmpty());
  }

  @Test
  @DisplayName("Malformed entries are skipped, valid ones kept, unknown permissions kept as text")
  void shouldSkipMalformedEntries() {
    assertEquals(
        Map.of(
            15L, new GymAccess("OWNER", Set.of("WOD_WRITE")),
            16L, new GymAccess("COACH", Set.of("FUTURE_PERMISSION"))),
        MembershipsCodec.parse(
            "abc:COACH:WOD_WRITE,13,14::WOD_WRITE,,15:OWNER:WOD_WRITE+ +,16:COACH:FUTURE_PERMISSION"));
  }
}
