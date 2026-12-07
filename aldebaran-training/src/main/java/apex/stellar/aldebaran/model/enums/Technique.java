package apex.stellar.aldebaran.model.enums;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/** Defines specific variations, styles, or modifications applied to a standard movement. */
@Getter
@RequiredArgsConstructor
public enum Technique {

  // --- Execution style & Tempo ---
  STRICT(TechniqueCategory.STYLE),
  KIPPING(TechniqueCategory.STYLE),
  BUTTERFLY(TechniqueCategory.STYLE),
  TEMPO(TechniqueCategory.STYLE),
  PAUSED(TechniqueCategory.STYLE),
  NEGATIVES(TechniqueCategory.STYLE),
  HAND_RELEASE(TechniqueCategory.STYLE),
  TOUCH_AND_GO(TechniqueCategory.STYLE),
  JUMPING(TechniqueCategory.STYLE),
  PUSH(TechniqueCategory.STYLE),
  RUSSIAN(TechniqueCategory.STYLE),
  AMERICAN(TechniqueCategory.STYLE),
  STEP(TechniqueCategory.STYLE),

  // --- Reception (clean, snatch, jerk) ---
  MUSCLE(TechniqueCategory.RECEPTION),
  POWER(TechniqueCategory.RECEPTION),
  SQUAT(TechniqueCategory.RECEPTION),
  SPLIT(TechniqueCategory.RECEPTION),

  // --- Amplitude ---
  CHEST_TO_BAR(TechniqueCategory.AMPLITUDE),
  KNEE_RAISE(TechniqueCategory.AMPLITUDE),
  KNEES_TO_ELBOWS(TechniqueCategory.AMPLITUDE),
  TOES_TO_BAR(TechniqueCategory.AMPLITUDE),
  HALF(TechniqueCategory.AMPLITUDE),
  // Straight legs raised to horizontal (Hanging Leg Raise)
  LEG_RAISE(TechniqueCategory.AMPLITUDE),
  // Part of the range only (Partial Wall Walk)
  PARTIAL(TechniqueCategory.AMPLITUDE),

  // --- Rope rotations ---
  SINGLE_UNDER(TechniqueCategory.ROTATIONS),
  DOUBLE_UNDER(TechniqueCategory.ROTATIONS),
  TRIPLE_UNDER(TechniqueCategory.ROTATIONS),

  // --- Grip & Stance ---
  CLOSE_GRIP(TechniqueCategory.GRIP_STANCE),
  WIDE_GRIP(TechniqueCategory.GRIP_STANCE),
  SNATCH_GRIP(TechniqueCategory.GRIP_STANCE),
  HAMMER(TechniqueCategory.GRIP_STANCE),
  CONVENTIONAL(TechniqueCategory.GRIP_STANCE),
  SUMO(TechniqueCategory.GRIP_STANCE),
  CLOSE_STANCE(TechniqueCategory.GRIP_STANCE),

  // --- Starting Position ---
  HANG(TechniqueCategory.STARTING_POSITION),
  HIGH_HANG(TechniqueCategory.STARTING_POSITION),
  LOW_HANG(TechniqueCategory.STARTING_POSITION),
  FROM_BLOCKS(TechniqueCategory.STARTING_POSITION),
  DEFICIT(TechniqueCategory.STARTING_POSITION),
  FEET_ELEVATED(TechniqueCategory.STARTING_POSITION),
  CHEST_TO_WALL(TechniqueCategory.STARTING_POSITION),
  FREESTANDING(TechniqueCategory.STARTING_POSITION),

  // --- Load position ---
  FRONT_RACK(TechniqueCategory.LOAD_POSITION),
  OVERHEAD(TechniqueCategory.LOAD_POSITION),
  BEHIND_THE_NECK(TechniqueCategory.LOAD_POSITION),
  BACK_RACK(TechniqueCategory.LOAD_POSITION),
  BEAR_HUG(TechniqueCategory.LOAD_POSITION),
  ZERCHER(TechniqueCategory.LOAD_POSITION),
  ON_SHOULDER(TechniqueCategory.LOAD_POSITION),
  OVER_SHOULDER(TechniqueCategory.LOAD_POSITION),
  GOBLET(TechniqueCategory.LOAD_POSITION),
  FARMERS_CARRY(TechniqueCategory.LOAD_POSITION),

