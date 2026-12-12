package apex.stellar.aldebaran.service;

import apex.stellar.aldebaran.dto.MovementResponse;
import apex.stellar.aldebaran.dto.WodMovementDisplay;
import apex.stellar.aldebaran.exception.DataConflictException;
import apex.stellar.aldebaran.exception.InvalidWodMovementException;
import apex.stellar.aldebaran.model.entities.ComponentTechnique;
import apex.stellar.aldebaran.model.entities.DumbbellBase;
import apex.stellar.aldebaran.model.entities.Movement;
import apex.stellar.aldebaran.model.entities.MovementComponent;
import apex.stellar.aldebaran.model.entities.MovementJointAction;
import apex.stellar.aldebaran.model.entities.MovementMuscle.MuscleRole;
import apex.stellar.aldebaran.model.entities.MovementMuscle;
import apex.stellar.aldebaran.model.entities.MovementRoleAdjustment.TriggerKind;
import apex.stellar.aldebaran.model.entities.MovementRoleAdjustment;
import apex.stellar.aldebaran.model.entities.MovementUsualName;
import apex.stellar.aldebaran.model.entities.Muscle;
import apex.stellar.aldebaran.model.entities.PerSet;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.enums.Category.Modality;
import apex.stellar.aldebaran.model.enums.Category;
import apex.stellar.aldebaran.model.enums.Equipment;
import apex.stellar.aldebaran.model.enums.JointAction;
import apex.stellar.aldebaran.model.enums.LineQuantity;
import apex.stellar.aldebaran.model.enums.MovementPattern;
import apex.stellar.aldebaran.model.enums.RequiredRule;
import apex.stellar.aldebaran.model.enums.Technique.TechniqueCategory;
import apex.stellar.aldebaran.model.enums.Technique;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Rules of the movement catalog, written once: how a WOD line is normalized and checked, how it
 * reads, which roles it gives, and what a catalog movement must respect.
 */
public final class CatalogRules {

  private static final String ONE_ARM = Technique.ONE_ARM.name();
  private static final String DOUBLE = Technique.DOUBLE.name();

  private CatalogRules() {}

  /**
   * What the line rules need to know about a movement.
   *
   * @param name Movement name.
   * @param equipment Allowed equipment.
   * @param techniques Allowed techniques.
   * @param impliedEquipment Equipment understood when a line writes none.
   * @param impliedRequiresPosition The implied equipment needs a load position.
   * @param requiredRules What a line must state.
   * @param dumbbellBases Number of dumbbells without a laterality.
   * @param named Techniques and equipment of each usual name (only from a catalog response).
   */
  public record Spec(
      String name,
      Set<Equipment> equipment,
      Set<Technique> techniques,
      @Nullable Equipment impliedEquipment,
      boolean impliedRequiresPosition,
      Set<RequiredRule> requiredRules,
      Set<DumbbellBase> dumbbellBases,
      List<NamedVariant> named,
      boolean obstacles) {

    /** Spec with usual names, its equipment a load where its slot says so. */
    public Spec(
        String name,
        Set<Equipment> equipment,
        Set<Technique> techniques,
        @Nullable Equipment impliedEquipment,
        boolean impliedRequiresPosition,
        Set<RequiredRule> requiredRules,
        Set<DumbbellBase> dumbbellBases,
        List<NamedVariant> named) {
      this(name, equipment, techniques, impliedEquipment, impliedRequiresPosition, requiredRules,
          dumbbellBases, named, false);
    }

    /** Spec without usual names (display, records). */
    public Spec(
        String name,
        Set<Equipment> equipment,
        Set<Technique> techniques,
        @Nullable Equipment impliedEquipment,
        boolean impliedRequiresPosition,
        Set<RequiredRule> requiredRules,
        Set<DumbbellBase> dumbbellBases) {
      this(
          name,
          equipment,
          techniques,
          impliedEquipment,
          impliedRequiresPosition,
          requiredRules,
          dumbbellBases,
          List.of(),
          false);
    }

    /**
     * Spec of a catalog entity.
     *
     * @param m The movement.
     * @return Its spec.
     */
    public static Spec of(Movement m) {
      return new Spec(
          m.getName(),
          m.getEquipment(),
          m.getTechniques(),
          m.getImpliedEquipment(),
          m.isImpliedRequiresPosition(),
          m.getRequiredRules(),
          m.getDumbbellBases(),
          List.of(),
          m.getCategory() != null && m.getCategory().holdsObstacles(m.getImpliedEquipment()));
    }

    /**
     * Spec of a cached catalog response.
     *
     * @param m The movement.
     * @return Its spec.
     */
    public static Spec of(MovementResponse m) {
      return new Spec(
          m.name(),
          m.equipment(),
          m.techniques(),
          m.impliedEquipment(),
          m.impliedRequiresPosition(),
          m.requiredRules() == null ? Set.of() : m.requiredRules(),
          m.dumbbellBases() == null ? Set.of() : m.dumbbellBases(),
          m.usualNames() == null
              ? List.of()
              : m.usualNames().stream()
                  .map(u -> new NamedVariant(
                      u.techniques() == null ? Set.of() : u.techniques(),
                      u.equipment() == null ? Set.of() : u.equipment()))
                  .toList(),
          m.category() != null && m.category().holdsObstacles(m.impliedEquipment()));
    }
  }

