import {MovementResponse, MovementSummaryResponse} from './movement.model';

/** Part of a WOD a movement belongs to. */
export type WodSegment = 'BUY_IN' | 'MAIN' | 'BUY_OUT';

/** How the members of a team share the work, and how much a line asks from them. */
export type TeamMode = 'YOU_GO_I_GO' | 'SPLIT' | 'SYNCHRO' | 'PARALLEL' | 'STAGGERED';
export type TeamSplit = 'TOTAL' | 'EACH' | 'EACH_IN_TURN' | 'TOGETHER';

/** Lot E (D198): score mode, computed team score, relay handover, carried load, line sex, position field. */
export type ScoreMode = 'NORMAL' | 'SUM_OF_ROUND_TIMES';
export type TeamScoreMode = 'SUM_OF_MEMBER_BESTS' | 'TOTAL_LOAD_LIFTED' | 'SUM_OF_GROUP_TIMES';
export type RelayHandover = 'WHOLE_WOD' | 'EVERY_SET' | 'EVERY_ROUND';
export type CarriedLoadType = 'VEST' | 'BACKPACK';
export type PerformedBy = 'MEN' | 'WOMEN';
export type PositionField = 'REPS' | 'WEIGHT' | 'WEIGHT_FEMALE' | 'DISTANCE' | 'CALORIES';

/**
 * Rules of a WOD (lot E, D198, Aldebaran WodRulesDto): blocks repeated, time gained, linked WOD, score mode,
 * women's values, carried load details, rare rules text, official Scaled format, team composition and relay.
 */
export interface WodRules {
  blocksRepeat?: boolean;
  timeGainSeconds?: number | null;
  timeGainEveryRounds?: number | null;
  followsWodId?: number | null;
  followsStartOffsetSeconds?: number | null;
  followsSharedCap?: boolean;
  // Ties broken by the athlete's score on the WOD followed (18.2a by 18.2)
  followsTiebreak?: boolean;
  scoreMode?: ScoreMode;
  // A TIME score where the longest is the best (a hold)
  higherIsBetter?: boolean;
  repsPerRoundFemale?: number | null;
  timeCapSecondsFemale?: number | null;
  restAsNeeded?: boolean;
  barIntervalSeconds?: number | null;
  attemptsPerLift?: number | null;
  // Lines done in any order, split freely (Murph); buy-in and cash-out kept
  partitioned?: boolean;
  carriedLoadType?: CarriedLoadType | null;
  carriedLoadOptional?: boolean;
  // The load is on every line (default), else on the lines with carriesLoad
  carriedLoadAllLines?: boolean;
  standardEn?: string | null;
  standardFr?: string | null;
  scaledStructure?: string | null;
  scaledRounds?: number | null;
  scaledRepsPerRound?: number | null;
  scaledTimeCapSeconds?: number | null;
  scaledRepScheme?: string | null;
  // Imposed composition (both null = free)
  teamMen?: number | null;
  teamWomen?: number | null;
  teamScoreMode?: TeamScoreMode | null;
  relayHandover?: RelayHandover | null;
  // Ascending ladder: reps of the last rung (Feeks climbs to 16), or open to the time cap
  ladderEnd?: number | null;
  /** EMOM in rotation: one line per interval in turn (minute 1 = line 1...), audit 10.4. */
  rotating?: boolean;
}

/** A block of contiguous lines (lot E): its rounds, time window and rest after. */
export interface WodBlock {
  blockIndex: number;
  rounds?: number | null;
  timeCapSeconds?: number | null;
  restAfterSeconds?: number | null;
}

/** A relay group of a team WOD (lot E): sizes add up to the team size. */
export interface WodTeamGroup {
  groupIndex: number;
  size: number;
  men?: number | null;
  women?: number | null;
}

