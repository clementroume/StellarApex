import {MovementReferenceData, MovementResponse, UsualName} from '../../../api/aldebaran/models/movement.model';
import {Measure} from './wod-editor.utils';

/**
 * A WOD line guided by its movement (lot E, phase 5 ter). The usual name picked fixes the identity of the line
 * (Back Squat stays a back squat: another name is picked in the list); the line then offers only what fits it:
 * one implement among those its load position takes, the refinements (pause, tempo, box...), the quantities,
 * load and height of the movement's prescription sheet. Every rule comes from Aldebaran (reference data and
 * movement sheet); Aldebaran checks the line again on save.
 */

/** Technique types that make the identity of a usual name: changing them is picking another name. */
export const IDENTITY_TYPES = ['LOAD_POSITION', 'RECEPTION', 'AMPLITUDE', 'ROTATIONS'];

/** Implements picked first when the movement implies none that fits. */
const PREFERRED_IMPLEMENTS = ['KETTLEBELL', 'DUMBBELL', 'BARBELL', 'SANDBAG', 'MEDICINE_BALL'];

/** What the editor knows of a line's movement: its sheet, the usual name it reads under, the rules. */
export interface LineFacts {
  detail: MovementResponse;
  usual: Pick<UsualName, 'techniques' | 'equipment' | 'quantities'> | null;
  reference: MovementReferenceData | null;
}

/** The type of a technique (LOAD_POSITION...), from the reference data. */
export function techniqueType(reference: MovementReferenceData | null, technique: string): string | null {
  const groups = reference?.techniqueGroups ?? {};
  return Object.keys(groups).find(type => groups[type].includes(technique)) ?? null;
}

/** Whether an equipment holds the load of a line (barbell, dumbbell...) rather than a box or a machine. */
export function isLoad(reference: MovementReferenceData | null, equipment: string): boolean {
  return reference?.equipmentSlots?.[equipment] === 'LOAD';
}

/**
 * Whether an equipment holds the load of this line's movement: a load that is not an obstacle (a burpee's bar or
 * dumbbell is jumped over, lot E 5 quinquies; families from Aldebaran's `obstacleCategories`).
 */
export function holdsLoad(facts: LineFacts, equipment: string): boolean {
  // A burpee lifting its own implement (Burpee Deadlift) loads it (D253)
  const implied = facts.detail.impliedEquipment;
  const obstacle = (facts.reference?.obstacleCategories ?? []).includes(facts.detail.category ?? '')
    && !(implied && isLoad(facts.reference, implied));
  return !obstacle && isLoad(facts.reference, equipment);
}

/** The identity techniques of the usual name: fixed on the line. */
export function lockedTechniques(facts: LineFacts): string[] {
  return (facts.usual?.techniques ?? [])
    .filter(t => !t.includes(':'))
    .filter(t => IDENTITY_TYPES.includes(techniqueType(facts.reference, t) ?? ''));
}

/** Whether the name is a bodyweight one with a load-position movement (Air Squat): no implement to pick. */
export function bodyweightName(facts: LineFacts): boolean {
  const usual = facts.usual;
  if (!usual || !facts.detail.impliedRequiresPosition) return false;
  const hasLoad = (usual.equipment ?? []).some(e => holdsLoad(facts, e));
  const hasPosition = (usual.techniques ?? []).some(t => techniqueType(facts.reference, t) === 'LOAD_POSITION');
  return !hasLoad && !hasPosition;
}

/**
 * The implements a line may hold: the movement's loads that every picked technique takes (Goblet: kettlebell or
 * dumbbell; Back Rack: barbell or sandbag). Empty for a bodyweight name.
 */
export function implementChoices(facts: LineFacts, techniques: string[]): string[] {
  if (bodyweightName(facts)) return [];
  const {detail, reference} = facts;
  const loads = (detail.equipment ?? []).filter(e => holdsLoad(facts, e));
  const implied = detail.impliedEquipment;
  if (implied && holdsLoad(facts, implied) && !loads.includes(implied)) loads.unshift(implied);
  const needs = techniques.map(t => reference?.techniqueLoads?.[t]).filter((l): l is string[] => !!l);
  return loads.filter(e => needs.every(l => l.includes(e)));
}

/**
 * Whether the line may hold no implement (lot E, 5 quater): the movement implies no load and the name fixes no
 * technique needing one (Burpee, Walking Lunge, Box Step-up are bodyweight unless a load is picked).
 */
export function implementOptional(facts: LineFacts): boolean {
  const implied = facts.detail.impliedEquipment;
  if ((implied && holdsLoad(facts, implied)) || facts.detail.category === 'CARRY') return false;
  const loads = facts.reference?.techniqueLoads ?? {};
  return !(facts.usual?.techniques ?? []).some(t => loads[t]);
}

/** The implement picked with the name: the implied one when it fits, the name's, else a usual one; none when optional. */
export function defaultImplement(facts: LineFacts, choices: string[]): string | null {
  if (choices.length === 0) return null;
  const named = (facts.usual?.equipment ?? []).find(e => choices.includes(e));
  if (named) return named;
  if (implementOptional(facts)) return null;
  const implied = facts.detail.impliedEquipment;
  if (implied && choices.includes(implied)) return implied;
  return PREFERRED_IMPLEMENTS.find(e => choices.includes(e)) ?? choices[0];
}