  /**
   * What a usual name writes: its techniques and equipment.
   *
   * @param techniques The name's techniques.
   * @param equipment The name's equipment.
   */
  public record NamedVariant(Set<String> techniques, Set<String> equipment) {}

  // -------------------------------------------------------------------------
  // WOD lines
  // -------------------------------------------------------------------------

  /**
   * Writes a line in its single canonical form, then checks it: a value equal to the base is
   * removed (one written form per performance), then allowed values, exclusive types, required
   * values and component techniques are checked.
   *
   * @param spec The line's movement.
   * @param line The line.
   * @param components Allowed techniques of each component of a chain, in order.
   * @throws InvalidWodMovementException on the first rule broken.
   */
  public static void normalizeAndCheck(
      Spec spec, WodMovement line, List<Set<Technique>> components) {
    normalize(spec, line);
    line.checkVariantsAllowed(spec.name(), spec.equipment(), spec.techniques());
    checkExclusive(spec.name(), line.getTechniques());
    checkSlots(spec, line.getEquipment());
    checkLoads(spec, line.getEquipment(), line.getTechniques());
    checkRequired(spec, line.getEquipment(), line.getTechniques());
    checkComponents(spec.name(), line.getComponentTechniques(), components);
  }

  /**
   * Canonical writing of a line: the implied equipment removed, a laterality equal to the base
   * removed.
   *
   * @param spec The line's movement.
   * @param line The line, modified in place.
   */
  public static void normalize(Spec spec, WodMovement line) {
    Set<String> techniques = line.getTechniques();
    // The implied equipment is never written (Back Squat = Squat + Back Rack, lot E 5 ter)
    Equipment implied = spec.impliedEquipment();
    // Unknown names are refused later by checkVariantsAllowed
    boolean otherLoad =
        Arrays.stream(Equipment.values())
            .anyMatch(
                e ->
                    e != implied
                        && slotOf(spec, e) == Equipment.Slot.LOAD
                        && line.getEquipment().contains(e.name()));
    if (implied != null
        && !otherLoad
        && line.getEquipment().contains(implied.name())
        && !visibleEquipment(spec, line.getEquipment(), techniques).contains(implied.name())) {
      line.getEquipment().remove(implied.name());
    }
    Integer base = baseCount(spec, line.getEquipment(), techniques);
    if (base == null) {
      return;
    }
    String redundant = base == 1 ? ONE_ARM : DOUBLE;
    if (ONE_ARM.equals(redundant)
        && !line.getEquipment().contains(Equipment.DUMBBELL.name())
        && line.getEquipment().contains(Equipment.KETTLEBELL.name())) {
      // One kettlebell may be held with both hands (goblet, deadlift): ONE_ARM is a real variant
      // (Suitcase Deadlift, D199)
      return;
    }
    if (techniques.contains(redundant)) {
      techniques.remove(redundant);
    }
  }

  /**
   * Number of implements of a line that writes no laterality.
   *
   * @param spec The movement.
   * @param equipment The line's equipment.
   * @param techniques The line's techniques.
   * @return 1 or 2, or null when not applicable or free.
   */
  public static @Nullable Integer baseCount(
      Spec spec, Collection<String> equipment, Collection<String> techniques) {
    // A swing holds one kettlebell with both hands: ONE_ARM is a real variant there
    if (spec.requiredRules().contains(RequiredRule.SWING_STYLE)) {
      return null;
    }
    if (equipment.contains(Equipment.DUMBBELL.name())) {
      return spec.dumbbellBases().stream()
          .filter(b -> !b.loadPosition().isEmpty() && techniques.contains(b.loadPosition()))
          .findFirst()
          .or(
              () ->
                  spec.dumbbellBases().stream().filter(b -> b.loadPosition().isEmpty()).findFirst())
          .map(DumbbellBase::implementCount)
          .orElse(null);
    }
    return equipment.contains(Equipment.KETTLEBELL.name()) ? Integer.valueOf(1) : null;
  }

