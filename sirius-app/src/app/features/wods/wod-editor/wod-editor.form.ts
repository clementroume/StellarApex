import {FormArray, FormControl, FormGroup, Validators} from '@angular/forms';
import {
  CarriedLoadType,
  LineRules,
  PerformedBy,
  RelayHandover,
  ScoreMode,
  TeamMode,
  TeamScoreMode,
  WodBlock,
  WodMovementResponse,
  WodResponse,
  WodAdvisory,
  WodRules,
  WodTeamGroup
} from '../../../api/aldebaran/models/wod.model';
import {ScoreOptions} from './format-profile';

/** Tabs of the WOD editor (D198 mockup v4), in order. */
export const EDITOR_TABS = ['wod', 'movements', 'team', 'scaled', 'advanced', 'preview'] as const;
export type EditorTab = typeof EDITOR_TABS[number];

/** A point to check before saving, shown at the top of the preview with a red dot on its tab; never blocking. */
export interface EditorWarning {
  tab: EditorTab;
  key: string;
  params?: Record<string, unknown>;
}

const number = (value?: number | null, min = 0) => new FormControl<number | null>(value ?? null, Validators.min(min));
const flag = (value?: boolean | null) => new FormControl<boolean>(!!value, {nonNullable: true});
const text = (value?: string | null, max = 4000) =>
  new FormControl<string>(value ?? '', {nonNullable: true, validators: Validators.maxLength(max)});

// --- Team ---

export type TeamGroupForm = FormGroup<{
  size: FormControl<number | null>;
  men: FormControl<number | null>;
  women: FormControl<number | null>;
}>;

export type TeamForm = FormGroup<{
  enabled: FormControl<boolean>;
  size: FormControl<number>;
  mode: FormControl<TeamMode>;
  scoreMode: FormControl<TeamScoreMode | null>;
  compositionImposed: FormControl<boolean>;
  men: FormControl<number | null>;
  women: FormControl<number | null>;
  relayGroups: FormControl<boolean>;
  relayHandover: FormControl<RelayHandover | null>;
  groups: FormArray<TeamGroupForm>;
}>;

export function teamGroupForm(group?: Partial<WodTeamGroup>): TeamGroupForm {
  return new FormGroup({size: number(group?.size ?? 1, 1), men: number(group?.men), women: number(group?.women)});
}

export function teamForm(wod?: WodResponse | null): TeamForm {
  const r = wod?.rules ?? {};
  const groups = [...(wod?.teamGroups ?? [])].sort((a, b) => a.groupIndex - b.groupIndex);
  return new FormGroup({
    enabled: flag(!!wod?.teamSize),
    size: new FormControl<number>(wod?.teamSize ?? 2, {nonNullable: true}),
    mode: new FormControl<TeamMode>(wod?.teamMode ?? 'YOU_GO_I_GO', {nonNullable: true}),
    scoreMode: new FormControl<TeamScoreMode | null>(r.teamScoreMode ?? null),
    compositionImposed: flag(r.teamMen != null || r.teamWomen != null),
    men: number(r.teamMen),
    women: number(r.teamWomen),
    relayGroups: flag(groups.length > 0),
    relayHandover: new FormControl<RelayHandover | null>(r.relayHandover ?? null),
    groups: new FormArray(groups.map(g => teamGroupForm(g)))
  });
}

// --- Official Scaled format ---

export type ScaledFormatForm = FormGroup<{
  structure: FormControl<string | null>;
  rounds: FormControl<number | null>;
  timeCapMinutes: FormControl<number | null>;
  repScheme: FormControl<string>;
}>;

export function scaledFormatForm(wod?: WodResponse | null): ScaledFormatForm {
  const r = wod?.rules ?? {};
  return new FormGroup({
    structure: new FormControl<string | null>(r.scaledStructure ?? null),
    rounds: number(r.scaledRounds, 1),
    timeCapMinutes: number(r.scaledTimeCapSeconds != null ? r.scaledTimeCapSeconds / 60 : null),
    repScheme: text(r.scaledRepScheme, 100)
  });
}

// --- Advanced functions ---

export type BlockForm = FormGroup<{
  rounds: FormControl<number | null>;
  timeCapMinutes: FormControl<number | null>;
  restAfterSeconds: FormControl<number | null>;
}>;