/** Rules of a WOD line (lot E, Aldebaran LineRulesDto). */
export interface LineRules {
  blockIndex?: number | null;
  groupIndex?: number | null;
  // One rep = this distance (17.2 lunges: 5 ft): the score entry turns a distance into reps
  repDistance?: number | null;
  repDistanceUnit?: string | null;
  repsSchemeFemale?: string | null;
  distanceScheme?: string | null;
  // Women's distance when it differs, in the line's distance unit (D242)
  distanceFemale?: number | null;
  repsIncrement?: number | null;
  repsIncrementEveryRounds?: number | null;
  bodyweightRatio?: number | null;
  bodyweightRatioFemale?: number | null;
  unbroken?: boolean;
  maxReps?: boolean;
  cutoffSeconds?: number | null;
  cutoffSecondsFemale?: number | null;
  partnerHoldLine?: number | null;
  scaledRemoved?: boolean;
  scaledOnly?: boolean;
  scaledStandardEn?: string | null;
  scaledStandardFr?: string | null;
  standardEn?: string | null;
  standardFr?: string | null;
  workersAtOnce?: number | null;
  // Athletes holding the line's implement together (Worm, shared bar)
  athletesOnImplement?: number | null;
  performedBy?: PerformedBy | null;
  carriesLoad?: boolean;
}

/** A value of a line per round or relay place (lot E). */
export interface PositionValue {
  position: number;
  field: PositionField;
  value: number;
}

/** LINKABLE: the WODs another WOD may follow (public, the box given by gymId, else one's personal ones). */
export type WodScope = 'ALL' | 'MINE' | 'GYM' | 'PUBLIC' | 'LINKABLE';

export interface WodSummaryResponse {
  id: number;
  title: string;
  // Format (FOR_TIME, AMRAP, EMOM...) and optional category (GIRLS, HERO, OPEN...)
  wodType: string;
  category?: string | null;
  scoreType: string;
  repScheme?: string;
  timeCapSeconds?: number;
  /** Reps of one round of an AMRAP with a fixed round; scores are total reps shown as rounds + reps. */
  repsPerRound?: number;
  authorId?: number;
  gymId?: number;
  isPublic: boolean;
  // Gym competition WOD: its staff logs and verifies the scores
  competition: boolean;
  createdAt: string;
  // Sub-category of the format, and movement names in order (catalogue preview)
  structure?: string | null;
  // --- Team WOD: athletes per team (2 to 6) and how they share the work ---
  teamSize?: number | null;
  teamMode?: TeamMode | null;
  movementNames?: string[];
}

/** Values available to filter the WOD list, computed by Aldebaran with the list's security. */
export interface WodFacets {
  // WOD formats and categories present for the current filters (those two filters are ignored)
  wodTypes: string[];
  categories: string[];
  // Gyms owning readable WODs and authors of readable personal WODs (admin selectors)
  gymIds: number[];
  authorIds: number[];
  // Number of WODs per category (NONE = without category) and in all, for the search and scope
  categoryCounts?: Record<string, number>;
  total?: number;
  // Sub-categories present for the format asked
  structures?: string[];
}

/** Rights of the current user on a WOD, computed by Aldebaran (WodSecurity). */
export interface WodCapabilities {
  canModify: boolean;
  // The WOD has logged scores: edition and deletion are refused
  locked: boolean;
  // Competition WOD judged by the user (SCORE_VERIFY in its gym): log scores for its members, verify scores
  canJudge: boolean;
  // A WOD that follows another (18.2a): whether the user scored the WOD followed (null: it follows none)
  followedScored?: boolean | null;
  // A WOD the user can read that follows this one (18.2a for 18.2), offered after saving
  followingWodId?: number | null;
  // Make the WOD public or private again (platform admin)
  canPublish: boolean;
  // For whoever may edit it: the WOD belongs to a virtual program, which takes no team
  inProgram?: boolean;
}

export interface WodRequest {
  // --- Identification ---
  title: string;
  wodType: string;
  category?: string | null;
  scoreType: string;
  // --- Authorship and Visibility ---
  authorId?: number;
  gymId?: number;
  isPublic: boolean;
  // Competition WOD: gym WOD only, never public (Aldebaran rejects it otherwise)
  competition: boolean;
  // --- Description and Notes (EN / FR, either may be empty) ---
  descriptionEn?: string;
  descriptionFr?: string;
  notesEn?: string;
  notesFr?: string;
  // --- Official tiebreak (EN / FR), only for WODs that define one ---
  tiebreakEn?: string;
  tiebreakFr?: string;
  // --- Structure and Prescription ---
  timeCapSeconds?: number;
  /** Reps of one round of an AMRAP with a fixed round; scores are total reps shown as rounds + reps. */
  repsPerRound?: number;
  emomInterval?: number;
  emomRounds?: number;
  repScheme?: string;
  // --- Structure of the quick editor ---
  // Rounds of a "rounds for time", rest between rounds / intervals and work time of an interval (s)
  rounds?: number | null;
  restSeconds?: number | null;
  workSeconds?: number | null;
  // Ascending ladder (3-6-9...): first rung and step
  ladderStart?: number | null;
  ladderStep?: number | null;
  // Carried load (vest, backpack: rules.carriedLoadType), men's and women's, in carriedLoadUnit
  carriedLoad?: number | null;
  carriedLoadFemale?: number | null;
  carriedLoadUnit?: string | null;
  // --- Sub-category of the format (For Time: ROUNDS, SCHEME, CHIPPER...) ---
  structure?: string | null;
  // --- Team WOD: athletes per team (2 to 6) and how they share the work ---
  teamSize?: number | null;
  teamMode?: TeamMode | null;
  // --- N of an "N RM" test (For Load WOD with one movement), or null ---
  repMax?: number | null;
  // --- WOD model of lot E (D198) ---
  rules?: WodRules;
  blocks?: WodBlock[];
  teamGroups?: WodTeamGroup[];
  movements: WodMovementRequest[];
}

