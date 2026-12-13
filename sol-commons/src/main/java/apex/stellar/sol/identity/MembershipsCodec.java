package apex.stellar.sol.identity;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Format of {@link IdentityHeaders#MEMBERSHIPS}: one entry per usable membership, {@code
 * gymId:ROLE:PERM+PERM}, entries joined by {@code ,} (e.g. {@code
 * 12:COACH:WOD_WRITE+SCORE_VERIFY,15:ATHLETE:}). Antares writes it, downstream services read it.
 */
public final class MembershipsCodec {

  private static final Logger log = LoggerFactory.getLogger(MembershipsCodec.class);

  private MembershipsCodec() {}

  /**
   * Formats one membership.
   *
   * @param gymId The gym.
   * @param role The role in that gym.
   * @param permissions The effective permissions in that gym.
   * @return The entry, {@code gymId:ROLE:PERM+PERM} (empty permission part when there are none).
   */
  public static String formatEntry(Long gymId, GymRole role, Collection<Permission> permissions) {
    String perms = permissions.stream().map(Permission::name).collect(Collectors.joining("+"));
    return gymId + ":" + role.name() + ":" + perms;
  }

  /**
   * Joins formatted entries into the header value.
   *
   * @param entries Entries from {@link #formatEntry}, in the order to send.
   * @return The header value, empty when there are none.
   */
  public static String join(Collection<String> entries) {
    return String.join(",", entries);
  }

  /**
   * Parses the header. Tolerant: a malformed entry is skipped (and logged), the others are kept.
   *
   * @param header The raw header value (may be null or blank).
   * @return The memberships keyed by gym ID (never null, unmodifiable).
   */
  public static Map<Long, GymAccess> parse(String header) {
    if (header == null || header.isBlank()) {
      return Map.of();
    }
    Map<Long, GymAccess> memberships = new HashMap<>();
    for (String entry : header.split(",")) {
      if (entry.isBlank()) {
        continue;
      }
      String[] parts = entry.split(":", 3);
      try {
        Long gymId = Long.parseLong(parts[0].trim());
        String role = parts.length > 1 ? parts[1].trim() : "";
        if (role.isEmpty()) {
          throw new IllegalArgumentException("missing role");
        }
        Set<String> permissions =
            parts.length > 2
                ? Arrays.stream(parts[2].split("\\+"))
                    .map(String::trim)
                    .filter(p -> !p.isEmpty())
                    .collect(Collectors.toSet())
                : Set.of();
        memberships.put(gymId, new GymAccess(role, permissions));
      } catch (IllegalArgumentException e) {
        log.warn("Skipping malformed membership entry '{}': {}", entry, e.getMessage());
      }
    }
    return Map.copyOf(memberships);
  }
}