export type AdvancedForm = FormGroup<{
  blocksOn: FormControl<boolean>;
  blocks: FormArray<BlockForm>;
  blocksRepeat: FormControl<boolean>;
  carriedOn: FormControl<boolean>;
  carriedLoadType: FormControl<CarriedLoadType>;
  carriedLoadOptional: FormControl<boolean>;
  carriedLoadAllLines: FormControl<boolean>;
  partitioned: FormControl<boolean>;
  timeGainOn: FormControl<boolean>;
  timeGainMinutes: FormControl<number | null>;
  timeGainEveryRounds: FormControl<number | null>;
  followsOn: FormControl<boolean>;
  followsWodId: FormControl<number | null>;
  followsTitle: FormControl<string>;
  followsStartOffsetSeconds: FormControl<number | null>;
  followsSharedCap: FormControl<boolean>;
  followsTiebreak: FormControl<boolean>;
  scoreOn: FormControl<boolean>;
  scoreMode: FormControl<ScoreMode>;
  attemptsPerLift: FormControl<number | null>;
  higherIsBetter: FormControl<boolean>;
}>;

export function blockForm(block?: Partial<WodBlock>): BlockForm {
  return new FormGroup({
    rounds: number(block?.rounds, 1),
    timeCapMinutes: number(block?.timeCapSeconds != null ? block.timeCapSeconds / 60 : null),
    restAfterSeconds: number(block?.restAfterSeconds)
  });
}

export function advancedForm(wod?: WodResponse | null): AdvancedForm {
  const r = wod?.rules ?? {};
  const blocks = [...(wod?.blocks ?? [])].sort((a, b) => a.blockIndex - b.blockIndex);
  const carried = wod?.carriedLoad != null || wod?.carriedLoadFemale != null;
  const scoreOn = (r.scoreMode != null && r.scoreMode !== 'NORMAL') || r.attemptsPerLift != null || !!r.higherIsBetter;
  return new FormGroup({
    blocksOn: flag(blocks.length > 0),
    blocks: new FormArray(blocks.map(b => blockForm(b))),
    blocksRepeat: flag(r.blocksRepeat),
    carriedOn: flag(carried),
    carriedLoadType: new FormControl<CarriedLoadType>(r.carriedLoadType ?? 'VEST', {nonNullable: true}),
    carriedLoadOptional: flag(r.carriedLoadOptional),
    carriedLoadAllLines: flag(r.carriedLoadAllLines ?? true),
    partitioned: flag(r.partitioned),
    timeGainOn: flag(r.timeGainSeconds != null),
    timeGainMinutes: number(r.timeGainSeconds != null ? r.timeGainSeconds / 60 : null),
    timeGainEveryRounds: number(r.timeGainEveryRounds, 1),
    followsOn: flag(r.followsWodId != null),
    followsWodId: new FormControl<number | null>(r.followsWodId ?? null),
    followsTitle: text(''),
    followsStartOffsetSeconds: number(r.followsStartOffsetSeconds),
    followsSharedCap: flag(r.followsSharedCap),
    followsTiebreak: flag(r.followsTiebreak),
    scoreOn: flag(scoreOn),
    scoreMode: new FormControl<ScoreMode>(r.scoreMode ?? 'NORMAL', {nonNullable: true}),
    attemptsPerLift: number(r.attemptsPerLift, 1),
    higherIsBetter: flag(r.higherIsBetter)
  });
}

// --- Line rules ---

