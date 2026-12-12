package apex.stellar.aldebaran.model.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Enumeration of physical equipment used in CrossFit and functional training.
 *
 * <p>This enum categorizes the various implements required to perform specific movements. It acts
 * as a filter for workout search (e.g., "Show me workouts requiring only a Kettlebell") and helps
 * in inventory management for Affiliates.
 */
@Getter
@RequiredArgsConstructor
public enum Equipment {

  // --- Weightlifting & Strength ---
  BARBELL(EquipmentCategory.WEIGHTLIFTING_STRENGTH, Slot.LOAD),
  PLATES(EquipmentCategory.WEIGHTLIFTING_STRENGTH, Slot.LOAD),
  DUMBBELL(EquipmentCategory.WEIGHTLIFTING_STRENGTH, Slot.LOAD),
  KETTLEBELL(EquipmentCategory.WEIGHTLIFTING_STRENGTH, Slot.LOAD),
  TRAP_BAR(EquipmentCategory.WEIGHTLIFTING_STRENGTH, Slot.LOAD),
  AXLE_BAR(EquipmentCategory.WEIGHTLIFTING_STRENGTH, Slot.LOAD),
  MEDICINE_BALL(EquipmentCategory.WEIGHTLIFTING_STRENGTH, Slot.LOAD),
  D_BALL(EquipmentCategory.WEIGHTLIFTING_STRENGTH, Slot.LOAD),
  SANDBAG(EquipmentCategory.WEIGHTLIFTING_STRENGTH, Slot.LOAD),
  SLAM_BALL(EquipmentCategory.WEIGHTLIFTING_STRENGTH, Slot.LOAD),
  BENCH(EquipmentCategory.WEIGHTLIFTING_STRENGTH, Slot.APPARATUS),
  MACHINE(EquipmentCategory.WEIGHTLIFTING_STRENGTH, Slot.APPARATUS),

  // --- Gymnastics & Bodyweight Rig ---
  PULL_UP_BAR(EquipmentCategory.GYMNASTICS_BODYWEIGHT, Slot.APPARATUS),
  RINGS(EquipmentCategory.GYMNASTICS_BODYWEIGHT, Slot.APPARATUS),
  PARALLETTES(EquipmentCategory.GYMNASTICS_BODYWEIGHT, Slot.APPARATUS),
  PARALLEL_BARS(EquipmentCategory.GYMNASTICS_BODYWEIGHT, Slot.APPARATUS),
  MATADOR(EquipmentCategory.GYMNASTICS_BODYWEIGHT, Slot.APPARATUS),
  ROPE(EquipmentCategory.GYMNASTICS_BODYWEIGHT, Slot.APPARATUS),
  PEGBOARD(EquipmentCategory.GYMNASTICS_BODYWEIGHT, Slot.APPARATUS),
  ABMAT(EquipmentCategory.GYMNASTICS_BODYWEIGHT, Slot.ACCESSORY),
  AB_WHEEL(EquipmentCategory.GYMNASTICS_BODYWEIGHT, Slot.APPARATUS),
  BOX(EquipmentCategory.GYMNASTICS_BODYWEIGHT, Slot.APPARATUS),
  ELASTIC_BAND(EquipmentCategory.GYMNASTICS_BODYWEIGHT, Slot.ACCESSORY),

  // --- Monostructural / Cardio Machines ---
  ROWER(EquipmentCategory.MONOSTRUCTURAL_CARDIO_MACHINES, Slot.MACHINE),
  ASSAULT_BIKE(EquipmentCategory.MONOSTRUCTURAL_CARDIO_MACHINES, Slot.MACHINE),
  ECHO_BIKE(EquipmentCategory.MONOSTRUCTURAL_CARDIO_MACHINES, Slot.MACHINE),
  SKI_ERG(EquipmentCategory.MONOSTRUCTURAL_CARDIO_MACHINES, Slot.MACHINE),
  BIKE_ERG(EquipmentCategory.MONOSTRUCTURAL_CARDIO_MACHINES, Slot.MACHINE),
  CURVED_TREADMILL(EquipmentCategory.MONOSTRUCTURAL_CARDIO_MACHINES, Slot.MACHINE),
  TREADMILL(EquipmentCategory.MONOSTRUCTURAL_CARDIO_MACHINES, Slot.MACHINE),
  GHD(EquipmentCategory.MONOSTRUCTURAL_CARDIO_MACHINES, Slot.APPARATUS),
  JUMP_ROPE(EquipmentCategory.MONOSTRUCTURAL_CARDIO_MACHINES, Slot.ACCESSORY),
  HEAVY_ROPE(EquipmentCategory.MONOSTRUCTURAL_CARDIO_MACHINES, Slot.ACCESSORY),
  BATTLE_ROPE(EquipmentCategory.MONOSTRUCTURAL_CARDIO_MACHINES, Slot.APPARATUS),

  // --- Strongman & Odd Objects---
  SLED(EquipmentCategory.STRONGMAN_ODD_OBJECT, Slot.APPARATUS),
  SLED_AND_ROPE(EquipmentCategory.STRONGMAN_ODD_OBJECT, Slot.APPARATUS),
  HARNESS(EquipmentCategory.STRONGMAN_ODD_OBJECT, Slot.ACCESSORY),
  YOKE(EquipmentCategory.STRONGMAN_ODD_OBJECT, Slot.LOAD),
  HANDLES(EquipmentCategory.STRONGMAN_ODD_OBJECT, Slot.LOAD),
  TIRE(EquipmentCategory.STRONGMAN_ODD_OBJECT, Slot.LOAD),
  ATLAS_STONE(EquipmentCategory.STRONGMAN_ODD_OBJECT, Slot.LOAD),
  KEG(EquipmentCategory.STRONGMAN_ODD_OBJECT, Slot.LOAD),
  LOG(EquipmentCategory.STRONGMAN_ODD_OBJECT, Slot.LOAD),
  // Long padded bar carried by a whole team (lot E bis): the line says how many athletes hold it
  WORM(EquipmentCategory.STRONGMAN_ODD_OBJECT, Slot.LOAD);

  private final EquipmentCategory category;
  private final Slot slot;

  /**
   * Represents various categories of equipment used in training, based on their primary function or
   * usage.
   */
  public enum EquipmentCategory {
    WEIGHTLIFTING_STRENGTH,
    GYMNASTICS_BODYWEIGHT,
    MONOSTRUCTURAL_CARDIO_MACHINES,
    STRONGMAN_ODD_OBJECT
  }

  /**
   * The role of an equipment on a WOD line (lot E, phase 5 ter): a line holds at most one load, one
   * apparatus and one cardio machine; accessories (band, AbMat, harness...) add freely. Two
   * dumbbells are one load with the {@code DOUBLE} technique.
   */
  public enum Slot {
    LOAD,
    APPARATUS,
    MACHINE,
    ACCESSORY
  }
}