  // --- Body Position ---
  SEATED(TechniqueCategory.BODY_POSITION),
  INCLINED(TechniqueCategory.BODY_POSITION),
  DECLINED(TechniqueCategory.BODY_POSITION),
  L_SIT(TechniqueCategory.BODY_POSITION),
  TUCK(TechniqueCategory.BODY_POSITION),
  PIKE(TechniqueCategory.BODY_POSITION),
  KNEES(TechniqueCategory.BODY_POSITION),
  ROCK(TechniqueCategory.BODY_POSITION),
  // Shoulders on a bench: a glute bridge becomes a hip thrust
  SHOULDERS_ELEVATED(TechniqueCategory.BODY_POSITION),
  // Body held above the hands, arms locked (support hold on rings, parallettes or parallel bars)
  SUPPORT(TechniqueCategory.BODY_POSITION),

  // --- Laterality ---
  ALTERNATING(TechniqueCategory.LATERALITY),
  ONE_ARM(TechniqueCategory.LATERALITY),
  SINGLE_LEG(TechniqueCategory.LATERALITY),
  DOUBLE(TechniqueCategory.LATERALITY),

  // --- Movement pattern / Direction ---
  BACKWARD(TechniqueCategory.DIRECTION),
  LATERAL(TechniqueCategory.DIRECTION),
  FACING(TechniqueCategory.DIRECTION),
  WALK(TechniqueCategory.DIRECTION),
  CROSSOVER(TechniqueCategory.DIRECTION),
  CROSS_BODY(TechniqueCategory.DIRECTION),
  CRAWL(TechniqueCategory.DIRECTION),
  BACKSTROKE(TechniqueCategory.DIRECTION),
  BREASTSTROKE(TechniqueCategory.DIRECTION),
  OVER(TechniqueCategory.DIRECTION),
  SHUTTLE(TechniqueCategory.DIRECTION),
  // An arrival, not a start: the stone lands on a platform
  TO_PLATFORM(TechniqueCategory.DIRECTION),

  // --- Specific modifiers ---
  LEGLESS(TechniqueCategory.MODIFIER),
  WEIGHTED(TechniqueCategory.MODIFIER),
  ASSISTED(TechniqueCategory.MODIFIER),
  PIROUETTE(TechniqueCategory.MODIFIER);

  private final TechniqueCategory category;

  /** Values a line cannot combine: one at most from each set. */
  private static final List<Set<Technique>> EXCLUSIVE_SETS =
      List.of(
          // Execution
          EnumSet.of(STRICT, KIPPING, BUTTERFLY, JUMPING, NEGATIVES),
          EnumSet.of(RUSSIAN, AMERICAN),
          EnumSet.of(PUSH, SEATED),
          EnumSet.of(L_SIT, KIPPING, BUTTERFLY, JUMPING),
          EnumSet.of(WEIGHTED, JUMPING),
          // A touch and go rebounds off the floor: no hang, block start or pause
          EnumSet.of(TOUCH_AND_GO, HANG, HIGH_HANG, LOW_HANG, FROM_BLOCKS),
          EnumSet.of(TOUCH_AND_GO, PAUSED),
          // A seated box jump lands on the box; a walk or a pirouette is freestanding
          EnumSet.of(SEATED, OVER),
          EnumSet.of(SEATED, LATERAL),
          EnumSet.of(CHEST_TO_WALL, WALK),
          EnumSet.of(CHEST_TO_WALL, PIROUETTE),
          EnumSet.of(JUMPING, WALK),
          EnumSet.of(JUMPING, CROSSOVER),
          // Reception, amplitude, rope
          EnumSet.of(MUSCLE, POWER, SQUAT, SPLIT),
          EnumSet.of(
              CHEST_TO_BAR, KNEE_RAISE, KNEES_TO_ELBOWS, TOES_TO_BAR, HALF, LEG_RAISE, PARTIAL),
          EnumSet.of(SINGLE_UNDER, DOUBLE_UNDER, TRIPLE_UNDER),
          // Grip, stance
          EnumSet.of(CLOSE_GRIP, WIDE_GRIP, SNATCH_GRIP),
          EnumSet.of(CONVENTIONAL, SUMO, CLOSE_STANCE),
          // Start: a deficit combines with a handstand or a raised foot position
          EnumSet.of(HANG, HIGH_HANG, LOW_HANG, FROM_BLOCKS, DEFICIT),
          EnumSet.of(CHEST_TO_WALL, FREESTANDING),
          // Load position
          EnumSet.of(
              FRONT_RACK, OVERHEAD, BEHIND_THE_NECK, BACK_RACK, BEAR_HUG, ZERCHER, ON_SHOULDER,
              OVER_SHOULDER, GOBLET, FARMERS_CARRY),
          // Body
          EnumSet.of(INCLINED, DECLINED, PIKE),
          EnumSet.of(TUCK, PIKE, KNEES),
          EnumSet.of(FEET_ELEVATED, INCLINED, KNEES),
          // Laterality
          // Arms only: a single-leg RDL holds one dumbbell (SINGLE_LEG + ONE_ARM)
          EnumSet.of(ALTERNATING, ONE_ARM, DOUBLE),
          // A goblet is one implement held with both hands
          EnumSet.of(GOBLET, ALTERNATING, ONE_ARM, DOUBLE),
          // Direction
          EnumSet.of(BACKWARD, LATERAL, CROSSOVER),
          EnumSet.of(FACING, LATERAL),
          // BUTTERFLY is also the swimming stroke
          EnumSet.of(CRAWL, BACKSTROKE, BREASTSTROKE, BUTTERFLY),
          // Modifiers
          EnumSet.of(WEIGHTED, ASSISTED));