export type LineRulesForm = FormGroup<{
  blockIndex: FormControl<number | null>;
  groupIndex: FormControl<number | null>;
  repsFemaleOn: FormControl<boolean>;
  repsSchemeFemale: FormControl<string>;
  repDistance: FormControl<number | null>;
  repsIncrement: FormControl<number | null>;
  repsIncrementEveryRounds: FormControl<number | null>;
  bodyweightRatio: FormControl<number | null>;
  bodyweightRatioFemale: FormControl<number | null>;
  cutoffSeconds: FormControl<number | null>;
  cutoffSecondsFemale: FormControl<number | null>;
  unbroken: FormControl<boolean>;
  maxReps: FormControl<boolean>;
  workersAtOnce: FormControl<number | null>;
  athletesOnImplement: FormControl<number | null>;
  /** Partner WOD: order of the Hold line kept while this line is done. */
  partnerHoldLine: FormControl<number | null>;
  performedBy: FormControl<PerformedBy | null>;
  carriesLoad: FormControl<boolean>;
  scaledRemoved: FormControl<boolean>;
  scaledOnly: FormControl<boolean>;
  standardFr: FormControl<string>;
  standardEn: FormControl<string>;
  /** Distance of each round ("200-400-600"), in the line's distance unit (D198). */
  distanceScheme: FormControl<string>;
  /** Women's distance when it differs, in the line's unit (D242). */
  distanceFemale: FormControl<number | null>;
  scaledStandardFr: FormControl<string>;
  scaledStandardEn: FormControl<string>;
  // Rules the editor does not show, kept as they were (rep distance unit...)
  kept: FormControl<LineRules>;
}>;

export function lineRulesForm(line?: WodMovementResponse | null): LineRulesForm {
  const r = line?.rules ?? {};
  return new FormGroup({
    blockIndex: new FormControl<number | null>(r.blockIndex ?? null),
    groupIndex: new FormControl<number | null>(r.groupIndex ?? null),
    repsFemaleOn: flag(!!r.repsSchemeFemale),
    repsSchemeFemale: text(r.repsSchemeFemale, 50),
    repDistance: number(r.repDistance),
    repsIncrement: number(r.repsIncrement, 1),
    repsIncrementEveryRounds: number(r.repsIncrementEveryRounds, 1),
    bodyweightRatio: number(r.bodyweightRatio),
    bodyweightRatioFemale: number(r.bodyweightRatioFemale),
    cutoffSeconds: number(r.cutoffSeconds),
    cutoffSecondsFemale: number(r.cutoffSecondsFemale),
    unbroken: flag(r.unbroken),
    maxReps: flag(r.maxReps),
    workersAtOnce: number(r.workersAtOnce, 1),
    athletesOnImplement: number(r.athletesOnImplement, 2),
    partnerHoldLine: number(r.partnerHoldLine, 1),
    performedBy: new FormControl<PerformedBy | null>(r.performedBy ?? null),
    carriesLoad: flag(r.carriesLoad),
    scaledRemoved: flag(r.scaledRemoved),
    scaledOnly: flag(r.scaledOnly),
    standardFr: text(r.standardFr, 1000),
    standardEn: text(r.standardEn, 1000),
    distanceScheme: text(r.distanceScheme, 100),
    distanceFemale: number(r.distanceFemale),
    scaledStandardFr: text(r.scaledStandardFr, 1000),
    scaledStandardEn: text(r.scaledStandardEn, 1000),
    kept: new FormControl<LineRules>({...r}, {nonNullable: true})
  });
}

const blank = (value: string) => value.trim() || null;

/**
 * The rules of a line as Aldebaran reads them: the kept rules, then what the editor shows. The block and the
 * group only when the WOD has blocks / relay groups; the carried load only when it is not on every line.
 */
export function lineRulesRequest(group: LineRulesForm,
                                 context: {blocks: boolean; groups: boolean; carriedSome: boolean; distanceRounds?: boolean;
                                   distance?: boolean; team?: boolean}):
  LineRules {
  const v = group.getRawValue();
  return {
    ...v.kept,
    blockIndex: context.blocks ? v.blockIndex ?? 1 : null,
    groupIndex: context.groups ? v.groupIndex : null,
    repsSchemeFemale: v.repsFemaleOn ? blank(v.repsSchemeFemale) : null,
    repDistance: v.repDistance,
    repDistanceUnit: v.repDistance != null ? v.kept.repDistanceUnit ?? 'METERS' : null,
    repsIncrement: v.repsIncrement,
    repsIncrementEveryRounds: v.repsIncrement != null ? v.repsIncrementEveryRounds : null,
    bodyweightRatio: v.bodyweightRatio,
    bodyweightRatioFemale: v.bodyweightRatio != null ? v.bodyweightRatioFemale : null,
    cutoffSeconds: v.cutoffSeconds,
    cutoffSecondsFemale: v.cutoffSeconds != null ? v.cutoffSecondsFemale : null,
    unbroken: v.unbroken,
    maxReps: v.maxReps,
    workersAtOnce: v.workersAtOnce,
    athletesOnImplement: context.team ? v.athletesOnImplement : null,
    partnerHoldLine: context.team ? v.partnerHoldLine : null,
    performedBy: v.performedBy,
    carriesLoad: context.carriedSome && v.carriesLoad,
    scaledRemoved: v.scaledRemoved,
    scaledOnly: v.scaledOnly,
    standardFr: blank(v.standardFr),
    standardEn: blank(v.standardEn),
    // A distance per round only on a distance line of a format that repeats rounds (D198)
    distanceScheme: context.distanceRounds ? blank(v.distanceScheme) : null,
    // A women's distance only on a line with a distance (D242)
    distanceFemale: context.distance ? v.distanceFemale : null,
    scaledStandardFr: blank(v.scaledStandardFr),
    scaledStandardEn: blank(v.scaledStandardEn)
  };
}

