import {MovementReferenceData, MovementResponse} from '../../../api/aldebaran/models/movement.model';
import {
  defaultImplement,
  gearChoices,
  implementChoices,
  implementOfLine,
  LineFacts,
  lineMeasures,
  lockedTechniques,
  techniqueChoices
} from './movement-line';

const REFERENCE: MovementReferenceData = {
  categoryGroups: {},
  equipmentGroups: {},
  techniqueGroups: {
    LOAD_POSITION: ['BACK_RACK', 'FRONT_RACK', 'GOBLET', 'OVERHEAD'],
    STYLE: ['PAUSED', 'TEMPO'],
    STARTING_POSITION: ['BOX'],
    LATERALITY: ['DOUBLE', 'ONE_ARM']
  },
  exclusiveTechniqueSets: [],
  equipmentSlots: {BARBELL: 'LOAD', DUMBBELL: 'LOAD', KETTLEBELL: 'LOAD', SANDBAG: 'LOAD', BOX: 'APPARATUS', ABMAT: 'ACCESSORY'},
  techniqueLoads: {
    BACK_RACK: ['BARBELL', 'SANDBAG'],
    FRONT_RACK: ['BARBELL', 'DUMBBELL', 'KETTLEBELL', 'SANDBAG'],
    GOBLET: ['KETTLEBELL', 'DUMBBELL'],
    DOUBLE: ['DUMBBELL', 'KETTLEBELL']
  }
};

const SQUAT = {
  id: 1, name: 'Squat', category: 'SQUAT', equipment: ['BARBELL', 'DUMBBELL', 'KETTLEBELL', 'SANDBAG', 'BOX'],
  techniques: ['BACK_RACK', 'FRONT_RACK', 'GOBLET', 'OVERHEAD', 'PAUSED', 'TEMPO', 'BOX', 'DOUBLE'],
  impliedEquipment: 'BARBELL', impliedRequiresPosition: true, quantities: ['REPS', 'TIME'], loadable: true
} as unknown as MovementResponse;

function facts(usual: LineFacts['usual'], detail: MovementResponse = SQUAT): LineFacts {
  return {detail, usual, reference: REFERENCE};
}

describe('movement-line (lot E, 5 ter)', () => {
  it('should fix the identity of a usual name: a back squat stays a back squat', () => {
    const back = facts({techniques: ['BACK_RACK'], equipment: ['BARBELL']});
    expect(lockedTechniques(back)).toEqual(['BACK_RACK']);
    // Front Rack and Goblet are other names, picked in the list; Double needs dumbbells
    expect(techniqueChoices(back, 'BARBELL')).toEqual(['BOX', 'PAUSED', 'TEMPO']);
    expect(techniqueChoices(back, 'DUMBBELL')).toEqual(['BOX', 'DOUBLE', 'PAUSED', 'TEMPO']);
  });

  it('should offer one implement among those the load position takes, the implied one first', () => {
    const back = facts({techniques: ['BACK_RACK'], equipment: ['BARBELL']});
    expect(implementChoices(back, ['BACK_RACK'])).toEqual(['BARBELL', 'SANDBAG']);
    expect(defaultImplement(back, ['BARBELL', 'SANDBAG'])).toBe('BARBELL');

    const goblet = facts({techniques: ['GOBLET'], equipment: []});
    const choices = implementChoices(goblet, ['GOBLET']);
    expect(choices).toEqual(['DUMBBELL', 'KETTLEBELL']);
    expect(defaultImplement(goblet, choices)).toBe('KETTLEBELL');

    // Air Squat: a bodyweight name, no implement
    expect(implementChoices(facts({techniques: [], equipment: []}), [])).toEqual([]);
  });

  it('should read the implement of a line, the implied one only with its load position', () => {
    const back = facts({techniques: ['BACK_RACK'], equipment: ['BARBELL']});
    expect(implementOfLine(back, [], ['BACK_RACK'])).toBe('BARBELL');
    expect(implementOfLine(back, ['SANDBAG'], ['BACK_RACK'])).toBe('SANDBAG');
    expect(implementOfLine(back, [], [])).toBeNull();
  });

  it('should offer the apparatus and accessories apart from the implement', () => {
    expect(gearChoices(facts(null))).toEqual(['BOX']);
  });

  it('should cross the format measures with the movement sheet', () => {
    const row = facts(null, {...SQUAT, quantities: ['CALORIES', 'DISTANCE', 'TIME']} as MovementResponse);
    expect(lineMeasures(['REPS', 'MAX', 'DISTANCE', 'CALORIES', 'TIME'], row)).toEqual(['CALORIES', 'DISTANCE', 'TIME', 'MAX']);
    expect(lineMeasures(['REPS', 'MAX', 'DISTANCE', 'CALORIES', 'TIME'], facts(null))).toEqual(['REPS', 'MAX', 'TIME']);
    // A usual name gives its own order (Hollow Rock: reps first)
    expect(lineMeasures(['REPS', 'TIME'], facts({techniques: [], equipment: [], quantities: ['TIME', 'REPS']}))).toEqual(['TIME', 'REPS']);
    // Nothing fits (a distance movement in a strength piece): the format's, Aldebaran says why
    expect(lineMeasures(['REPS'], row)).toEqual(['REPS']);
  });
});
