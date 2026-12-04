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

/** The identity techniques of the usual name: fixed on the line. */
export function lockedTechniques(facts: LineFacts): string[] {
  return (facts.usual?.techniques ?? [])
    .filter(t => !t.includes(':'))
    .filter(t => IDENTITY_TYPES.includes(techniqueType(facts.reference, t) ?? ''));
}

/** Whether the name is a bodyweight one with a load-position movement (Air Squat): no implement to pick. */
function bodyweightName(facts: LineFacts): boolean {
  const usual = facts.usual;
  if (!usual || !facts.detail.impliedRequiresPosition) return false;
  const hasLoad = (usual.equipment ?? []).some(e => isLoad(facts.reference, e));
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
  const loads = (detail.equipment ?? []).filter(e => isLoad(reference, e));
  const implied = detail.impliedEquipment;
  if (implied && isLoad(reference, implied) && !loads.includes(implied)) loads.unshift(implied);
  const needs = techniques.map(t => reference?.techniqueLoads?.[t]).filter((l): l is string[] => !!l);
  return loads.filter(e => needs.every(l => l.includes(e)));
}

/** The implement picked with the name: the implied one when it fits, the name's, else a usual one. */
export function defaultImplement(facts: LineFacts, choices: string[]): string | null {
  if (choices.length === 0) return null;
  const named = (facts.usual?.equipment ?? []).find(e => choices.includes(e));
  if (named) return named;
  const implied = facts.detail.impliedEquipment;
  if (implied && choices.includes(implied)) return implied;
  return PREFERRED_IMPLEMENTS.find(e => choices.includes(e)) ?? choices[0];
}

/** The implement of a line: its written load, else the implied one when it applies. */
export function implementOfLine(facts: LineFacts, equipment: string[], techniques: string[]): string | null {
  const written = equipment.find(e => isLoad(facts.reference, e));
  if (written) return written;
  const implied = facts.detail.impliedEquipment;
  if (!implied || !isLoad(facts.reference, implied)) return null;
  const position = techniques.some(t => techniqueType(facts.reference, t) === 'LOAD_POSITION');
  return !facts.detail.impliedRequiresPosition || position ? implied : null;
}

/** Other equipment a line may add (a box, a bench, an abmat...): never a load. */
export function gearChoices(facts: LineFacts): string[] {
  return (facts.detail.equipment ?? []).filter(e => !isLoad(facts.reference, e)).sort();
}

/**
 * Refinements a line may add: the movement's techniques without the identity types (another name in the list)
 * and without those needing a load the line does not hold (Double with a barbell, Goblet without a bell).
 */
export function techniqueChoices(facts: LineFacts, implement: string | null): string[] {
  const loads = facts.reference?.techniqueLoads ?? {};
  return (facts.detail.techniques ?? [])
    .filter(t => !IDENTITY_TYPES.includes(techniqueType(facts.reference, t) ?? ''))
    .filter(t => !loads[t] || (implement != null && loads[t].includes(implement)))
    .sort();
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