  /**
   * The loads a technique needs (lot E, phase 5 ter): a load position, a swing style, one or two
   * implements are held with one of these, written on the line or implied by the movement.
   */
  private static final Map<Technique, Set<Equipment>> LOADS = buildLoads();

  /**
   * Techniques a line may take without a load, but with only some loads (lot E, phase 5 quater):
   * one arm or alternating arms with dumbbells or kettlebells, a weighted (vest, belt, ruck)
   * bodyweight movement never with an implement. A usual name may fix another combination (Tama's
   * single-arm barbell farmer carry).
   */
  private static final Map<Technique, Set<Equipment>> LOAD_LIMITS = buildLoadLimits();

  private static Map<Technique, Set<Equipment>> buildLoadLimits() {
    Map<Technique, Set<Equipment>> limits = new EnumMap<>(Technique.class);
    Set<Equipment> bells = EnumSet.of(Equipment.DUMBBELL, Equipment.KETTLEBELL);
    limits.put(ONE_ARM, bells);
    limits.put(ALTERNATING, bells);
    limits.put(WEIGHTED, EnumSet.noneOf(Equipment.class));
    // A support hold is the body on the hands, never a load
    limits.put(SUPPORT, EnumSet.noneOf(Equipment.class));
    // A grip width is a bar's (dumbbells have none); a trap bar fixes grip and stance
    Set<Equipment> bars = EnumSet.of(Equipment.BARBELL, Equipment.AXLE_BAR);
    limits.put(CLOSE_GRIP, bars);
    limits.put(WIDE_GRIP, bars);
    limits.put(SNATCH_GRIP, bars);
    limits.put(SUMO, EnumSet.of(Equipment.BARBELL, Equipment.AXLE_BAR, Equipment.DUMBBELL,
        Equipment.KETTLEBELL));
    // Weightlifting receptions and starts belong to a bar or dumbbells (lot E, phase 5 quinquies):
    // a medicine ball or sandbag clean names no reception
    Set<Equipment> lifting = EnumSet.of(Equipment.BARBELL, Equipment.AXLE_BAR, Equipment.DUMBBELL);
    limits.put(MUSCLE, lifting);
    limits.put(SQUAT, lifting);
    limits.put(SPLIT, lifting);
    limits.put(FROM_BLOCKS, lifting);
    limits.put(DEFICIT, EnumSet.of(Equipment.BARBELL, Equipment.AXLE_BAR, Equipment.DUMBBELL,
        Equipment.TRAP_BAR));
    return Collections.unmodifiableMap(limits);
  }

  /**
   * Equipment a technique cannot be done with (lot E, phase 5 quater): no hand release on rings, no
   * shuttle on a treadmill, no kipping bench or box dip, no weighted line with a band.
   */
  private static final Map<Technique, Set<Equipment>> EXCLUDED_EQUIPMENT = buildExcludedEquipment();

  private static Map<Technique, Set<Equipment>> buildExcludedEquipment() {
    Map<Technique, Set<Equipment>> excluded = new EnumMap<>(Technique.class);
    excluded.put(HAND_RELEASE, EnumSet.of(Equipment.RINGS));
    excluded.put(SHUTTLE, EnumSet.of(Equipment.TREADMILL, Equipment.CURVED_TREADMILL));
    excluded.put(KIPPING, EnumSet.of(Equipment.BENCH, Equipment.BOX));
    excluded.put(WEIGHTED, EnumSet.of(Equipment.ELASTIC_BAND));
    // A support is done on rings, parallettes or parallel bars (or the floor), nothing else
    excluded.put(SUPPORT, EnumSet.complementOf(
        EnumSet.of(Equipment.RINGS, Equipment.PARALLETTES, Equipment.PARALLEL_BARS)));
    return Collections.unmodifiableMap(excluded);
  }

