import {MuscleResponse} from './muscle.model';

export interface MovementSummaryResponse {
  id: number;
  name: string;
  nameAbbreviation?: string;
  category: string;
  imageUrl?: string;
  /** Steps of a chain, in order. */
  componentNames?: string[] | null;
  /** Movements an "either" movement accepts. */
  acceptedNames?: string[] | null;
}

export interface MovementRequest {
  // --- Identification ---
  name: string;
  nameAbbreviation?: string;
  category: string;
  // --- Characteristics ---
  equipment?: string[];
  techniques?: string[];
  muscles?: MovementMuscleRequest[];
  // --- Internationalized Content ---
  descriptionEn?: string;
  descriptionFr?: string;
  coachingCuesEn?: string;
  coachingCuesFr?: string;
  // --- Media ---
  videoUrl?: string;
  imageUrl?: string;
  // --- Catalog model ---
  impliedEquipment?: string | null;
  impliedRequiresPosition?: boolean;
  requiredRules?: string[];
  dumbbellBases?: DumbbellBase[];
  components?: MovementComponent[];
  acceptedMovementIds?: number[];
  roleAdjustments?: RoleAdjustment[];
  jointActions?: MovementJointAction[];
  usualNames?: UsualName[];
  perSet?: PerSet | null;
  /** Fundamental movement patterns (lot D', D177). */
  patterns?: MovementPattern[];
  /** Prescription sheet (lot E, 5 ter): omitted quantities keep the current ones; send heightKind and advancing back. */
  quantities?: MovementQuantity[];
  heightKind?: HeightKind | null;
  advancing?: boolean;
}

export interface MovementResponse {
  // --- Identification ---
  id: number;
  name: string;
  nameAbbreviation?: string;
  category: string;
  // --- Characteristics ---
  equipment: string[];
  techniques: string[];
  targetedMuscles: MovementMuscleResponse[];
  // --- Internationalized Content ---
  descriptionEn?: string;
  descriptionFr?: string;
  coachingCuesEn?: string;
  coachingCuesFr?: string;
  // --- Media ---
  videoUrl?: string;
  imageUrl?: string;
  // --- Catalog model ---
  impliedEquipment?: string | null;
  impliedRequiresPosition?: boolean;
  requiredRules?: string[];
  dumbbellBases?: DumbbellBase[];
  components?: MovementComponent[];
  acceptedMovements?: AcceptedMovement[];
  roleAdjustments?: RoleAdjustment[];
  jointActions?: MovementJointAction[];
  usualNames?: UsualName[];
  perSet?: PerSet | null;
  patterns?: MovementPattern[];
  // --- Prescription sheet (lot E, phase 5 ter) ---
  /** Quantities a WOD line may prescribe, the usual one first; "max" of any of them is always possible. */
  quantities?: MovementQuantity[];
  heightKind?: HeightKind | null;
  /** Covers ground: a line may count one rep per distance. */
  advancing?: boolean;
  /** A line may prescribe a load (Aldebaran decides). */
  loadable?: boolean;
}

/** What a WOD line of a movement may prescribe (`LineQuantity` without MAX). */
export type MovementQuantity = 'REPS' | 'CALORIES' | 'DISTANCE' | 'TIME';

/** The height a line of a movement may prescribe: a plyo box or a target. */
export type HeightKind = 'BOX' | 'TARGET' | 'DEFICIT' | 'PLATFORM';

/**
 * What one set is worth in each unit a WOD line can be written in (PerSet, weekly balance D126):
 * a line is divided by the value of its unit; null = no set in that unit.
 */
export interface PerSet {
  reps?: number | null;
  meters?: number | null;
  seconds?: number | null;
  calories?: number | null;
}

/** Number of dumbbells of a line without laterality; an empty position = no position, null count = free. */
export interface DumbbellBase {
  loadPosition: string;
  implementCount: number | null;
}

/** One step of a chained movement (MovementComponentDto). */
export interface MovementComponent {
  componentOrder: number;
  movementId: number;
  movementName?: string;
  countsForRecords: boolean;
  techniques?: string[];
  equipment?: string[];
}

export interface AcceptedMovement {
  id: number;
  name: string;
}

/** A technique or equipment that adds a muscle or changes its role (RoleAdjustmentDto). */
export interface RoleAdjustment {
  triggerKind: 'TECHNIQUE' | 'EQUIPMENT';
  trigger: string;
  muscleId: number;
  muscleName?: string;
  role: string;
}

/** What a joint does in a movement; an empty trigger = the base movement. */
export interface MovementJointAction {
  trigger: string;
  action: string;
  regime: 'DYNAMIC' | 'HELD';
}