  /**
   * Number of implements actually used on a line.
   *
   * @param spec The movement.
   * @param equipment The line's equipment.
   * @param techniques The line's techniques.
   * @return 1 or 2, or null when not applicable or free.
   */
  public static @Nullable Integer implementCount(
      Spec spec, Collection<String> equipment, Collection<String> techniques) {
    if (!equipment.contains(Equipment.DUMBBELL.name())
        && !equipment.contains(Equipment.KETTLEBELL.name())) {
      return null;
    }
    if (techniques.contains(DOUBLE)) {
      return 2;
    }
    if (techniques.contains(ONE_ARM)) {
      return 1;
    }
    return baseCount(spec, equipment, techniques);
  }

  private static void checkExclusive(String movementName, Collection<String> techniques) {
    for (Set<Technique> set : Technique.exclusiveSets()) {
      List<String> found =
          set.stream().map(Enum::name).filter(techniques::contains).toList();
      if (found.size() > 1) {
        throw new InvalidWodMovementException(
            "error.wod.movement.technique.exclusive", found.getLast(), movementName);
      }
    }
  }

  /**
   * The slot an equipment takes on a movement: a load of a family of obstacles (burpees) is an
   * apparatus, jumped over and never held.
   *
   * @param spec The movement.
   * @param e The equipment.
   * @return Its slot on this movement.
   */
  public static Equipment.Slot slotOf(Spec spec, Equipment e) {
    return spec.obstacles() && e.getSlot() == Equipment.Slot.LOAD
        ? Equipment.Slot.APPARATUS
        : e.getSlot();
  }

  /** One load, one apparatus, one machine at most on a line (accessories add freely). */
  private static void checkSlots(Spec spec, Collection<String> equipment) {
    String movementName = spec.name();
    Map<Equipment.Slot, String> taken = new EnumMap<>(Equipment.Slot.class);
    for (String value : equipment) {
      Equipment e = Equipment.valueOf(value);
      Equipment.Slot slot = slotOf(spec, e);
      if (slot == Equipment.Slot.ACCESSORY) {
        continue;
      }
      String other = taken.putIfAbsent(slot, value);
      if (other != null) {
        throw new InvalidWodMovementException(
            "error.wod.movement.equipment.exclusive", value, other, movementName);
      }
    }
  }

  /**
   * A technique that needs a load (a load position, a swing, two dumbbells) needs one it fits: the
   * line's load, else the movement's implied equipment.
   */
  private static void checkLoads(
      Spec spec, Collection<String> equipment, Collection<String> techniques) {
    Equipment load = loadOf(spec, equipment, techniques);
    for (String value : techniques) {
      Technique technique = Technique.valueOf(value);
      Set<Equipment> needed = technique.loads();
      Set<Equipment> limit = technique.loadLimit();
      // One arm on a movement that takes a load needs the implement (no one-arm bodyweight lunge)
      boolean fits =
          (needed.isEmpty() || (load != null && needed.contains(load)))
              && (limit == null
                  || (load == null ? limit.isEmpty() || !takesLoad(spec) : limit.contains(load)));
      if (!fits && !named(spec, value, load)) {
        throw new InvalidWodMovementException(
            "error.wod.movement.technique.load", value, spec.name());
      }
      for (String e : equipment) {
        if (technique.excludedEquipment().contains(Equipment.valueOf(e))) {
          throw new InvalidWodMovementException(
              "error.wod.movement.technique.equipment", value, e, spec.name());
        }
      }
    }
  }

  /** Whether the movement may hold a load implement (allowed or implied). */
  private static boolean takesLoad(Spec spec) {
    return (spec.impliedEquipment() != null
            && slotOf(spec, spec.impliedEquipment()) == Equipment.Slot.LOAD)
        || spec.equipment().stream().anyMatch(e -> slotOf(spec, e) == Equipment.Slot.LOAD);
  }

  /**
   * Whether a usual name fixes this technique with this load, or with none (Tama's single-arm
   * barbell farmer carry, the partner's fireman's carry).
   */
  private static boolean named(Spec spec, String technique, @Nullable Equipment load) {
    return spec.named().stream()
        .anyMatch(n -> n.techniques().contains(technique) && Objects.equals(load, namedLoad(spec, n)));
  }