  private static Map<Technique, Set<Equipment>> buildLoads() {
    Map<Technique, Set<Equipment>> loads = new EnumMap<>(Technique.class);
    Set<Equipment> bells = EnumSet.of(Equipment.DUMBBELL, Equipment.KETTLEBELL);
    loads.put(FRONT_RACK, EnumSet.of(Equipment.BARBELL, Equipment.AXLE_BAR, Equipment.DUMBBELL,
        Equipment.KETTLEBELL, Equipment.SANDBAG, Equipment.MEDICINE_BALL, Equipment.LOG,
        Equipment.WORM));
    loads.put(BACK_RACK, EnumSet.of(Equipment.BARBELL, Equipment.AXLE_BAR, Equipment.SANDBAG,
        Equipment.YOKE));
    loads.put(OVERHEAD, EnumSet.of(Equipment.BARBELL, Equipment.AXLE_BAR, Equipment.DUMBBELL,
        Equipment.KETTLEBELL, Equipment.PLATES, Equipment.SANDBAG, Equipment.MEDICINE_BALL,
        Equipment.LOG, Equipment.WORM));
    loads.put(BEHIND_THE_NECK, EnumSet.of(Equipment.BARBELL, Equipment.AXLE_BAR));
    loads.put(ZERCHER, EnumSet.of(Equipment.BARBELL, Equipment.SANDBAG));
    loads.put(BEAR_HUG, EnumSet.of(Equipment.SANDBAG, Equipment.D_BALL, Equipment.MEDICINE_BALL,
        Equipment.ATLAS_STONE, Equipment.KEG));
    loads.put(ON_SHOULDER, EnumSet.of(Equipment.SANDBAG, Equipment.D_BALL, Equipment.KEG,
        Equipment.BARBELL, Equipment.WORM));
    loads.put(OVER_SHOULDER, EnumSet.of(Equipment.SANDBAG, Equipment.D_BALL, Equipment.ATLAS_STONE,
        Equipment.KEG));
    loads.put(GOBLET, EnumSet.of(Equipment.KETTLEBELL, Equipment.DUMBBELL, Equipment.PLATES,
        Equipment.MEDICINE_BALL));
    // Barbells carried at arm's length (Thompson, Tama) are usual names of the Carry only
    loads.put(FARMERS_CARRY, EnumSet.of(Equipment.DUMBBELL, Equipment.KETTLEBELL,
        Equipment.TRAP_BAR, Equipment.SANDBAG, Equipment.HANDLES));
    loads.put(RUSSIAN, bells);
    loads.put(AMERICAN, bells);
    loads.put(DOUBLE, bells);
    loads.put(HAMMER, bells);
    return Collections.unmodifiableMap(loads);
  }

  /**
   * The loads this technique needs, empty when any line may take it.
   *
   * @return The equipment one of which must hold the load.
   */
  public Set<Equipment> loads() {
    return LOADS.getOrDefault(this, Set.of());
  }

  /**
   * The loads this technique accepts when the line holds one, or null when it accepts any.
   *
   * @return The loads accepted (empty: never with a load), or null.
   */
  public @Nullable Set<Equipment> loadLimit() {
    return LOAD_LIMITS.get(this);
  }

  /**
   * Equipment this technique cannot be done with.
   *
   * @return The equipment, empty when none.
   */
  public Set<Equipment> excludedEquipment() {
    return EXCLUDED_EQUIPMENT.getOrDefault(this, Set.of());
  }

  /**
   * The sets of values a line cannot combine.
   *
   * @return The sets.
   */
  public static List<Set<Technique>> exclusiveSets() {
    return EXCLUSIVE_SETS;
  }

  /** Technique Category Inner Enum: the "type" of a technique. */
  public enum TechniqueCategory {
    STYLE,
    RECEPTION,
    AMPLITUDE,
    ROTATIONS,
    GRIP_STANCE,
    STARTING_POSITION,
    LOAD_POSITION,
    BODY_POSITION,
    LATERALITY,
    DIRECTION,
    MODIFIER
  }
}