export interface WodResponse {
  // --- Identification ---
  id: number;
  title: string;
  wodType: string;
  category?: string | null;
  scoreType: string;
  // --- Authorship and Visibility ---
  authorId?: number;
  gymId?: number;
  isPublic: boolean;
  competition: boolean;
  // WOD this one was copied from (e.g. a public Open WOD copied for a gym competition)
  sourceWodId?: number | null;
  // False for the WOD of a session block: read and edited through its session
  standalone?: boolean;
  // --- Description and Notes (EN / FR, either may be empty) ---
  descriptionEn?: string;
  descriptionFr?: string;
  notesEn?: string;
  notesFr?: string;
  // --- Official tiebreak (EN / FR), only for WODs that define one ---
  tiebreakEn?: string;
  tiebreakFr?: string;
  // --- Structure and Prescription ---
  timeCapSeconds?: number;
  /** Reps of one round of an AMRAP with a fixed round; scores are total reps shown as rounds + reps. */
  repsPerRound?: number;
  emomInterval?: number;
  emomRounds?: number;
  repScheme?: string;
  // --- Structure of the quick editor ---
  // Rounds of a "rounds for time", rest between rounds / intervals and work time of an interval (s)
  rounds?: number | null;
  restSeconds?: number | null;
  workSeconds?: number | null;
  // Ascending ladder (3-6-9...): first rung and step
  ladderStart?: number | null;
  ladderStep?: number | null;
  // Carried load (vest, backpack: rules.carriedLoadType), men's and women's, in carriedLoadUnit
  carriedLoad?: number | null;
  carriedLoadFemale?: number | null;
  carriedLoadUnit?: string | null;
  // --- Sub-category of the format (For Time: ROUNDS, SCHEME, CHIPPER...) ---
  structure?: string | null;
  // --- Team WOD: athletes per team (2 to 6) and how they share the work ---
  teamSize?: number | null;
  teamMode?: TeamMode | null;
  // N of an "N RM" test, or null
  repMax?: number | null;
  modalities: string[];
  movements: WodMovementResponse[];
  // --- Rights ---
  capabilities?: WodCapabilities;
  // --- WOD model of lot E (D198) ---
  rules?: WodRules;
  blocks?: WodBlock[];
  teamGroups?: WodTeamGroup[];
  // --- Audit ---
  createdAt: string;
  updatedAt: string;
}

/** Copy of a readable WOD into a gym (WOD_WRITE there) or as a personal WOD (gymId null). */
export interface WodCopyRequest {
  gymId: number | null;
  // Competition copy (gym copies only)
  competition: boolean;
}