  /** The load a usual name holds: its load equipment, else the implied one when it applies. */
  private static @Nullable Equipment namedLoad(Spec spec, NamedVariant name) {
    return loadOf(spec, name.equipment(), name.techniques());
  }

  // -------------------------------------------------------------------------
  // Prescription sheet (lot E, phase 5 ter)
  // -------------------------------------------------------------------------

  /**
   * Quantities of a new movement of a family, before an admin sets them: calories, distance or time
   * on a machine, distance or time for a carry or a sled, reps or time otherwise.
   *
   * @param category The movement's family.
   * @return The quantities, the usual one first.
   */
  public static List<LineQuantity> defaultQuantities(@Nullable Category category) {
    if (category == Category.CARDIO_MACHINES) {
      return List.of(LineQuantity.CALORIES, LineQuantity.DISTANCE, LineQuantity.TIME);
    }
    if (category == Category.CARRY || category == Category.SLED) {
      return List.of(LineQuantity.DISTANCE, LineQuantity.TIME);
    }
    return Movement.DEFAULT_QUANTITIES;
  }

  /**
   * Checks what a line prescribes against its movement's sheet: a quantity it takes ("max" of any of
   * them), a height only with a box or a target, a distance per rep only when it covers ground, a
   * load only when it can carry one.
   *
   * @param movement The line's movement.
   * @param line The line.
   * @throws InvalidWodMovementException on the first value the movement does not take.
   */
  public static void checkPrescription(MovementResponse movement, WodMovement line) {
    String name = movement.name();
    List<LineQuantity> allowed =
        movement.quantities() == null || movement.quantities().isEmpty()
            ? Movement.DEFAULT_QUANTITIES
            : movement.quantities();
    // A zero is no value (older clients sent 0 for an empty field)
    Set<LineQuantity> quantities = EnumSet.noneOf(LineQuantity.class);
    quantities.addAll(FormatProfiles.quantities(line));
    if (!positive(line.getDistance())) {
      quantities.remove(LineQuantity.DISTANCE);
    }
    if (!positive(line.getCalories()) && !positive(line.getCaloriesFemale())) {
      quantities.remove(LineQuantity.CALORIES);
    }
    if (!positive(line.getDurationSeconds())) {
      quantities.remove(LineQuantity.TIME);
    }
    for (LineQuantity quantity : quantities) {
      // A machine written 21-15-9 counts calories (D121)
      boolean calories = quantity == LineQuantity.REPS && allowed.contains(LineQuantity.CALORIES);
      if (quantity != LineQuantity.MAX && !calories && !allowed.contains(quantity)) {
        throw new InvalidWodMovementException("error.wod.movement.quantity", quantity, name);
      }
    }
    if ((positive(line.getHeight()) || positive(line.getHeightFemale()))
        && !heightApplies(movement, line)) {
      throw new InvalidWodMovementException("error.wod.movement.height", name);
    }
    if (positive(line.getRules().getRepDistance()) && !movement.advancing()) {
      throw new InvalidWodMovementException("error.wod.movement.rep.distance", name);
    }
    boolean loaded =
        positive(line.getWeight())
            || positive(line.getWeightFemale())
            || line.getPercentOfRm() != null
            || positive(line.getRules().getBodyweightRatio())
            || positive(line.getRules().getBodyweightRatioFemale());
    if (loaded && !movement.loadable()) {
      throw new InvalidWodMovementException("error.wod.movement.load", name);
    }
  }

  /**
   * Whether a line may prescribe a height (lot E, phase 5 quinquies): the movement has a height kind
   * and the line meets it (a box held or implied, a deficit, a platform).
   *
   * @param movement The line's movement.
   * @param line The line.
   * @return True when the height applies.
   */
  public static boolean heightApplies(MovementResponse movement, WodMovement line) {
    if (movement.heightKind() == null) {
      return false;
    }
    Set<String> equipment = new HashSet<>(line.getEquipment());
    if (movement.impliedEquipment() != null) {
      equipment.add(movement.impliedEquipment().name());
    }
    return movement.heightKind().appliesTo(equipment, line.getTechniques());
  }

  private static boolean positive(@Nullable Number value) {
    return value != null && value.doubleValue() > 0;
  }

