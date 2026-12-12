import {
  FormatField,
  FormatProfile,
  LineQuantity,
  TeamScoreMode,
  WodMovementRequest,
  WodRequest
} from '../../../api/aldebaran/models/wod.model';
import {Measure} from './wod-editor.utils';

/**
 * Format profiles (lot E, phase 5 bis): Aldebaran decides what makes sense in each format and refuses the rest (400);
 * the editor shows only those fields and sends only them. Profiles come with `WodReferenceData.formatProfiles`.
 */

/** The profile of a format, or null while the reference data loads (the editor then shows everything). */
export function profileOf(profiles: Record<string, FormatProfile> | null | undefined, category: string,
                          structure: string): FormatProfile | null {
  return profiles?.[`${category}:${structure}`] ?? null;
}

/** Whether the format allows a structure field (every field while the profile is unknown). */
export function allows(profile: FormatProfile | null, field: FormatField): boolean {
  return !profile || profile.allowedFields.includes(field);
}

/**
 * Score options of the WOD being written (lot E 6.1, 6.2, 7.1, 7.3, 7.5): the editor offers only those Aldebaran
 * accepts (it refuses the others, 400). The sum of round times and "the longer wins" rank a time; a team score
 * summing the members' loads ranks a load, the sum of the group times a time with relay groups; a relay handing over
 * every round and a time gained every N rounds need rounds, a time gained at the end of a block needs blocks.
 */
export interface ScoreOptions {
  roundTimes: boolean;
  longerWins: boolean;
  attempts: boolean;
  teamScoreModes: TeamScoreMode[];
  everyRound: boolean;
  timeGain: boolean;
  timeGainEveryRounds: boolean;
}

export function scoreOptions(profile: FormatProfile | null, wod: {
  wodType: string; structure: string; scoreType: string; rounds: number | null; blocks: boolean; groups: boolean;
}): ScoreOptions {
  const time = wod.scoreType === 'TIME';
  // A Death by's rounds field is its last minute, never rounds the options act on (D253)
  const rounds = wod.rounds != null && wod.structure !== 'DEATH_BY' || wod.structure === 'ROUNDS';
  const teamScoreModes: TeamScoreMode[] = wod.scoreType === 'WEIGHT' || wod.scoreType === 'LOAD'
    ? ['SUM_OF_MEMBER_BESTS', 'TOTAL_LOAD_LIFTED']
    : time && wod.groups ? ['SUM_OF_GROUP_TIMES'] : [];
  return {
    roundTimes: time && wod.wodType === 'FOR_TIME',
    longerWins: time,
    attempts: allows(profile, 'ATTEMPTS'),
    teamScoreModes,
    everyRound: rounds,
    timeGain: rounds || wod.blocks,
    timeGainEveryRounds: rounds
  };
}

/** The measures a line may use in the format (the editor's measures are the profile's quantities). */
export function measuresOf(profile: FormatProfile | null, all: Measure[]): Measure[] {
  if (!profile) return all;
  return all.filter(m => profile.quantities.includes(m as LineQuantity));
}

/**
 * The request cut to its format: fields of another sub-category, a team, a vest, blocks, buy-in lines, loads or
 * cut-offs the format does not take are dropped, so an old value never travels with a new format (a 1RM left on
 * a 5x5). The score type falls back on the format's default.
 */
