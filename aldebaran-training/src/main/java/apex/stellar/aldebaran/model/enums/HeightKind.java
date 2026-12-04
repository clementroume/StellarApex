package apex.stellar.aldebaran.model.enums;

import java.util.Collection;
import org.jspecify.annotations.Nullable;

/** The height a WOD line of a movement may prescribe (lot E, phase 5 ter). */
public enum HeightKind {
  // A plyo box: box jump, step-up, burpee box jump (three heights); box squat, box pistol
  BOX("BOX"),
  // A target or a length to reach: wall-ball target, rope climb, burpee to target
  TARGET(null),
  // A deficit, only on a line with DEFICIT: handstand push-up, deadlift (lot E, phase 5 quinquies)
  DEFICIT("DEFICIT"),
  // A platform, only on a line with TO_PLATFORM: atlas stone
  PLATFORM("TO_PLATFORM");

  private final @Nullable String condition;

  HeightKind(@Nullable String condition) {
    this.condition = condition;
  }

  /**
   * The equipment or technique a line needs for this height, null when always.
   *
   * @return The value (BOX, DEFICIT, TO_PLATFORM), or null.
   */
  public @Nullable String condition() {
    return condition;
  }

  /**
   * Whether a line of a movement of this kind may prescribe a height: a box only when the line holds
   * one (written or implied), a deficit or a platform only with its technique.
   *
   * @param equipment The line's equipment, the implied one included.
   * @param techniques The line's techniques.
   * @return True when the height applies.
   */
  public boolean appliesTo(Collection<String> equipment, Collection<String> techniques) {
    return condition == null || equipment.contains(condition) || techniques.contains(condition);
  }
}