  /**
   * The load of a line: its load equipment, else the movement's implied one when it is a load.
   *
   * @param spec The movement.
   * @param equipment The line's equipment.
   * @param techniques The line's techniques: an implied load needing a position applies only with
   *     one (Air Squat holds none).
   * @return The load, or null for a bodyweight line.
   */
  public static @Nullable Equipment loadOf(
      Spec spec, Collection<String> equipment, Collection<String> techniques) {
    for (String value : equipment) {
      Equipment e = Equipment.valueOf(value);
      if (slotOf(spec, e) == Equipment.Slot.LOAD) {
        return e;
      }
    }
    Equipment implied = spec.impliedEquipment();
    if (implied == null || slotOf(spec, implied) != Equipment.Slot.LOAD) {
      return null;
    }
    return !spec.impliedRequiresPosition()
            || hasCategory(techniques, TechniqueCategory.LOAD_POSITION)
        ? implied
        : null;
  }

  private static void checkRequired(
      Spec spec, Collection<String> equipment, Collection<String> techniques) {
    for (RequiredRule rule : spec.requiredRules()) {
      boolean satisfied =
          switch (rule) {
            case AMPLITUDE -> hasCategory(techniques, TechniqueCategory.AMPLITUDE);
            case ROTATIONS -> hasCategory(techniques, TechniqueCategory.ROTATIONS);
            case SWING_STYLE ->
                techniques.contains(Technique.RUSSIAN.name())
                    || techniques.contains(Technique.AMERICAN.name());
            case EQUIPMENT -> !equipment.isEmpty() || spec.impliedEquipment() != null;
            case SUPPORT_ON_RINGS_OR_PARALLETTES ->
                !(equipment.contains(Equipment.RINGS.name())
                        || equipment.contains(Equipment.PARALLETTES.name())
                        || equipment.contains(Equipment.PARALLEL_BARS.name()))
                    || techniques.contains(Technique.SUPPORT.name());
            case LOAD_POSITION_IF_EQUIPMENT ->
                equipment.isEmpty() || hasCategory(techniques, TechniqueCategory.LOAD_POSITION);
          };
      if (!satisfied) {
        throw new InvalidWodMovementException(
            "error.wod.movement.required." + rule.name().toLowerCase(), spec.name());
      }
    }
  }

  private static boolean hasCategory(Collection<String> techniques, TechniqueCategory category) {
    return techniques.stream().anyMatch(t -> Technique.valueOf(t).getCategory() == category);
  }

  private static void checkComponents(
      String movementName, Set<ComponentTechnique> values, List<Set<Technique>> components) {
    for (ComponentTechnique value : values) {
      int order = value.componentOrder();
      boolean valid =
          order >= 1
              && order <= components.size()
              && components.get(order - 1).stream()
                  .anyMatch(t -> t.name().equals(value.technique()));
      if (!valid) {
        throw new InvalidWodMovementException(
            "error.wod.movement.technique.invalid", value.technique(), movementName);
      }
    }
  }

  // -------------------------------------------------------------------------
  // Reading a line
  // -------------------------------------------------------------------------

  /**
   * How a line reads.
   *
   * @param line The line, with its movement.
   * @return Its display.
   */
  public static @Nullable WodMovementDisplay display(WodMovement line) {
    Movement movement = line.getMovement();
    if (movement == null) {
      return null;
    }
    Spec spec = Spec.of(movement);
    Set<String> equipment = visibleEquipment(spec, line.getEquipment(), line.getTechniques());
    Set<String> techniques = new LinkedHashSet<>(new TreeSet<>(line.getTechniques()));
    line.getComponentTechniques()
        .forEach(c -> techniques.add(c.componentOrder() + ":" + c.technique()));
    Optional<MovementUsualName> usual = usualName(movement, equipment, techniques);
    Set<String> remainingEquipment = new LinkedHashSet<>(equipment);
    Set<String> remainingTechniques = new LinkedHashSet<>(techniques);
    usual.ifPresent(
        u -> {
          remainingEquipment.removeAll(u.getEquipment());
          remainingTechniques.removeAll(u.getTechniques());
        });
    String percentBase = percentBaseKey(spec, line);
    return new WodMovementDisplay(
        usual.map(MovementUsualName::getNameEn).orElse(null),
        usual.map(MovementUsualName::getNameFr).orElse(null),
        remainingEquipment,
        remainingTechniques,
        implementCount(spec, line.getEquipment(), line.getTechniques()),
        !LiftVariant.compose(equipment, techniques).equals(percentBase),
        percentBase);
  }