/**
 * The WOD rules as Aldebaran reads them: the rules the editor does not show kept as they were (rest as needed,
 * bar interval, women's AMRAP round, standards...), then the team, Scaled format and advanced functions.
 */
export function wodRulesRequest(kept: WodRules, team: TeamForm, scaled: ScaledFormatForm, scaledOn: boolean,
                                advanced: AdvancedForm, options: ScoreOptions | null = null): WodRules {
  const t = team.getRawValue();
  const s = scaled.getRawValue();
  const a = advanced.getRawValue();
  // An option the WOD no longer takes (score type, rounds, blocks changed) is not sent
  const offered = (allowed: boolean | undefined) => !options || !!allowed;
  const timeGain = a.timeGainOn && offered(options?.timeGain);
  const minutes = (value: number | null) => value != null && value > 0 ? Math.round(value * 60) : null;
  const composition = t.enabled && t.compositionImposed;
  return {
    ...kept,
    blocksRepeat: a.blocksOn && a.blocksRepeat,
    timeGainSeconds: timeGain ? minutes(a.timeGainMinutes) : null,
    timeGainEveryRounds: timeGain && offered(options?.timeGainEveryRounds) ? a.timeGainEveryRounds : null,
    followsWodId: a.followsOn ? a.followsWodId : null,
    followsStartOffsetSeconds: a.followsOn ? a.followsStartOffsetSeconds : null,
    followsSharedCap: a.followsOn && a.followsSharedCap,
    followsTiebreak: a.followsOn && a.followsTiebreak,
    scoreMode: a.scoreOn && (a.scoreMode !== 'SUM_OF_ROUND_TIMES' || offered(options?.roundTimes)) ? a.scoreMode : 'NORMAL',
    attemptsPerLift: a.scoreOn && offered(options?.attempts) ? a.attemptsPerLift : null,
    higherIsBetter: a.scoreOn && offered(options?.longerWins) && a.higherIsBetter,
    partitioned: a.partitioned,
    carriedLoadType: a.carriedOn ? a.carriedLoadType : null,
    carriedLoadOptional: a.carriedOn && a.carriedLoadOptional,
    carriedLoadAllLines: a.carriedOn ? a.carriedLoadAllLines : true,
    scaledStructure: scaledOn ? s.structure : null,
    scaledRounds: scaledOn ? s.rounds : null,
    scaledTimeCapSeconds: scaledOn ? minutes(s.timeCapMinutes) : null,
    scaledRepScheme: scaledOn ? blank(s.repScheme) : null,
    teamMen: composition ? t.men ?? 0 : null,
    teamWomen: composition ? t.women ?? 0 : null,
    teamScoreMode: t.enabled && t.scoreMode && (!options || options.teamScoreModes.includes(t.scoreMode)) ? t.scoreMode : null,
    relayHandover: t.enabled && t.relayGroups && (t.relayHandover !== 'EVERY_ROUND' || offered(options?.everyRound))
      ? t.relayHandover : null
  };
}