export interface WodMovementRequest {
  // ---  Identification ---
  movementId: number;
  orderIndex: number;
  // --- Prescription ---
  repsScheme?: string;
  // Men's load, women's load in the same unit
  weight?: number;
  weightFemale?: number;
  weightUnit?: string;
  durationSeconds?: number;
  durationDisplayUnit?: string;
  distance?: number;
  distanceUnit?: string;
  calories?: number;
  caloriesFemale?: number;
  // Box or target height (men's, women's), in heightUnit
  height?: number;
  heightFemale?: number;
  heightUnit?: string;
  // Length of the course (shuttle run: between the two lines, one rep = out and back), in lengthUnit
  length?: number;
  lengthUnit?: string;
  // --- Characteristics ---
  equipment?: string[];
  techniques?: string[];
  // --- Instructions (EN / FR) ---
  notesEn?: string;
  notesFr?: string;
  // --- Prescribed number of sets (strength / skill work) ---
  sets?: number | null;
  // --- Part of the WOD: before the rounds, the rounds, after them (null = MAIN) ---
  segment?: WodSegment | null;
  // --- Group of a weightlifting complex (lines done as one set), or null ---
  complexGroup?: number | null;
  // --- Team WOD: quantity in total (default), by each member, or together ---
  teamSplit?: TeamSplit | null;
  // --- Load as a percentage of the athlete's rmReps RM (base version of the movement) ---
  percentOfRm?: number | null;
  rmReps?: number | null;
  // --- Techniques of one component of a chained line ---
  componentTechniques?: ComponentTechnique[];
  // --- This line in the WOD's official Scaled version, or null (kept RX) ---
  scaled?: WodScaledLineRequest | null;
  // --- Lot E: line rules and values per position ---
  rules?: LineRules;
  positionValues?: PositionValue[];
}

/**
 * A line in the WOD's official Scaled version (lot S, D141): the variant and the quantities in that version, a
 * value left null being the RX one; units of origin, like the RX line.
 */
export interface WodScaledLineRequest {
  movementId: number;
  equipment?: string[];
  techniques?: string[];
  repsScheme?: string | null;
  weight?: number | null;
  weightFemale?: number | null;
  weightUnit?: string | null;
  distance?: number | null;
  distanceUnit?: string | null;
  calories?: number | null;
  caloriesFemale?: number | null;
  height?: number | null;
  heightFemale?: number | null;
  heightUnit?: string | null;
  durationSeconds?: number | null;
}

/** A line in the official Scaled version, every value filled in (the RX one where the version keeps it). */
export interface WodScaledLineResponse {
  movement: MovementSummaryResponse;
  equipment: string[];
  techniques: string[];
  repsScheme?: string | null;
  weight?: number | null;
  weightFemale?: number | null;
  weightUnit?: string | null;
  distance?: number | null;
  distanceUnit?: string | null;
  calories?: number | null;
  caloriesFemale?: number | null;
  height?: number | null;
  heightFemale?: number | null;
  heightUnit?: string | null;
  durationSeconds?: number | null;
  display?: WodMovementDisplay | null;
  equivalents?: LineEquivalents | null;
}

/**
 * A line's load and height in both systems (D149, D155): the prescription in its own unit, and in the other unit
 * the value boxes use (real implement sizes; exact in competitions). Shown as is, never converted by Sirius.
 */
export interface LineEquivalents {
  weightKg?: number | null;
  weightFemaleKg?: number | null;
  weightLb?: number | null;
  weightFemaleLb?: number | null;
  heightCm?: number | null;
  heightFemaleCm?: number | null;
  heightIn?: number | null;
  heightFemaleIn?: number | null;
}

/** A point to check in a WOD being written, never blocking (lot E, audit § 8); the line is numbered from 1. */
export interface WodAdvisory {
  code: 'LINE_NO_QUANTITY' | 'LINE_NO_LOAD' | 'PERCENT_NO_RECORD' | 'SCALED_SAME_AS_RX' | 'PERFORMED_BY_NO_COMPOSITION'
    | 'ROUNDS_IRREGULAR';
  line: number | null;
}

/** The editor's preview: the WOD as Aldebaran reads it and its points to check. */
export interface WodPreviewResponse {
  wod: WodResponse;
  advisories: WodAdvisory[];
  // The public WOD it reads as (A12), null when none
  benchmark?: WodBenchmark | null;
}

/** The public WOD a WOD reads as (A12, D320): « C'est Fran ». */
export interface WodBenchmark {
  id: number;
  title: string;
}

/** Real sizes of the weighted implements and plyo boxes in both systems (D155). */
export interface ImplementSizes {
  kettlebellKg: number[];
  kettlebellLb: number[];
  dumbbellKg: number[];
  dumbbellLb: number[];
  medballKg: number[];
  medballLb: number[];
  boxCm: number[];
  boxIn: number[];
  /** Wall ball targets (8, 9 and 10 ft), audit 2.9. */
  targetCm: number[];
  targetIn: number[];
}

/** A technique of one component of a chained line (Power Clean and Split Jerk: 1 POWER, 2 SPLIT). */
export interface ComponentTechnique {
  componentOrder: number;
  technique: string;
}