  /**
   * The variant a percentage of RM refers to: the base version, plus the techniques a line cannot
   * do without (the position of a loaded squat, the style of a swing).
   */
  private static String percentBaseKey(Spec spec, WodMovement line) {
    Set<String> kept = new TreeSet<>();
    for (String name : line.getTechniques()) {
      Technique technique = Technique.valueOf(name);
      TechniqueCategory category = technique.getCategory();
      boolean required =
          (category == TechniqueCategory.LOAD_POSITION
                  && spec.requiredRules().contains(RequiredRule.LOAD_POSITION_IF_EQUIPMENT))
              || (category == TechniqueCategory.AMPLITUDE
                  && spec.requiredRules().contains(RequiredRule.AMPLITUDE))
              || (spec.requiredRules().contains(RequiredRule.SWING_STYLE)
                  && (technique == Technique.RUSSIAN || technique == Technique.AMERICAN));
      if (required) {
        kept.add(name);
      }
    }
    return LiftVariant.compose(Set.of(), kept);
  }

  /**
   * The name a line reads under in a list: its most precise usual name, else the movement's name.
   *
   * @param line The line, with its movement.
   * @return The name.
   */
  public static String listName(WodMovement line) {
    return usualName(line).map(MovementUsualName::getNameEn).orElse(line.getMovement().getName());
  }

  /**
   * The most precise usual name of a line, the one it reads under.
   *
   * @param line The line, with its movement.
   * @return The usual name, if any.
   */
  public static Optional<MovementUsualName> usualName(WodMovement line) {
    Movement movement = line.getMovement();
    Set<String> techniques = new LinkedHashSet<>(line.getTechniques());
    line.getComponentTechniques()
        .forEach(c -> techniques.add(c.componentOrder() + ":" + c.technique()));
    Set<String> equipment =
        visibleEquipment(Spec.of(movement), line.getEquipment(), line.getTechniques());
    return usualName(movement, equipment, techniques);
  }

  /**
   * What one set of a line is worth, unit by unit (D126): the value of its most precise usual name,
   * else the movement's.
   *
   * @param line The line, with its movement.
   * @return The values, possibly all null.
   */
  public static PerSet perSet(WodMovement line) {
    PerSet own = line.getMovement().getPerSet();
    PerSet named = usualName(line).map(MovementUsualName::getPerSet).orElse(PerSet.NONE);
    return new PerSet(
        named.reps() != null ? named.reps() : own.reps(),
        named.meters() != null ? named.meters() : own.meters(),
        named.seconds() != null ? named.seconds() : own.seconds(),
        named.calories() != null ? named.calories() : own.calories());
  }

  /**
   * The movement patterns of a line (lot D', D177): those of its most precise usual name, else (that
   * name has none, or there is none) the movement's, else (a chain without its own) the union of its
   * components'. Like {@link #perSet}: never a less precise name's.
   *
   * @param line The line, with its movement.
   * @return The patterns, possibly empty.
   */
  public static Set<MovementPattern> patterns(WodMovement line) {
    Set<MovementPattern> named =
        usualName(line).map(MovementUsualName::getPatterns).orElse(Set.of());
    if (!named.isEmpty()) {
      return EnumSet.copyOf(named);
    }
    return movementPatterns(line.getMovement());
  }

  /** The movement's own patterns, else the union of its components'. */
  private static Set<MovementPattern> movementPatterns(Movement movement) {
    Set<MovementPattern> patterns = EnumSet.noneOf(MovementPattern.class);
    patterns.addAll(movement.getPatterns());
    if (patterns.isEmpty()) {
      movement.getComponents().forEach(c -> patterns.addAll(c.getComponent().getPatterns()));
    }
    return patterns;
  }

  /**
   * The modality of a line (D127): its usual name's, else its family's; a gymnastics or cardio line
   * that carries a load (weight, percentage of RM, load position, {@code WEIGHTED}) is weightlifting.
   * Equipment alone never decides: deficit plates, an assistance band or rings are apparatus.
   *
   * @param line The line, with its movement.
   * @return The modality, or null when the movement has no family.
   */
  public static @Nullable Modality modality(WodMovement line) {
    Modality start =
        usualName(line)
            .map(MovementUsualName::getModality)
            .orElse(line.getMovement().getModality());
    if (start == null || start == Modality.WEIGHTLIFTING) {
      return start;
    }
    return carriesLoad(line) ? Modality.WEIGHTLIFTING : start;
  }

  /**
   * The modalities of a WOD: one per line (D127).
   *
   * @param lines The WOD lines, with their movements.
   * @return The modalities.
   */
  public static Set<Modality> modalities(Collection<WodMovement> lines) {
    Set<Modality> modalities = EnumSet.noneOf(Modality.class);
    for (WodMovement line : lines) {
      Modality modality = modality(line);
      if (modality != null) {
        modalities.add(modality);
      }
    }
    return modalities;
  }

  private static boolean positive(@Nullable Double value) {
    return value != null && value > 0;
  }