/** Blocks numbered 1..n, or none when the function is off. */
export function blocksRequest(advanced: AdvancedForm): WodBlock[] {
  const a = advanced.getRawValue();
  if (!a.blocksOn) return [];
  return a.blocks.map((b, i) => ({
    blockIndex: i + 1,
    rounds: b.rounds,
    timeCapSeconds: b.timeCapMinutes != null && b.timeCapMinutes > 0 ? Math.round(b.timeCapMinutes * 60) : null,
    restAfterSeconds: b.restAfterSeconds
  }));
}

/** Relay groups numbered 1..n, or none. */
export function teamGroupsRequest(team: TeamForm): WodTeamGroup[] {
  const t = team.getRawValue();
  if (!t.enabled || !t.relayGroups) return [];
  return t.groups.map((g, i) => ({groupIndex: i + 1, size: g.size ?? 1, men: g.men, women: g.women}));
}

/**
 * Points to check (never blocking, Aldebaran refuses what is invalid): a line without movement, a block or a
 * relay group without line, group sizes or sexes that do not match the team, a missing linked WOD or carried load.
 */
export function editorWarnings(input: {
  lines: {movementId: number | null; blockIndex: number | null; groupIndex: number | null}[];
  unreadable: boolean[];
  team: TeamForm;
  advanced: AdvancedForm;
  carriedLoad: number | null;
  carriedLoadFemale: number | null;
}): EditorWarning[] {
  const warnings: EditorWarning[] = [];
  const {lines, team, advanced} = input;
  const missing = lines.filter(l => l.movementId == null).length;
  if (missing) warnings.push({tab: 'movements', key: 'WOD.EDITOR.WARNINGS.NO_MOVEMENT', params: {count: missing}});
  input.unreadable.forEach((unreadable, i) => {
    if (unreadable) warnings.push({tab: 'movements', key: 'WOD.EDITOR.WARNINGS.UNREADABLE', params: {line: i + 1}});
  });
  const t = team.getRawValue();
  if (t.enabled && t.relayGroups) {
    const total = t.groups.reduce((sum, g) => sum + (g.size ?? 0), 0);
    if (total !== t.size) warnings.push({tab: 'team', key: 'WOD.EDITOR.WARNINGS.GROUP_SIZES', params: {total, size: t.size}});
    const men = t.groups.reduce((sum, g) => sum + (g.men ?? 0), 0);
    const women = t.groups.reduce((sum, g) => sum + (g.women ?? 0), 0);
    if (t.compositionImposed && (men > (t.men ?? 0) || women > (t.women ?? 0))) {
      warnings.push({tab: 'team', key: 'WOD.EDITOR.WARNINGS.GROUP_SEXES'});
    }
    t.groups.forEach((_, i) => {
      if (!lines.some(l => l.groupIndex === i + 1)) warnings.push({tab: 'team', key: 'WOD.EDITOR.WARNINGS.EMPTY_GROUP', params: {index: i + 1}});
    });
  }
  if (t.enabled && t.compositionImposed && (t.men ?? 0) + (t.women ?? 0) !== t.size) {
    warnings.push({tab: 'team', key: 'WOD.EDITOR.WARNINGS.COMPOSITION', params: {size: t.size}});
  }
  const a = advanced.getRawValue();
  if (a.blocksOn) {
    a.blocks.forEach((_, i) => {
      if (!lines.some(l => (l.blockIndex ?? 1) === i + 1)) warnings.push({tab: 'advanced', key: 'WOD.EDITOR.WARNINGS.EMPTY_BLOCK', params: {index: i + 1}});
    });
  }
  if (a.followsOn && a.followsWodId == null) warnings.push({tab: 'advanced', key: 'WOD.EDITOR.WARNINGS.NO_LINKED_WOD'});
  if (a.carriedOn && input.carriedLoad == null && input.carriedLoadFemale == null) {
    warnings.push({tab: 'advanced', key: 'WOD.EDITOR.WARNINGS.NO_CARRIED_LOAD'});
  }
  return warnings;
}

/** An advisory of Aldebaran's preview as a point to check, on the tab where it is fixed. */
export function advisoryWarning(advisory: WodAdvisory): EditorWarning {
  const tab: EditorTab = advisory.code === 'SCALED_SAME_AS_RX' ? 'scaled' : 'movements';
  return {tab, key: `WOD.EDITOR.WARNINGS.ADVISORIES.${advisory.code}`, params: {line: advisory.line}};
}