/** A usual name of a movement (UsualNameDto); a chain component's technique is written `1:POWER`. */
export interface UsualName {
  nameEn: string;
  nameFr?: string | null;
  searchTerms?: string | null;
  techniques?: string[];
  equipment?: string[];
  descriptionEn?: string | null;
  descriptionFr?: string | null;
  videoUrl?: string | null;
  /** Value of one set of this variant; empty values = the movement's. */
  perSet?: PerSet | null;
  /** Modality of this variant (Air Squat: GYMNASTICS); null = the movement's family. */
  modality?: string | null;
  /** Movement patterns of this variant (Power Clean: no SQUAT); empty = the movement's. */
  patterns?: MovementPattern[];
  /** Quantities of this variant, the usual one first (Hollow Rock: reps); empty = the movement's. */
  quantities?: MovementQuantity[];
}

/** A movement pattern of the programming radar (lot D', D175-D179): an axis or one of its details. */
export type MovementPattern =
  | 'SQUAT' | 'HINGE' | 'LUNGE' | 'PUSH_V' | 'PUSH_H' | 'PULL_V' | 'PULL_H'
  | 'CARRY' | 'GAIT' | 'CRAWL' | 'CYCLIC' | 'JUMP'
  | 'CORE_FLEXION' | 'CORE_EXTENSION' | 'CORE_ROTATION' | 'CORE_LATERAL_FLEXION';

/** The radar axes, in display order, with their patterns (MovementPattern.Axis in Aldebaran). */
export const PATTERN_AXES: readonly {axis: string; patterns: readonly MovementPattern[]}[] = [
  {axis: 'SQUAT', patterns: ['SQUAT']},
  {axis: 'HINGE', patterns: ['HINGE']},
  {axis: 'PUSH', patterns: ['PUSH_V', 'PUSH_H']},
  {axis: 'PULL', patterns: ['PULL_V', 'PULL_H']},
  {axis: 'LUNGE', patterns: ['LUNGE']},
  {axis: 'LOCOMOTION', patterns: ['CARRY', 'GAIT', 'CRAWL', 'CYCLIC', 'JUMP']},
  {axis: 'CORE', patterns: ['CORE_FLEXION', 'CORE_EXTENSION', 'CORE_ROTATION', 'CORE_LATERAL_FLEXION']}
];

/** One entry of the movement search (UsualNameOptionResponse). */
export interface UsualNameOption {
  movementId: number;
  movementName: string;
  category: string;
  nameEn: string;
  nameFr?: string | null;
  searchTerms?: string | null;
  techniques: string[];
  equipment: string[];
  impliedEquipment?: string | null;
  /** What a line of this name counts in, the usual one first (lot E 9.5). */
  quantities?: MovementQuantity[];
  /** A line of the movement may carry a load. */
  loadable?: boolean;
}

/** A muscle of a chosen variant (VariantMuscleResponse). */
export interface VariantMuscle {
  muscleId: number;
  medicalName: string;
  commonNameEn?: string | null;
  commonNameFr?: string | null;
  role: 'AGONIST' | 'SYNERGIST' | 'STABILIZER';
}

/** A movement for a chosen variant (MovementVariantResponse). */
export interface MovementVariant {
  usualNameEn?: string | null;
  usualNameFr?: string | null;
  descriptionEn?: string | null;
  descriptionFr?: string | null;
  videoUrl?: string | null;
  implementCount?: number | null;
  variantKey: string;
  muscles: VariantMuscle[];
}

export interface MovementMuscleRequest {
  // --- Relationships ---
  muscleId: number;
  role: string;
}

export interface MovementMuscleResponse {
  // --- Relationships ---
  muscle: MuscleResponse;
  role: string;
}

export interface MovementReferenceData {
  // --- Modalities and Categories ---
  categoryGroups: Record<string, string[]>;
  // -- Equipment ---
  equipmentGroups: Record<string, string[]>;
  // -- Techniques ---
  techniqueGroups: Record<string, string[]>;
  // Technique types a line can only hold one value of
  exclusiveTechniqueSets: string[][];
  /** Role of each equipment on a line (LOAD, APPARATUS, MACHINE, ACCESSORY): one load, apparatus, machine at most. */
  equipmentSlots?: Record<string, string>;
  /** Loads a technique needs (load positions, swings, two implements). */
  techniqueLoads?: Record<string, string[]>;
  /** Loads a technique accepts when the line holds one (one arm: bells; weighted: none). */
  techniqueLoadLimits?: Record<string, string[]>;
  /** Equipment a technique cannot be done with (hand release on rings, kipping bench dip...). */
  techniqueExcludedEquipment?: Record<string, string[]>;
  /** Families whose bars and dumbbells are obstacles, never a load (burpees; lot E, 5 quinquies). */
  obstacleCategories?: string[];
  /** Height kinds that need a value on the line (BOX: BOX, DEFICIT: DEFICIT, PLATFORM: TO_PLATFORM). */
  heightConditions?: Record<string, string>;
}