  /** A load moved with the body, written on the line. */
  private static boolean carriesLoad(WodMovement line) {
    if (line.getRules().isCarriesLoad() // the WOD's carried load (vest, backpack; D198)
        || positive(line.getWeight())
        || positive(line.getWeightFemale())
        || positive(line.getPercentOfRm())) {
      return true;
    }
    for (String name : line.getTechniques()) {
      Technique technique = Technique.valueOf(name);
      if (technique == Technique.WEIGHTED
          || technique.getCategory() == TechniqueCategory.LOAD_POSITION) {
        return true;
      }
    }
    return false;
  }

  /**
   * The most precise usual name contained in a variant.
   *
   * @param movement The movement.
   * @param equipment Visible equipment of the variant.
   * @param techniques Techniques of the variant, per-component ones written {@code 1:POWER}.
   * @return The usual name, if any.
   */
  public static Optional<MovementUsualName> usualName(
      Movement movement, Set<String> equipment, Set<String> techniques) {
    Spec spec = Spec.of(movement);
    return movement.getUsualNames().stream()
        .filter(u -> techniques.containsAll(u.getTechniques()))
        .filter(
            u ->
                equipment.containsAll(
                    visibleEquipment(spec, u.getEquipment(), u.getTechniques())))
        .max(
            Comparator.comparingInt(
                    (MovementUsualName u) -> u.getTechniques().size() + u.getEquipment().size())
                .thenComparing(MovementUsualName::getNameEn));
  }

  /** The line's equipment without the one the movement implies. */
  static Set<String> visibleEquipment(
      Spec spec, Collection<String> equipment, Collection<String> techniques) {
    Set<String> visible = new TreeSet<>(equipment);
    if (spec.impliedEquipment() != null
        && (!spec.impliedRequiresPosition()
            || hasCategory(techniques.stream().filter(t -> !t.contains(":")).toList(), TechniqueCategory.LOAD_POSITION))) {
      visible.remove(spec.impliedEquipment().name());
    }
    return visible;
  }

  // -------------------------------------------------------------------------
  // Roles
  // -------------------------------------------------------------------------

  /**
   * Roles of a movement for a given line: its muscles, changed or completed by the adjustments of
   * the line's techniques and equipment; when several adjust one muscle, the lowest role wins.
   *
   * @param movement The movement.
   * @param techniques The line's techniques.
   * @param equipment The line's equipment.
   * @return Muscle to role.
   */
  public static Map<Muscle, MuscleRole> effectiveRoles(
      Movement movement, Collection<String> techniques, Collection<String> equipment) {
    Map<Muscle, MuscleRole> roles = new HashMap<>();
    for (MovementMuscle mm : movement.getTargetedMuscles()) {
      roles.put(mm.getMuscle(), mm.getRole());
    }
    Map<Muscle, MuscleRole> changes = new HashMap<>();
    Collection<String> triggers = techniques;
    if (!techniques.contains(ONE_ARM) && oneDumbbell(movement, equipment, techniques)) {
      // One object held in one hand triggers the ONE_ARM adjustments (D199)
      triggers = new HashSet<>(techniques);
      triggers.add(ONE_ARM);
    }
    for (MovementRoleAdjustment adjustment : movement.getRoleAdjustments()) {
      Collection<String> line =
          adjustment.getTriggerKind() == TriggerKind.TECHNIQUE ? triggers : equipment;
      if (line.contains(adjustment.getTrigger())) {
        changes.merge(adjustment.getMuscle(), adjustment.getRole(), CatalogRules::lowest);
      }
    }
    roles.putAll(changes);
    return roles;
  }

  /**
   * A line done with a single dumbbell held in one hand (the movement's dumbbell base, D199). A
   * single kettlebell is often held with both hands (goblet, deadlift): it writes {@code ONE_ARM},
   * which normalization keeps.
   */
  private static boolean oneDumbbell(
      Movement movement, Collection<String> equipment, Collection<String> techniques) {
    if (!equipment.contains(Equipment.DUMBBELL.name())
        || movement.getRoleAdjustments().stream()
            .noneMatch(a -> a.getTriggerKind() == TriggerKind.TECHNIQUE && ONE_ARM.equals(a.getTrigger()))) {
      return false;
    }
    return Integer.valueOf(1).equals(implementCount(Spec.of(movement), equipment, techniques));
  }

  private static MuscleRole lowest(MuscleRole a, MuscleRole b) {
    return a.ordinal() >= b.ordinal() ? a : b;
  }

  // -------------------------------------------------------------------------
  // Catalog entries
  // -------------------------------------------------------------------------

