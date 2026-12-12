package apex.stellar.aldebaran.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import apex.stellar.aldebaran.model.enums.HeightKind;
import apex.stellar.aldebaran.model.enums.JointAction.Regime;
import apex.stellar.aldebaran.model.enums.JointAction;
import apex.stellar.aldebaran.model.enums.LineQuantity;
import apex.stellar.aldebaran.model.enums.MovementPattern;
import apex.stellar.aldebaran.model.enums.RequiredRule;
import apex.stellar.aldebaran.model.enums.Technique;
import apex.stellar.aldebaran.service.CatalogRules.Spec;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CatalogRulesTest {

  private static Spec spec(Set<RequiredRule> rules, Set<DumbbellBase> bases) {
    return new Spec(
        "Move",
        Set.of(Equipment.BARBELL, Equipment.DUMBBELL, Equipment.KETTLEBELL),
        Set.of(Technique.values()),
        Equipment.BARBELL,
        false,
        rules,
        bases);
  }

  private static WodMovement line(Set<String> equipment, Set<String> techniques) {
    return WodMovement.builder()
        .equipment(new HashSet<>(equipment))
        .techniques(new HashSet<>(techniques))
        .build();
  }

  @Test
  @DisplayName("A value equal to the base is removed: one written form per performance")
  void normalize_removesBaseValue() {
    Spec two = spec(Set.of(), Set.of(new DumbbellBase("", 2)));
    WodMovement dumbbells = line(Set.of("DUMBBELL"), Set.of("DOUBLE"));
    CatalogRules.normalize(two, dumbbells);
    assertThat(dumbbells.getTechniques()).isEmpty();

    WodMovement oneArm = line(Set.of("DUMBBELL"), Set.of("ONE_ARM"));
    CatalogRules.normalize(two, oneArm);
    assertThat(oneArm.getTechniques()).containsExactly("ONE_ARM");

    // One kettlebell held in one hand is a real variant (D199): ONE_ARM kept
    WodMovement kettlebell = line(Set.of("KETTLEBELL"), Set.of("ONE_ARM"));
    CatalogRules.normalize(two, kettlebell);
    assertThat(kettlebell.getTechniques()).containsExactly("ONE_ARM");
  }

  @Test
  @DisplayName("The implied equipment is never written; kept beside another load so the slot check refuses it (5 ter)")
  void normalize_removesImpliedEquipment() {
    Spec thruster = spec(Set.of(), Set.of());
    WodMovement barbell = line(Set.of("BARBELL"), Set.of());
    CatalogRules.normalize(thruster, barbell);
    assertThat(barbell.getEquipment()).isEmpty();
    WodMovement two = line(Set.of("BARBELL", "DUMBBELL"), Set.of());
    CatalogRules.normalize(thruster, two);
    assertThat(two.getEquipment()).containsExactlyInAnyOrder("BARBELL", "DUMBBELL");

    // Squat: the barbell is implied only with a load position (Air Squat has none)
    Spec squat =
        new Spec("Squat", EnumSet.of(Equipment.BARBELL), Set.of(Technique.values()), Equipment.BARBELL, true,
            Set.of(), Set.of());
    WodMovement backSquat = line(Set.of("BARBELL"), Set.of("BACK_RACK"));
    CatalogRules.normalize(squat, backSquat);
    assertThat(backSquat.getEquipment()).isEmpty();
    WodMovement noPosition = line(Set.of("BARBELL"), Set.of());
    CatalogRules.normalize(squat, noPosition);
    assertThat(noPosition.getEquipment()).containsExactly("BARBELL");
  }

  @Test
  @DisplayName("The base count follows the load position; a swing keeps ONE_ARM")
  void baseCount_perPosition() {
    Spec lunge = spec(Set.of(), Set.of(new DumbbellBase("OVERHEAD", 1), new DumbbellBase("FRONT_RACK", 2), new DumbbellBase("", null)));
    assertThat(CatalogRules.baseCount(lunge, Set.of("DUMBBELL"), Set.of("OVERHEAD"))).isEqualTo(1);
    assertThat(CatalogRules.baseCount(lunge, Set.of("DUMBBELL"), Set.of("FRONT_RACK"))).isEqualTo(2);
    assertThat(CatalogRules.baseCount(lunge, Set.of("DUMBBELL"), Set.of())).isNull();
    assertThat(CatalogRules.implementCount(lunge, Set.of("DUMBBELL"), Set.of("OVERHEAD", "DOUBLE"))).isEqualTo(2);

    Spec swing = spec(Set.of(RequiredRule.SWING_STYLE), Set.of());
    WodMovement line = line(Set.of("KETTLEBELL"), Set.of("ONE_ARM", "RUSSIAN"));
    CatalogRules.normalize(swing, line);
    assertThat(line.getTechniques()).contains("ONE_ARM");
  }

  @Test
  @DisplayName("Two values of an exclusive type are refused")
  void exclusive() {
    Spec spec = spec(Set.of(), Set.of());
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(spec, line(Set.of(), Set.of("POWER", "SPLIT")), List.of()))
        .isInstanceOf(InvalidWodMovementException.class);
    CatalogRules.normalizeAndCheck(spec, line(Set.of(), Set.of("PAUSED", "TEMPO")), List.of());
    CatalogRules.normalizeAndCheck(spec, line(Set.of(), Set.of("DEFICIT", "FREESTANDING")), List.of());
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(spec, line(Set.of(), Set.of("RUSSIAN", "AMERICAN")), List.of()))
        .isInstanceOf(InvalidWodMovementException.class);
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(spec, line(Set.of(), Set.of("BACK_RACK", "FRONT_RACK")), List.of()))
        .isInstanceOf(InvalidWodMovementException.class);
  }

  @Test
  @DisplayName("One load, one apparatus, one machine per line; accessories combine (5 ter)")
  void slots() {
    Spec spec = spec(Set.of(), Set.of());
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(spec, line(Set.of("BARBELL", "DUMBBELL"), Set.of()), List.of()))
        .isInstanceOf(InvalidWodMovementException.class)
        .hasMessage("error.wod.movement.equipment.exclusive");
    Spec boxStep =
        new Spec("Step-up", EnumSet.of(Equipment.BOX, Equipment.DUMBBELL, Equipment.ABMAT, Equipment.ELASTIC_BAND),
            Set.of(Technique.values()), null, false, Set.of(), Set.of());
    CatalogRules.normalizeAndCheck(boxStep, line(Set.of("BOX", "DUMBBELL"), Set.of()), List.of());
    CatalogRules.normalizeAndCheck(boxStep, line(Set.of("ABMAT", "ELASTIC_BAND"), Set.of()), List.of());
  }

  @Test
  @DisplayName("A load position needs a load it fits, written or implied (5 ter)")
  void loads() {
    Spec barbell = spec(Set.of(), Set.of());
    // Implied barbell: a back rack is a back squat, a goblet needs a bell
    CatalogRules.normalizeAndCheck(barbell, line(Set.of(), Set.of("BACK_RACK")), List.of());
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(barbell, line(Set.of(), Set.of("GOBLET")), List.of()))
        .isInstanceOf(InvalidWodMovementException.class)
        .hasMessage("error.wod.movement.technique.load");
    CatalogRules.normalizeAndCheck(barbell, line(Set.of("KETTLEBELL"), Set.of("GOBLET")), List.of());
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(barbell, line(Set.of("KETTLEBELL"), Set.of("BACK_RACK")), List.of()))
        .isInstanceOf(InvalidWodMovementException.class);

    // Bodyweight movement: a load position without load is refused
    Spec air = new Spec("Air", EnumSet.of(Equipment.DUMBBELL), Set.of(Technique.values()), null, false, Set.of(), Set.of());
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(air, line(Set.of(), Set.of("FRONT_RACK")), List.of()))
        .isInstanceOf(InvalidWodMovementException.class);
    assertThat(CatalogRules.loadOf(air, Set.of(), Set.of())).isNull();
    assertThat(CatalogRules.loadOf(barbell, Set.of("DUMBBELL"), Set.of())).isEqualTo(Equipment.DUMBBELL);
    assertThat(CatalogRules.loadOf(barbell, Set.of(), Set.of())).isEqualTo(Equipment.BARBELL);
  }

  @Test
  @DisplayName("loadLimits: one arm and alternating with bells, weighted never with a load, unless named")
  void loadLimits() {
    Set<Technique> all = Set.of(Technique.values());
    Set<Equipment> loads = EnumSet.of(Equipment.BARBELL, Equipment.DUMBBELL, Equipment.KETTLEBELL, Equipment.SANDBAG);
    Spec squat = new Spec("Squat", loads, all, Equipment.BARBELL, true, Set.of(), Set.of());
    // Back Squat + one arm / weighted: the implied barbell refuses them
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(squat, line(Set.of(), Set.of("BACK_RACK", "ONE_ARM")), List.of()))
        .hasMessage("error.wod.movement.technique.load");
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(squat, line(Set.of(), Set.of("BACK_RACK", "WEIGHTED")), List.of()))
        .hasMessage("error.wod.movement.technique.load");
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(squat, line(Set.of("SANDBAG"), Set.of("BEAR_HUG", "ALTERNATING")), List.of()))
        .hasMessage("error.wod.movement.technique.load");
    // Bells take one arm; a bodyweight squat (no position: no implied barbell) takes a vest
    CatalogRules.normalizeAndCheck(squat, line(Set.of("DUMBBELL"), Set.of("FRONT_RACK", "ONE_ARM")), List.of());
    CatalogRules.normalizeAndCheck(squat, line(Set.of(), Set.of("WEIGHTED")), List.of());
    // A usual name fixes another combination: Tama's single-arm barbell farmer carry
    Spec carry = new Spec("Carry", loads, all, null, false, Set.of(), Set.of(),
        List.of(new CatalogRules.NamedVariant(Set.of("FARMERS_CARRY", "ONE_ARM"), Set.of("BARBELL"))));
    CatalogRules.normalizeAndCheck(carry, line(Set.of("BARBELL"), Set.of("FARMERS_CARRY", "ONE_ARM")), List.of());
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(carry, line(Set.of("SANDBAG"), Set.of("ONE_ARM")), List.of()))
        .hasMessage("error.wod.movement.technique.load");
    // A lunge takes a load: one arm needs the implement; a dead hang takes none
    Spec lunge = new Spec("Lunge", loads, all, null, false, Set.of(), Set.of());
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(lunge, line(Set.of(), Set.of("ONE_ARM")), List.of()))
        .hasMessage("error.wod.movement.technique.load");
    Spec hang = new Spec("Dead Hang", EnumSet.of(Equipment.PULL_UP_BAR), all, Equipment.PULL_UP_BAR, false, Set.of(), Set.of());
    CatalogRules.normalizeAndCheck(hang, line(Set.of(), Set.of("ONE_ARM")), List.of());
    // Grips are a bar's; a fireman's carry holds no implement but its name fixes the position
    Spec bench = new Spec("Bench Press", loads, all, Equipment.BARBELL, false, Set.of(), Set.of());
    CatalogRules.normalizeAndCheck(bench, line(Set.of(), Set.of("CLOSE_GRIP")), List.of());
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(bench, line(Set.of("DUMBBELL"), Set.of("CLOSE_GRIP")), List.of()))
        .hasMessage("error.wod.movement.technique.load");
    Spec partner = new Spec("Partner Carry", Set.of(), all, null, false, Set.of(), Set.of(),
        List.of(new CatalogRules.NamedVariant(Set.of("ON_SHOULDER"), Set.of())));
    CatalogRules.normalizeAndCheck(partner, line(Set.of(), Set.of("ON_SHOULDER")), List.of());
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(partner, line(Set.of(), Set.of("BEAR_HUG")), List.of()))
        .hasMessage("error.wod.movement.technique.load");
  }

  @Test
  @DisplayName("techniqueEquipment: no hand release on rings, no kipping bench dip")
  void techniqueEquipment() {
    Spec spec = new Spec("Push-up", EnumSet.of(Equipment.RINGS, Equipment.BENCH), Set.of(Technique.values()),
        null, false, Set.of(), Set.of());
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(spec, line(Set.of("RINGS"), Set.of("HAND_RELEASE")), List.of()))
        .hasMessage("error.wod.movement.technique.equipment");
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(spec, line(Set.of("BENCH"), Set.of("KIPPING")), List.of()))
        .hasMessage("error.wod.movement.technique.equipment");
    CatalogRules.normalizeAndCheck(spec, line(Set.of("RINGS"), Set.of("KIPPING")), List.of());
  }

  @Test
  @DisplayName("A line prescribes what its movement takes: quantity, height, distance per rep, load (5 ter)")
  void prescription() {
    MovementResponse row =
        prescribed(List.of(LineQuantity.CALORIES, LineQuantity.DISTANCE, LineQuantity.TIME), null, false, false);
    CatalogRules.checkPrescription(row, WodMovement.builder().calories(20).build());
    // A machine written 21-15-9 counts calories; "max" of any quantity
    CatalogRules.checkPrescription(row, WodMovement.builder().repsScheme("21-15-9").build());
    CatalogRules.checkPrescription(row, WodMovement.builder().repsScheme("max").build());
    assertThatThrownBy(() -> CatalogRules.checkPrescription(row, WodMovement.builder().height(24.0).build()))
        .isInstanceOf(InvalidWodMovementException.class)
        .hasMessage("error.wod.movement.height");
    assertThatThrownBy(() -> CatalogRules.checkPrescription(row, WodMovement.builder().weight(20.0).build()))
        .isInstanceOf(InvalidWodMovementException.class)
        .hasMessage("error.wod.movement.load");

    MovementResponse thruster = prescribed(Movement.DEFAULT_QUANTITIES, null, false, true);
    CatalogRules.checkPrescription(thruster, WodMovement.builder().repsScheme("5").weight(60.0).build());
    assertThatThrownBy(
            () -> CatalogRules.checkPrescription(thruster, WodMovement.builder().distance(400.0).build()))
        .isInstanceOf(InvalidWodMovementException.class)
        .hasMessage("error.wod.movement.quantity");
    WodMovement perFiveFeet = WodMovement.builder().repsScheme("10").build();
    perFiveFeet.getRules().setRepDistance(1.5);
    assertThatThrownBy(() -> CatalogRules.checkPrescription(thruster, perFiveFeet))
        .isInstanceOf(InvalidWodMovementException.class)
        .hasMessage("error.wod.movement.rep.distance");
    CatalogRules.checkPrescription(prescribed(Movement.DEFAULT_QUANTITIES, null, true, true), perFiveFeet);
    // A box height needs a box on the line (Box Squat), a deficit or a platform its technique (5 quinquies)
    MovementResponse squat = prescribed(Movement.DEFAULT_QUANTITIES, HeightKind.BOX, false, false);
    WodMovement bare = WodMovement.builder().repsScheme("15").height(24.0).build();
    assertThatThrownBy(() -> CatalogRules.checkPrescription(squat, bare))
        .isInstanceOf(InvalidWodMovementException.class)
        .hasMessage("error.wod.movement.height");
    WodMovement onBox = WodMovement.builder().repsScheme("15").height(24.0).build();
    onBox.getEquipment().add("BOX");
    CatalogRules.checkPrescription(squat, onBox);
    MovementResponse hspu = prescribed(Movement.DEFAULT_QUANTITIES, HeightKind.DEFICIT, false, false);
    assertThatThrownBy(() -> CatalogRules.checkPrescription(hspu, bare))
        .isInstanceOf(InvalidWodMovementException.class);
    WodMovement deficit = WodMovement.builder().repsScheme("5").height(10.0).build();
    deficit.getTechniques().add("DEFICIT");
    CatalogRules.checkPrescription(hspu, deficit);
    CatalogRules.checkPrescription(prescribed(Movement.DEFAULT_QUANTITIES, HeightKind.TARGET, false, false), bare);
  }

  @Test
  @DisplayName("A burpee's bar or dumbbell is an obstacle, never a load")
  void obstacles() {
    CatalogRules.Spec burpee = new CatalogRules.Spec("Burpee", Set.of(Equipment.BARBELL, Equipment.DUMBBELL),
        Set.of(Technique.OVER, Technique.LATERAL), null, false, Set.of(), Set.of(), List.of(), true);
    assertThat(CatalogRules.slotOf(burpee, Equipment.DUMBBELL)).isEqualTo(Equipment.Slot.APPARATUS);
    assertThat(CatalogRules.loadOf(burpee, List.of("DUMBBELL"), List.of("OVER"))).isNull();
    CatalogRules.Spec thruster = new CatalogRules.Spec("Thruster", Set.of(Equipment.DUMBBELL), Set.of(),
        Equipment.BARBELL, false, Set.of(), Set.of());
    assertThat(CatalogRules.slotOf(thruster, Equipment.DUMBBELL)).isEqualTo(Equipment.Slot.LOAD);
    // A burpee lifting its own implement loads it (Burpee Deadlift, D253)
    assertThat(Category.BURPEES.holdsObstacles(null)).isTrue();
    assertThat(Category.BURPEES.holdsObstacles(Equipment.BOX)).isTrue();
    assertThat(Category.BURPEES.holdsObstacles(Equipment.BARBELL)).isFalse();
    Movement burpeeDeadlift =
        Movement.builder().name("Burpee Deadlift").category(Category.BURPEES).impliedEquipment(Equipment.BARBELL)
            .equipment(EnumSet.of(Equipment.DUMBBELL)).build();
    assertThat(burpeeDeadlift.isLoadable()).isTrue();
    assertThat(CatalogRules.slotOf(Spec.of(burpeeDeadlift), Equipment.DUMBBELL)).isEqualTo(Equipment.Slot.LOAD);
  }

  @Test
  @DisplayName("Weightlifting receptions and starts only with a bar or dumbbells")
  void liftingReceptions() {
    assertThat(Technique.SQUAT.loadLimit()).doesNotContain(Equipment.KETTLEBELL, Equipment.MEDICINE_BALL);
    assertThat(Technique.SPLIT.loadLimit()).contains(Equipment.BARBELL, Equipment.DUMBBELL);
    assertThat(Technique.DEFICIT.loadLimit()).contains(Equipment.TRAP_BAR);
    assertThat(Technique.HANG.loadLimit()).isNull();
  }

  private static MovementResponse prescribed(
      List<LineQuantity> quantities, HeightKind height, boolean advancing, boolean loadable) {
    return new MovementResponse(
        1L, "Move", null, Category.SQUAT, Set.of(), Set.of(), Set.of(), null, null, null, null, null, null,
        null, false, Set.of(), Set.of(), List.of(), Set.of(), Set.of(), Set.of(), Set.of(), PerSet.NONE,
        Set.of(), quantities, height, advancing, loadable);
  }

  @Test
  @DisplayName("Required values, rule by rule")
  void required() {
    assertRefused(RequiredRule.AMPLITUDE, Set.of(), Set.of());
    assertAccepted(RequiredRule.AMPLITUDE, Set.of(), Set.of("TOES_TO_BAR"));
    assertRefused(RequiredRule.ROTATIONS, Set.of(), Set.of());
    assertAccepted(RequiredRule.ROTATIONS, Set.of(), Set.of("DOUBLE_UNDER"));
    assertRefused(RequiredRule.SWING_STYLE, Set.of(), Set.of());
    assertAccepted(RequiredRule.SWING_STYLE, Set.of("KETTLEBELL"), Set.of("AMERICAN"));
    // The implied equipment states the equipment; a movement without one needs it written
    assertAccepted(RequiredRule.EQUIPMENT, Set.of(), Set.of());
    Spec rings =
        new Spec("Muscle-up", EnumSet.of(Equipment.RINGS, Equipment.PULL_UP_BAR), Set.of(), null, false,
            Set.of(RequiredRule.EQUIPMENT), Set.of());
    assertThatThrownBy(() -> CatalogRules.normalizeAndCheck(rings, line(Set.of(), Set.of()), List.of()))
        .isInstanceOf(InvalidWodMovementException.class);
    CatalogRules.normalizeAndCheck(rings, line(Set.of("RINGS"), Set.of()), List.of());
    assertAccepted(RequiredRule.LOAD_POSITION_IF_EQUIPMENT, Set.of(), Set.of());
    assertRefused(RequiredRule.LOAD_POSITION_IF_EQUIPMENT, Set.of("DUMBBELL"), Set.of());
    assertAccepted(RequiredRule.LOAD_POSITION_IF_EQUIPMENT, Set.of("BARBELL"), Set.of("FRONT_RACK"));    // A Hold on rings or parallettes is a support; on a pull-up bar it is not (lot E bis)
    Spec hold =
        new Spec("Hold", EnumSet.of(Equipment.RINGS, Equipment.PARALLETTES, Equipment.PULL_UP_BAR), Set.of(Technique.values()),
            null, false, Set.of(RequiredRule.SUPPORT_ON_RINGS_OR_PARALLETTES), Set.of());
    assertThatThrownBy(() -> CatalogRules.normalizeAndCheck(hold, line(Set.of("RINGS"), Set.of()), List.of()))
        .hasMessage("error.wod.movement.required.support_on_rings_or_parallettes");
    CatalogRules.normalizeAndCheck(hold, line(Set.of("RINGS"), Set.of("SUPPORT")), List.of());
    CatalogRules.normalizeAndCheck(hold, line(Set.of("PULL_UP_BAR"), Set.of()), List.of());
    // Parallel bars too (D248)
    Spec dipBars =
        new Spec("Hold", EnumSet.of(Equipment.PARALLEL_BARS), Set.of(Technique.values()), null, false,
            Set.of(RequiredRule.SUPPORT_ON_RINGS_OR_PARALLETTES), Set.of());
    assertThatThrownBy(() -> CatalogRules.normalizeAndCheck(dipBars, line(Set.of("PARALLEL_BARS"), Set.of()), List.of()))
        .isInstanceOf(InvalidWodMovementException.class);
  }

  @Test
  @DisplayName("SUPPORT: on rings, parallettes or parallel bars, never with a load; the Worm takes rack positions")
  void supportAndWorm() {
    Set<Equipment> allowed = EnumSet.of(Equipment.RINGS, Equipment.PULL_UP_BAR, Equipment.BARBELL, Equipment.WORM);
    Spec hold = new Spec("Hold", allowed, Set.of(Technique.values()), null, false, Set.of(), Set.of());
    CatalogRules.normalizeAndCheck(hold, line(Set.of("RINGS"), Set.of("SUPPORT")), List.of());
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(hold, line(Set.of("PULL_UP_BAR"), Set.of("SUPPORT")), List.of()))
        .hasMessage("error.wod.movement.technique.equipment");
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(hold, line(Set.of("BARBELL"), Set.of("SUPPORT")), List.of()))
        .isInstanceOf(InvalidWodMovementException.class);
    CatalogRules.normalizeAndCheck(hold, line(Set.of("WORM"), Set.of("FRONT_RACK")), List.of());
    CatalogRules.normalizeAndCheck(hold, line(Set.of("WORM"), Set.of("OVERHEAD")), List.of());
  }

  private static void assertRefused(RequiredRule rule, Set<String> equipment, Set<String> techniques) {
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(spec(Set.of(rule), Set.of()), line(equipment, techniques), List.of()))
        .isInstanceOf(InvalidWodMovementException.class);
  }

  private static void assertAccepted(RequiredRule rule, Set<String> equipment, Set<String> techniques) {
    CatalogRules.normalizeAndCheck(spec(Set.of(rule), Set.of()), line(equipment, techniques), List.of());
  }

  @Test
  @DisplayName("A component technique must belong to that component")
  void components() {
    WodMovement good = line(Set.of(), Set.of());
    good.setComponentTechniques(Set.of(new ComponentTechnique(2, "SPLIT")));
    CatalogRules.normalizeAndCheck(spec(Set.of(), Set.of()), good, List.of(Set.of(Technique.POWER), Set.of(Technique.SPLIT)));

    WodMovement wrong = line(Set.of(), Set.of());
    wrong.setComponentTechniques(Set.of(new ComponentTechnique(1, "SPLIT")));
    assertThatThrownBy(
            () -> CatalogRules.normalizeAndCheck(spec(Set.of(), Set.of()), wrong, List.of(Set.of(Technique.POWER), Set.of(Technique.SPLIT))))
        .isInstanceOf(InvalidWodMovementException.class);
  }

  private static Movement movement(Long id, String name) {
    return Movement.builder()
        .id(id)
        .name(name)
        .equipment(new HashSet<>(Set.of(Equipment.BARBELL, Equipment.DUMBBELL)))
        .techniques(new HashSet<>(Set.of(Technique.POWER, Technique.HANG, Technique.PAUSED)))
        .impliedEquipment(Equipment.BARBELL)
        .build();
  }

  private static MovementUsualName usual(Movement m, String name, Set<String> techniques, Set<String> equipment) {
    return MovementUsualName.builder()
        .movement(m)
        .nameEn(name)
        .techniques(new HashSet<>(techniques))
        .equipment(new HashSet<>(equipment))
        .build();
  }

  @Test
  @DisplayName("A line reads as its most precise usual name, then what remains")
  void display() {
    Movement clean = movement(1L, "Clean");
    clean.getUsualNames().add(usual(clean, "Clean", Set.of(), Set.of()));
    clean.getUsualNames().add(usual(clean, "Power Clean", Set.of("POWER"), Set.of()));
    clean.getUsualNames().add(usual(clean, "Hang Power Clean", Set.of("HANG", "POWER"), Set.of()));

    WodMovement line = line(Set.of("BARBELL"), Set.of("POWER", "PAUSED"));
    line.setMovement(clean);
    WodMovementDisplay display = CatalogRules.display(line);
    assertThat(display.usualNameEn()).isEqualTo("Power Clean");
    assertThat(display.remainingTechniques()).containsExactly("PAUSED");
    assertThat(display.remainingEquipment()).isEmpty();
    assertThat(display.variant()).isTrue();

    WodMovement base = line(Set.of(), Set.of());
    base.setMovement(clean);
    assertThat(CatalogRules.display(base).variant()).isFalse();

    WodMovement implied = line(Set.of("BARBELL"), Set.of());
    implied.setMovement(clean);
    assertThat(CatalogRules.display(implied).variant()).isFalse();
  }

  @Test
  @DisplayName("Adjustments change the role; on a collision the lowest role wins")
  void effectiveRoles_lowestWins() {
    Movement m = movement(1L, "Move");
    Muscle glutes = Muscle.builder().id(1L).medicalName("Glutes").build();
    m.getTargetedMuscles().add(MovementMuscle.builder().muscle(glutes).role(MuscleRole.AGONIST).build());
    m.getRoleAdjustments().add(adjustment(m, "POWER", glutes, MuscleRole.SYNERGIST));
    m.getRoleAdjustments().add(adjustment(m, "HANG", glutes, MuscleRole.STABILIZER));

    assertThat(CatalogRules.effectiveRoles(m, Set.of(), Set.of())).containsEntry(glutes, MuscleRole.AGONIST);
    assertThat(CatalogRules.effectiveRoles(m, Set.of("POWER"), Set.of())).containsEntry(glutes, MuscleRole.SYNERGIST);
    Map<Muscle, MuscleRole> both = CatalogRules.effectiveRoles(m, Set.of("POWER", "HANG"), Set.of());
    assertThat(both).containsEntry(glutes, MuscleRole.STABILIZER);
  }

  @Test
  @DisplayName("D199: a single dumbbell held in one hand triggers the ONE_ARM adjustments, a kettlebell does not")
  void effectiveRoles_oneDumbbell() {
    Movement m = movement(2L, "Deadlift");
    m.getEquipment().addAll(Set.of(Equipment.DUMBBELL, Equipment.KETTLEBELL));
    m.getDumbbellBases().add(new DumbbellBase("", 1));
    Muscle obliques = Muscle.builder().id(2L).medicalName("Obliques").build();
    m.getTargetedMuscles().add(MovementMuscle.builder().muscle(obliques).role(MuscleRole.STABILIZER).build());
    m.getRoleAdjustments().add(adjustment(m, "ONE_ARM", obliques, MuscleRole.SYNERGIST));

    assertThat(CatalogRules.effectiveRoles(m, Set.of(), Set.of("DUMBBELL")))
        .containsEntry(obliques, MuscleRole.SYNERGIST);
    assertThat(CatalogRules.effectiveRoles(m, Set.of("DOUBLE"), Set.of("DUMBBELL")))
        .containsEntry(obliques, MuscleRole.STABILIZER);
    assertThat(CatalogRules.effectiveRoles(m, Set.of(), Set.of("KETTLEBELL")))
        .containsEntry(obliques, MuscleRole.STABILIZER);
    assertThat(CatalogRules.effectiveRoles(m, Set.of("ONE_ARM"), Set.of("KETTLEBELL")))
        .containsEntry(obliques, MuscleRole.SYNERGIST);
  }

  private static MovementRoleAdjustment adjustment(Movement m, String trigger, Muscle muscle, MuscleRole role) {
    return MovementRoleAdjustment.builder()
        .id((long) trigger.hashCode())
        .movement(m)
        .triggerKind(TriggerKind.TECHNIQUE)
        .trigger(trigger)
        .muscle(muscle)
        .role(role)
        .build();
  }

  @Test
  @DisplayName("A chain cannot contain itself, even through another movement")
  void checkMovement_cycle() {
    Movement a = movement(1L, "A");
    Movement b = movement(2L, "B");
    a.setComponents(new ArrayList<>(List.of(MovementComponent.builder().chain(a).component(b).componentOrder(1).build())));
    b.getAcceptedMovements().add(a);
    assertThatThrownBy(() -> CatalogRules.checkMovement(a)).isInstanceOf(DataConflictException.class);
  }

  @Test
  @DisplayName("A movement never lists a muscle and its group")
  void checkMovement_muscleAndGroup() {
    Movement m = movement(1L, "Move");
    Muscle group = Muscle.builder().id(1L).medicalName("Deltoids").build();
    Muscle child = Muscle.builder().id(2L).medicalName("Anterior Deltoid").parent(group).build();
    m.getTargetedMuscles().add(MovementMuscle.builder().id(1L).muscle(group).role(MuscleRole.AGONIST).build());
    m.getTargetedMuscles().add(MovementMuscle.builder().id(2L).muscle(child).role(MuscleRole.SYNERGIST).build());
    assertThatThrownBy(() -> CatalogRules.checkMovement(m)).isInstanceOf(DataConflictException.class);
  }

  @Test
  @DisplayName("An adjustment or a usual name only uses values the movement allows")
  void checkMovement_values() {
    Movement m = movement(1L, "Move");
    Muscle muscle = Muscle.builder().id(1L).medicalName("Glutes").build();
    m.getRoleAdjustments().add(adjustment(m, "SPLIT", muscle, MuscleRole.AGONIST));
    assertThatThrownBy(() -> CatalogRules.checkMovement(m)).isInstanceOf(DataConflictException.class);

    Movement n = movement(2L, "Other");
    n.getUsualNames().add(usual(n, "Split Other", Set.of("SPLIT"), Set.of()));
    assertThatThrownBy(() -> CatalogRules.checkMovement(n)).isInstanceOf(DataConflictException.class);
  }

  @Test
  @DisplayName("An agonist must be able to act on a joint of the movement; a stabilizer need not")
  void checkMovement_joints() {
    Movement m = movement(1L, "Move");
    m.getJointActions().add(new MovementJointAction("", JointAction.KNEE_EXT, Regime.DYNAMIC));
    Muscle glutes = Muscle.builder().id(1L).medicalName("Glutes").jointActions(Set.of(JointAction.HIP_EXT)).build();
    m.getTargetedMuscles().add(MovementMuscle.builder().id(1L).muscle(glutes).role(MuscleRole.STABILIZER).build());
    CatalogRules.checkMovement(m);

    m.getTargetedMuscles().clear();
    m.getTargetedMuscles().add(MovementMuscle.builder().id(2L).muscle(glutes).role(MuscleRole.AGONIST).build());
    assertThatThrownBy(() -> CatalogRules.checkMovement(m)).isInstanceOf(DataConflictException.class);

    m.getJointActions().add(new MovementJointAction("", JointAction.HIP_EXT, Regime.DYNAMIC));
    CatalogRules.checkMovement(m);
  }

  private static Movement family(String name, Category category, PerSet perSet) {
    return Movement.builder()
        .id((long) name.hashCode())
        .name(name)
        .category(category)
        .perSet(perSet)
        .equipment(new HashSet<>(Set.of(Equipment.BARBELL, Equipment.ELASTIC_BAND)))
        .techniques(new HashSet<>(Set.of(Technique.BACK_RACK, Technique.WEIGHTED)))
        .build();
  }

  private static WodMovement on(Movement movement, Set<String> equipment, Set<String> techniques) {
    WodMovement line = line(equipment, techniques);
    line.setMovement(movement);
    return line;
  }

  @Test
  @DisplayName("Patterns: the most precise usual name's, else the movement's, else a chain's components (D177)")
  void patterns_usualNameThenMovement() {
    Movement clean = family("Clean", Category.CLEAN, PerSet.NONE);
    clean.setTechniques(new HashSet<>(Set.of(Technique.POWER, Technique.HANG)));
    clean.setPatterns(EnumSet.of(MovementPattern.SQUAT, MovementPattern.HINGE, MovementPattern.PULL_V));
    MovementUsualName power = usual(clean, "Power Clean", Set.of("POWER"), Set.of());
    power.setPatterns(EnumSet.of(MovementPattern.HINGE, MovementPattern.PULL_V));
    clean.getUsualNames().add(power);
    clean.getUsualNames().add(usual(clean, "Hang Power Clean", Set.of("HANG", "POWER"), Set.of()));

    assertThat(CatalogRules.patterns(on(clean, Set.of(), Set.of())))
        .containsExactly(MovementPattern.SQUAT, MovementPattern.HINGE, MovementPattern.PULL_V);
    assertThat(CatalogRules.patterns(on(clean, Set.of(), Set.of("POWER"))))
        .containsExactly(MovementPattern.HINGE, MovementPattern.PULL_V);
    // The most precise name has none: the movement's, never a less precise name's
    assertThat(CatalogRules.patterns(on(clean, Set.of(), Set.of("HANG", "POWER"))))
        .contains(MovementPattern.SQUAT);

    Movement thruster = family("Thruster", Category.COMPLEXES, PerSet.NONE);
    Movement press = family("Shoulder Press", Category.PRESS_AND_JERK, PerSet.NONE);
    press.setPatterns(EnumSet.of(MovementPattern.PUSH_V));
    Movement squat = family("Squat", Category.SQUAT, PerSet.NONE);
    squat.setPatterns(EnumSet.of(MovementPattern.SQUAT));
    thruster.setComponents(new ArrayList<>(List.of(
        MovementComponent.builder().chain(thruster).component(squat).componentOrder(1).build(),
        MovementComponent.builder().chain(thruster).component(press).componentOrder(2).build())));
    assertThat(CatalogRules.patterns(on(thruster, Set.of(), Set.of())))
        .containsExactly(MovementPattern.SQUAT, MovementPattern.PUSH_V);
  }

  @Test
  @DisplayName("A set's value is the usual name's, unit by unit, else the movement's (D126)")
  void perSet_usualNameThenMovement() {
    Movement squat = family("Squat", Category.SQUAT, new PerSet(10, null, 60, null));
    MovementUsualName air = usual(squat, "Air Squat", Set.of(), Set.of());
    air.setPerSet(new PerSet(20, null, null, null));
    squat.getUsualNames().add(air);
    squat.getUsualNames().add(usual(squat, "Back Squat", Set.of("BACK_RACK"), Set.of("BARBELL")));

    assertThat(CatalogRules.perSet(on(squat, Set.of(), Set.of())))
        .isEqualTo(new PerSet(20, null, 60, null));
    // The most precise name has no value: the movement's, never a less precise name's
    assertThat(CatalogRules.perSet(on(squat, Set.of("BARBELL"), Set.of("BACK_RACK"))))
        .isEqualTo(new PerSet(10, null, 60, null));
  }

  @Test
  @DisplayName("A line's modality: usual name, else family; a load makes it weightlifting (D127)")
  void modality_perLine() {
    Movement squat = family("Squat", Category.SQUAT, PerSet.NONE);
    MovementUsualName air = usual(squat, "Air Squat", Set.of(), Set.of());
    air.setModality(Modality.GYMNASTICS);
    squat.getUsualNames().add(air);
    assertThat(CatalogRules.modality(on(squat, Set.of(), Set.of()))).isEqualTo(Modality.GYMNASTICS);
    WodMovement weighted = on(squat, Set.of(), Set.of());
    weighted.setWeight(20.0);
    assertThat(CatalogRules.modality(weighted)).isEqualTo(Modality.WEIGHTLIFTING);
    assertThat(CatalogRules.modality(on(squat, Set.of("BARBELL"), Set.of("BACK_RACK"))))
        .isEqualTo(Modality.WEIGHTLIFTING);

    Movement pullUp = family("Pull-up", Category.PULLING, PerSet.NONE);
    assertThat(CatalogRules.modality(on(pullUp, Set.of(), Set.of()))).isEqualTo(Modality.GYMNASTICS);
    // Equipment alone never decides: an assistance band is apparatus
    assertThat(CatalogRules.modality(on(pullUp, Set.of("ELASTIC_BAND"), Set.of())))
        .isEqualTo(Modality.GYMNASTICS);
    assertThat(CatalogRules.modality(on(pullUp, Set.of(), Set.of("WEIGHTED"))))
        .isEqualTo(Modality.WEIGHTLIFTING);
    WodMovement noLoad = on(pullUp, Set.of(), Set.of());
    noLoad.setWeight(0.0);
    assertThat(CatalogRules.modality(noLoad)).isEqualTo(Modality.GYMNASTICS);

    Movement running = family("Running", Category.CARDIO, PerSet.NONE);
    assertThat(CatalogRules.modality(on(running, Set.of(), Set.of())))
        .isEqualTo(Modality.MONOSTRUCTURAL);
    assertThat(CatalogRules.modality(on(running, Set.of(), Set.of("WEIGHTED"))))
        .isEqualTo(Modality.WEIGHTLIFTING);

    assertThat(CatalogRules.modalities(List.of(on(running, Set.of(), Set.of()), on(pullUp, Set.of(), Set.of()))))
        .containsExactlyInAnyOrder(Modality.MONOSTRUCTURAL, Modality.GYMNASTICS);
  }
}
