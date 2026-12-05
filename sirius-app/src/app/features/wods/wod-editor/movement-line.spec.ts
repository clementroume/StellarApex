import {MovementReferenceData, MovementResponse} from '../../../api/aldebaran/models/movement.model';
import {
  defaultImplement,
  gearChoices,
  implementChoices,
  implementOfLine,
  implementOptional,
  LineFacts,
  lineMeasures,
  lockedTechniques,
  requiresEquipment,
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
  },
  techniqueLoadLimits: {ONE_ARM: ['DUMBBELL', 'KETTLEBELL'], WEIGHTED: []}
};

const SQUAT = {
  id: 1, name: 'Squat', category: 'SQUAT', equipment: ['BARBELL', 'DUMBBELL', 'KETTLEBELL', 'SANDBAG', 'BOX'],
  techniques: ['BACK_RACK', 'FRONT_RACK', 'GOBLET', 'OVERHEAD', 'PAUSED', 'TEMPO', 'BOX', 'DOUBLE', 'ONE_ARM', 'WEIGHTED'],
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
    expect(techniqueChoices(back, 'DUMBBELL')).toEqual(['BOX', 'DOUBLE', 'ONE_ARM', 'PAUSED', 'TEMPO']);
  });

  it('should keep one arm for bells and weighted for bodyweight lines (lot E, 5 quater)', () => {
    const air = facts({techniques: [], equipment: []});
    // A bodyweight name: no load position, a vest is fine, one arm needs an implement
    expect(techniqueChoices(air, null)).toEqual(['BOX', 'PAUSED', 'TEMPO', 'WEIGHTED']);
    // A name fixing a combination keeps it (Tama's single-arm barbell carry)
    const named = facts({techniques: ['BACK_RACK', 'ONE_ARM'], equipment: ['BARBELL']});
    expect(techniqueChoices(named, 'BARBELL')).toContain('ONE_ARM');
  });

  it('should let a name without a load position pick one (Lunge), never a bodyweight name', () => {
    const lunge = facts({techniques: [], equipment: ['DUMBBELL']}, {...SQUAT, impliedEquipment: null,
      impliedRequiresPosition: false} as unknown as MovementResponse);
    expect(techniqueChoices(lunge, 'DUMBBELL')).toEqual(expect.arrayContaining(['FRONT_RACK', 'GOBLET', 'OVERHEAD']));
    expect(techniqueChoices(lunge, 'DUMBBELL')).not.toContain('BACK_RACK');
  });

  it('should leave a bodyweight movement without an implement until one is picked (Walking Lunge)', () => {
    const lungeDetail = {...SQUAT, category: 'LUNGES', impliedEquipment: null, impliedRequiresPosition: false} as unknown as MovementResponse;
    const walking = facts({techniques: [], equipment: []}, lungeDetail);
    expect(implementOptional(walking)).toBe(true);
    expect(defaultImplement(walking, ['DUMBBELL', 'KETTLEBELL'])).toBeNull();
    // A thruster implies its barbell; a goblet name needs a bell
    expect(implementOptional(facts({techniques: [], equipment: []}))).toBe(false);
    expect(implementOptional(facts({techniques: ['GOBLET'], equipment: []}, lungeDetail))).toBe(false);
  });

  it('should not pair a technique with the equipment it excludes (hand release on rings)', () => {
    const pushUp = {...SQUAT, equipment: ['RINGS', 'BOX'], techniques: ['HAND_RELEASE', 'PAUSED'], impliedEquipment: null,
      impliedRequiresPosition: false} as unknown as MovementResponse;
    const f = {...facts({techniques: [], equipment: []}, pushUp),
      reference: {...REFERENCE, techniqueExcludedEquipment: {HAND_RELEASE: ['RINGS']}}};
    expect(techniqueChoices(f, null, ['RINGS'])).toEqual(['PAUSED']);
    expect(gearChoices(f, ['HAND_RELEASE'])).toEqual(['BOX']);
  });

  it('should keep an apparatus when the movement requires one (Muscle-up)', () => {
    expect(requiresEquipment(facts(null, {...SQUAT, requiredRules: ['EQUIPMENT']} as unknown as MovementResponse))).toBe(true);
    expect(requiresEquipment(facts(null))).toBe(false);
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