  /**
   * Checks a catalog movement before saving it.
   *
   * @param movement The movement, with its relations set.
   * @throws DataConflictException on the first rule broken.
   */
  public static void checkMovement(Movement movement) {
    checkNoCycle(movement);
    checkMuscleAndGroup(movement);
    checkAdjustmentTriggers(movement);
    checkUsualNames(movement);
    checkRolesAgainstJoints(movement);
  }

  private static void checkNoCycle(Movement movement) {
    Set<Movement> seen = new HashSet<>();
    Deque<Movement> todo = new ArrayDeque<>(parts(movement));
    while (!todo.isEmpty()) {
      Movement next = todo.pop();
      if (next == movement || (next.getId() != null && next.getId().equals(movement.getId()))) {
        throw new DataConflictException("error.movement.cycle", movement.getName());
      }
      if (seen.add(next)) {
        todo.addAll(parts(next));
      }
    }
  }

  private static Set<Movement> parts(Movement movement) {
    Set<Movement> parts = new LinkedHashSet<>(movement.getAcceptedMovements());
    movement.getComponents().stream().map(MovementComponent::getComponent).forEach(parts::add);
    return parts;
  }

  private static void checkMuscleAndGroup(Movement movement) {
    Set<Muscle> muscles =
        movement.getTargetedMuscles().stream()
            .map(MovementMuscle::getMuscle)
            .collect(Collectors.toSet());
    for (Muscle muscle : muscles) {
      if (muscle.getParent() != null && muscles.contains(muscle.getParent())) {
        throw new DataConflictException(
            "error.movement.muscle.and.group", muscle.getMedicalName(), movement.getName());
      }
    }
  }

  private static void checkAdjustmentTriggers(Movement movement) {
    for (MovementRoleAdjustment adjustment : movement.getRoleAdjustments()) {
      Set<? extends Enum<?>> allowed =
          adjustment.getTriggerKind() == TriggerKind.TECHNIQUE
              ? movement.getTechniques()
              : movement.getEquipment();
      if (allowed.stream().noneMatch(v -> v.name().equals(adjustment.getTrigger()))) {
        throw new DataConflictException(
            "error.movement.adjustment.trigger", adjustment.getTrigger(), movement.getName());
      }
    }
  }

  private static void checkUsualNames(Movement movement) {
    Set<String> techniques =
        movement.getTechniques().stream().map(Enum::name).collect(Collectors.toSet());
    movement
        .getComponents()
        .forEach(
            c ->
                c.getComponent()
                    .getTechniques()
                    .forEach(t -> techniques.add(c.getComponentOrder() + ":" + t.name())));
    Set<String> equipment =
        movement.getEquipment().stream().map(Enum::name).collect(Collectors.toSet());
    for (MovementUsualName name : movement.getUsualNames()) {
      if (!techniques.containsAll(name.getTechniques())
          || !equipment.containsAll(name.getEquipment())) {
        throw new DataConflictException("error.movement.usual.name.invalid", name.getNameEn());
      }
    }
  }

  /** An agonist or synergist must be able to act on a joint the movement uses. */
  private static void checkRolesAgainstJoints(Movement movement) {
    if (movement.getJointActions().isEmpty()) {
      return;
    }
    Set<JointAction> base =
        movement.getJointActions().stream()
            .filter(j -> j.trigger().isEmpty())
            .map(MovementJointAction::action)
            .collect(() -> EnumSet.noneOf(JointAction.class), Set::add, Set::addAll);
    for (MovementMuscle mm : movement.getTargetedMuscles()) {
      checkMuscleActs(movement, mm.getMuscle(), mm.getRole(), base);
    }
    for (MovementRoleAdjustment adjustment : movement.getRoleAdjustments()) {
      Set<JointAction> actions = EnumSet.copyOf(base);
      movement.getJointActions().stream()
          .filter(j -> adjustment.getTrigger().equals(j.trigger()))
          .forEach(j -> actions.add(j.action()));
      checkMuscleActs(movement, adjustment.getMuscle(), adjustment.getRole(), actions);
    }
  }

  private static void checkMuscleActs(
      Movement movement, Muscle muscle, MuscleRole role, Set<JointAction> actions) {
    if (role == MuscleRole.STABILIZER || muscle.getJointActions().isEmpty()) {
      return;
    }
    if (muscle.getJointActions().stream().noneMatch(actions::contains)) {
      throw new DataConflictException(
          "error.movement.role.without.action", muscle.getMedicalName(), movement.getName());
    }
  }
}