/** The implement of a line: its written load, else the implied one when it applies. */
export function implementOfLine(facts: LineFacts, equipment: string[], techniques: string[]): string | null {
  const written = equipment.find(e => holdsLoad(facts, e));
  if (written) return written;
  const implied = facts.detail.impliedEquipment;
  if (!implied || !holdsLoad(facts, implied)) return null;
  const position = techniques.some(t => techniqueType(facts.reference, t) === 'LOAD_POSITION');
  return !facts.detail.impliedRequiresPosition || position ? implied : null;
}

/** Whether a technique and an equipment go together (no hand release on rings, no shuttle on a treadmill). */
function compatible(facts: LineFacts, technique: string, equipment: string): boolean {
  return !(facts.reference?.techniqueExcludedEquipment?.[technique] ?? []).includes(equipment);
}

/** Other equipment a line may add (a box, a bench, an abmat...): never a load, never one a picked technique excludes. */
export function gearChoices(facts: LineFacts, techniques: string[] = []): string[] {
  return (facts.detail.equipment ?? [])
    .filter(e => !holdsLoad(facts, e))
    .filter(e => techniques.every(t => compatible(facts, t, e)))
    .sort();
}

/** Whether a technique fits the line's implement (lot E, 5 ter / 5 quater), the line's name aside. */
export function fitsImplement(facts: LineFacts, technique: string, implement: string | null): boolean {
  if ((facts.usual?.techniques ?? []).includes(technique)) return true;
  const loads = facts.reference?.techniqueLoads?.[technique];
  if (loads && (implement == null || !loads.includes(implement))) return false;
  // One arm or alternating with bells only, weighted (vest, ruck) never with an implement
  const limit = facts.reference?.techniqueLoadLimits?.[technique];
  if (!limit) return true;
  // One arm on a movement that takes a load needs the implement (no one-arm bodyweight lunge)
  if (implement == null) return limit.length === 0 || !takesLoadImplement(facts);
  return limit.includes(implement);
}

/** Whether the movement may hold a load implement (allowed or implied). */
function takesLoadImplement(facts: LineFacts): boolean {
  const implied = facts.detail.impliedEquipment;
  return (!!implied && holdsLoad(facts, implied)) || (facts.detail.equipment ?? []).some(e => holdsLoad(facts, e));
}

/**
 * Refinements a line may add: the movement's techniques without the identity types its name fixes (another name
 * in the list; a name that fixes none, such as Lunge, lets the line pick one, a bodyweight name never takes a load
 * position) and without those the line's implement does not fit (Double with a barbell, One Arm with a sandbag).
 */
export function techniqueChoices(facts: LineFacts, implement: string | null, equipment: string[] = []): string[] {
  const fixed = new Set(lockedTechniques(facts).map(t => techniqueType(facts.reference, t)));
  if (bodyweightName(facts)) fixed.add('LOAD_POSITION');
  return (facts.detail.techniques ?? [])
    .filter(t => !fixed.has(techniqueType(facts.reference, t)))
    .filter(t => fitsImplement(facts, t, implement))
    .filter(t => equipment.every(e => compatible(facts, t, e)))
    .sort();
}

/**
 * Whether the line must keep an apparatus of this slot (Muscle-up: rings or bar): unpicking the only one would
 * leave a line Aldebaran refuses, so picking another one replaces it.
 */
export function requiresEquipment(facts: LineFacts): boolean {
  return (facts.detail.requiredRules ?? []).includes('EQUIPMENT');
}

/**
 * Quantities of a line: the format's measures the movement takes, in the movement's order (the usual one
 * first); "max" whenever the format has it. The format's measures when none fits (Aldebaran says why).
 */
export function lineMeasures(formatMeasures: Measure[], facts: LineFacts | null): Measure[] {
  if (!facts) return formatMeasures;
  const own = facts.usual?.quantities?.length ? facts.usual.quantities : facts.detail.quantities ?? ['REPS', 'TIME'];
  const ordered: Measure[] = [...own];
  if (formatMeasures.includes('MAX')) ordered.splice(own[0] === 'REPS' ? 1 : ordered.length, 0, 'MAX');
  const fit = ordered.filter(m => formatMeasures.includes(m));
  return fit.length > 0 ? fit : formatMeasures;
}

/** Whether a line may carry a load (Aldebaran's `loadable`). */
export function takesLoad(facts: LineFacts | null): boolean {
  return facts?.detail.loadable ?? true;
}

/**
 * Whether the line may prescribe a height (lot E, 5 quinquies): the movement has a height kind and the line holds what
 * it needs (a box written or implied for BOX, the DEFICIT or TO_PLATFORM technique; Aldebaran's `heightConditions`).
 */
export function heightApplies(facts: LineFacts, equipment: string[], techniques: string[]): boolean {
  const kind = facts.detail.heightKind;
  if (!kind) return false;
  const condition = facts.reference?.heightConditions?.[kind];
  if (!condition) return true;
  return equipment.includes(condition) || techniques.includes(condition) || facts.detail.impliedEquipment === condition;
}
