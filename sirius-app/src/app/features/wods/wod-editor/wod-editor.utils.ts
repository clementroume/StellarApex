import {ImplementSizes} from '../../../api/aldebaran/models/wod.model';
/** WOD categories (formats v3): the first row of chips. */
export type WodCategory = 'FOR_TIME' | 'AMRAP' | 'EMOM' | 'TABATA' | 'FOR_LOAD' | 'FOR_QUALITY';

export const CATEGORIES: WodCategory[] = ['FOR_TIME', 'AMRAP', 'EMOM', 'TABATA', 'FOR_LOAD', 'FOR_QUALITY'];

/** Sub-categories of each category (second row of chips), the usual one first. */
export const STRUCTURES: Record<WodCategory, string[]> = {
  FOR_TIME: ['ROUNDS', 'SINGLE', 'SCHEME', 'CHIPPER', 'LADDER'],
  AMRAP: ['ROUNDS', 'LADDER', 'MAX_REPS'],
  EMOM: ['EVERY_MINUTE', 'EVERY_X', 'INTERVALS', 'DEATH_BY'],
  TABATA: ['CLASSIC', 'CUSTOM'],
  FOR_LOAD: ['SETS', 'SCHEME', 'MAX', 'COMPLEX'],
  FOR_QUALITY: ['PRACTICE', 'MAX']
};

/** Usual score type of a category / sub-category (changeable apart). */
export function scoreTypeOf(category: WodCategory, structure: string): string {
  switch (category) {
    case 'FOR_TIME':
      return 'TIME';
    case 'AMRAP':
    case 'TABATA':
      return 'REPS';
    case 'EMOM':
      return structure === 'INTERVALS' ? 'REPS' : 'ROUNDS';
    case 'FOR_LOAD':
      return 'WEIGHT';
    default:
      return 'NONE';
  }
}

/** Sub-categories whose movements can be split into buy-in, rounds and cash-out (Murph). */
export function withSegments(category: WodCategory, structure: string): boolean {
  return structure === 'ROUNDS' && (category === 'FOR_TIME' || category === 'AMRAP');
}

/** Sub-categories with a time cap or a duration in minutes (For Load › Max: "build to a 1RM in 12 min"). */
export function timed(category: WodCategory, structure: string): boolean {
  return category === 'FOR_TIME' || (category === 'AMRAP' && structure !== 'MAX_REPS')
    || (category === 'FOR_LOAD' && structure === 'MAX');
}

/** Sub-categories written as sets (5x5, 5-5-3-3-1, a complex) in the sets field. */
export function withSets(category: WodCategory): boolean {
  return category === 'FOR_LOAD' || category === 'FOR_QUALITY';
}

/**
 * The quantity of a movement line: reps (a number, "10/side"), max reps, a distance, calories
 * (men / women) or a time. Stored in the existing fields (`repsScheme`, `distance`, `calories`,
 * `durationSeconds`).
 */
export type Measure = 'REPS' | 'MAX' | 'DISTANCE' | 'CALORIES' | 'TIME';

export const MEASURES: Measure[] = ['REPS', 'MAX', 'DISTANCE', 'CALORIES', 'TIME'];

/** A measure prescribed besides the quantity: load, box or target height. */
export type Extra = 'LOAD' | 'HEIGHT';

export const ALL_EXTRAS: Extra[] = ['LOAD', 'HEIGHT'];

/** Reps of a descending ladder ("21-15-9", "10-9-8-7-6-5-4-3-2-1"), or null when the text is not one. */
export function ladderValues(text: string): number[] | null {
  const trimmed = text.trim();
  if (!/^\d+(\s*-\s*\d+)+$/.test(trimmed)) return null;
  return trimmed.split('-').map(v => Number(v.trim()));
}

/**
 * Sets of a strength or skill piece: "5x5" (5 sets of 5), "5-5-3-3-1" (5 sets, reps per set), or
 * null for free text ("build to a 1RM").
 */
export function parseSets(scheme: string): {sets: number; reps: string} | null {
  const text = scheme.trim();
  const setsByReps = /^(\d+)\s*[x×]\s*(\d+)$/i.exec(text);
  if (setsByReps) return {sets: Number(setsByReps[1]), reps: setsByReps[2]};
  const values = ladderValues(text);
  return values ? {sets: values.length, reps: values.join('-')} : null;
}

/** Reps of a scheme going one way only (21-15-9, 1-3-6-9): a For Time › Schéma; otherwise a pyramid (Ladder). */
export function monotone(values: number[]): boolean {
  const down = values.every((v, i) => i === 0 || v <= values[i - 1]);
  const up = values.every((v, i) => i === 0 || v >= values[i - 1]);
  return down || up;
}

/** Rounds written in a former rep scheme ("5 rounds", "3 Rounds for time"), or null. */
export function roundsOf(scheme: string | null | undefined): number | null {
  const match = /^(\d+)\s*rounds?\b/i.exec(scheme?.trim() ?? '');
  return match ? Number(match[1]) : null;
}

/** An implement that comes in fixed sizes (D155). */
export type Implement = 'KETTLEBELL' | 'DUMBBELL' | 'MEDBALL';

/**
 * The real sizes of an implement in a unit (D155, sent by Aldebaran), or null for a free load (a barbell) or while the
 * sizes are not loaded.
 */
export function loadPresets(implement: Implement | null, kg: boolean, sizes: ImplementSizes | null): number[] | null {
  if (!sizes || !implement) return null;
  switch (implement) {
    case 'KETTLEBELL': return kg ? sizes.kettlebellKg : sizes.kettlebellLb;
    case 'DUMBBELL': return kg ? sizes.dumbbellKg : sizes.dumbbellLb;
    case 'MEDBALL': return kg ? sizes.medballKg : sizes.medballLb;
  }
}

/** The preset values, plus a value already written that is not one of them (kept on edit). */
export function withCurrent(presets: number[], ...current: (number | null | undefined)[]): number[] {
  const extra = current.filter((v): v is number => v != null && !presets.includes(v));
  return [...presets, ...extra].sort((a, b) => a - b);
}