export function fitProfile(request: WodRequest, profile: FormatProfile | null): WodRequest {
  if (!profile) return request;
  const has = (field: FormatField) => profile.allowedFields.includes(field);
  const rules = {...(request.rules ?? {})};
  const fitted: WodRequest = {...request, rules};
  if (!has('ROUNDS')) fitted.rounds = null;
  if (!has('REST')) {
    fitted.restSeconds = null;
    rules.restAsNeeded = false;
  }
  if (!has('WORK')) fitted.workSeconds = null;
  if (!has('TIME_CAP')) {
    fitted.timeCapSeconds = undefined;
    rules.timeCapSecondsFemale = null;
  }
  if (!has('EMOM_INTERVAL')) fitted.emomInterval = undefined;
  if (!has('EMOM_ROUNDS')) fitted.emomRounds = undefined;
  if (!has('LADDER')) {
    fitted.ladderStart = null;
    fitted.ladderStep = null;
  }
  if (!has('LADDER_END') || fitted.ladderStart == null) rules.ladderEnd = null;
  if (!has('REPS_PER_ROUND')) {
    fitted.repsPerRound = undefined;
    rules.repsPerRoundFemale = null;
  }
  if (!has('REP_MAX')) fitted.repMax = null;
  if (!has('ATTEMPTS')) rules.attemptsPerLift = null;
  if (!has('ROTATION')) rules.rotating = false;
  if (!profile.team) {
    fitted.teamSize = null;
    fitted.teamMode = null;
    fitted.teamGroups = [];
    Object.assign(rules, {teamMen: null, teamWomen: null, teamScoreMode: null, relayHandover: null});
  }
  if (!profile.carriedLoad) {
    Object.assign(fitted, {carriedLoad: null, carriedLoadFemale: null, carriedLoadUnit: null});
    rules.carriedLoadType = null;
  }
  if (!profile.blocks) fitted.blocks = [];
  if (request.wodType !== 'AMRAP') rules.blocksRepeat = false;
  if (request.wodType !== 'FOR_TIME' && rules.scoreMode === 'SUM_OF_ROUND_TIMES') rules.scoreMode = 'NORMAL';
  const segments = profile.segments;
  const nRm = request.wodType === 'FOR_LOAD' && request.structure === 'MAX';
  fitted.movements = request.movements.map(line => fitLine(line, profile, {
    segments, team: profile.team, blocks: profile.blocks, nRm
  }));
  if (nRm) {
    // One line: an N RM test (WEIGHT); several: a total of maxes (CrossFit Total, LOAD)
    fitted.scoreType = fitted.movements.length > 1 ? 'LOAD' : 'WEIGHT';
    if (fitted.movements.length > 1 || fitted.teamSize != null) fitted.repMax = null;
  } else if (!profile.scoreTypes.includes(fitted.scoreType)) {
    fitted.scoreType = profile.scoreTypes[0];
  }
  return fitted;
}

function fitLine(line: WodMovementRequest, profile: FormatProfile,
                 options: {segments: boolean; team: boolean; blocks: boolean; nRm: boolean}): WodMovementRequest {
  const rules = {...(line.rules ?? {})};
  const fitted: WodMovementRequest = {...line, rules};
  const quantities = profile.quantities;
  if (!options.segments) fitted.segment = 'MAIN';
  if (!options.team) {
    fitted.teamSplit = 'TOTAL';
    rules.groupIndex = null;
  }
  if (!options.blocks) rules.blockIndex = null;
  if (!profile.loads.includes('FIXED')) {
    Object.assign(fitted, {weight: undefined, weightFemale: undefined, weightUnit: undefined});
  }
  if (!profile.loads.includes('PERCENT')) {
    fitted.percentOfRm = null;
    fitted.rmReps = null;
  }
  if (!profile.loads.includes('BODYWEIGHT')) {
    rules.bodyweightRatio = null;
    rules.bodyweightRatioFemale = null;
  }
  if (!profile.cutoff) {
    rules.cutoffSeconds = null;
    rules.cutoffSecondsFemale = null;
  }
  if (!quantities.includes('MAX')) {
    rules.maxReps = false;
    if (/^\s*max\s*$/i.test(fitted.repsScheme ?? '')) fitted.repsScheme = undefined;
  }
  if (!quantities.includes('CALORIES')) {
    fitted.calories = undefined;
    fitted.caloriesFemale = undefined;
  }
  if (!quantities.includes('DISTANCE')) {
    fitted.distance = undefined;
    fitted.distanceUnit = undefined;
  }
  if (!quantities.includes('TIME')) fitted.durationSeconds = undefined;
  if (profile.lineReps === 'NONE' && !/^\s*max\s*$/i.test(fitted.repsScheme ?? '')) fitted.repsScheme = undefined;
  if (options.nRm) fitted.sets = undefined;
  return fitted;
}