/** How a line reads, decided by the catalog (WodMovementDisplay). */
export interface WodMovementDisplay {
  usualNameEn?: string | null;
  usualNameFr?: string | null;
  remainingEquipment: string[];
  remainingTechniques: string[];
  implementCount?: number | null;
  variant: boolean;
  percentBaseKey: string;
}

export interface WodMovementResponse {
  // --- Identification ---
  id: number;
  movement: MovementResponse;
  orderIndex: number;
  // --- Prescription ---
  repsScheme?: string;
  // Men's load, women's load in the same unit
  weight?: number;
  weightFemale?: number;
  weightUnit?: string;
  durationSeconds?: number;
  durationDisplayUnit?: string;
  distance?: number;
  distanceUnit?: string;
  calories?: number;
  caloriesFemale?: number;
  // Box or target height (men's, women's), in heightUnit
  height?: number;
  heightFemale?: number;
  heightUnit?: string;
  // Length of the course (shuttle run: between the two lines, one rep = out and back), in lengthUnit
  length?: number;
  lengthUnit?: string;
  // --- Characteristics ---
  equipment?: string[];
  techniques?: string[];
  // --- Instructions (EN / FR) ---
  notesEn?: string;
  notesFr?: string;
  // --- Prescribed number of sets (strength / skill work) ---
  sets?: number | null;
  // --- Part of the WOD: before the rounds, the rounds, after them (null = MAIN) ---
  segment?: WodSegment | null;
  // --- Group of a weightlifting complex (lines done as one set), or null ---
  complexGroup?: number | null;
  // --- Team WOD: quantity in total (default), by each member, or together ---
  teamSplit?: TeamSplit | null;
  // --- Load as a percentage of the athlete's rmReps RM (base version of the movement) ---
  percentOfRm?: number | null;
  rmReps?: number | null;
  componentTechniques?: ComponentTechnique[];
  display?: WodMovementDisplay | null;
  // --- Load and height in both systems, as boxes load them (D149) ---
  equivalents?: LineEquivalents | null;
  // --- This line in the WOD's official Scaled version, or null (kept RX) ---
  scaled?: WodScaledLineResponse | null;
  // --- Lot E: line rules and values per position ---
  rules?: LineRules;
  positionValues?: PositionValue[];
}

export interface WodReferenceData {
  // --- Wod Formats and Categories ---
  wodTypes: string[];
  // Sub-categories of each format
  structures: Record<string, string[]>;
  categories: string[];
  // --- Score Types ---
  scoreTypes: string[];
  // --- Units ---
  unitGroups: Record<string, string[]>;
  // --- Real sizes of the weighted implements (D155) ---
  implementSizes?: ImplementSizes;
  // --- What makes sense in each format, keyed "FOR_TIME:ROUNDS" (lot E, phase 5 bis) ---
  formatProfiles?: Record<string, FormatProfile>;
  // Whether the user may make a new WOD public
  canPublish: boolean;
}

/** A structure field of a WOD, allowed or required by its format profile. */
export type FormatField = 'ROUNDS' | 'REST' | 'WORK' | 'TIME_CAP' | 'EMOM_INTERVAL' | 'EMOM_ROUNDS' | 'LADDER'
  | 'LADDER_END' | 'REPS_PER_ROUND' | 'REP_MAX' | 'ATTEMPTS' | 'ROTATION';
/** What a line may ask to do. */
export type LineQuantity = 'REPS' | 'MAX' | 'CALORIES' | 'DISTANCE' | 'TIME';
/** How a line may prescribe its load: fixed, % of RM or bodyweight ratio. */
export type LineLoad = 'FIXED' | 'PERCENT' | 'BODYWEIGHT';

/** What makes sense in a WOD format, decided by Aldebaran (FormatProfile): the editor shows only this. */
export interface FormatProfile {
  structure: string;
  wodType: string;
  // Score types allowed, the default first
  scoreTypes: string[];
  requiredFields: FormatField[];
  allowedFields: FormatField[];
  // Where the reps of a line come from: the line, the WOD (scheme, ladder, N RM) or none (max effort)
  lineReps: 'LINE' | 'WOD' | 'NONE';
  quantities: LineQuantity[];
  // Empty: no load on the line (the load of an N RM is its result)
  loads: LineLoad[];
  team: boolean;
  segments: boolean;
  carriedLoad: boolean;
  blocks: boolean;
  cutoff: boolean;
  minLines: number;
  maxLines?: number | null;
}


