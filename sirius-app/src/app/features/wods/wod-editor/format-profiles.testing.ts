import {FormatProfile} from '../../../api/aldebaran/models/wod.model';

/** Profiles as Aldebaran sends them (FormatProfiles), reduced to what the tests need. */
export const PROFILES: Record<string, FormatProfile> = {
  'FOR_LOAD:SETS': {
    structure: 'SETS', wodType: 'FOR_LOAD', scoreTypes: ['WEIGHT', 'LOAD', 'NONE'], requiredFields: [], allowedFields: ['REST'],
    lineReps: 'LINE', quantities: ['REPS', 'MAX', 'TIME', 'DISTANCE'], loads: ['FIXED', 'PERCENT', 'BODYWEIGHT'], team: false,
    segments: false, carriedLoad: false, blocks: false, cutoff: false, minLines: 1, maxLines: null
  },
  'FOR_LOAD:MAX': {
    structure: 'MAX', wodType: 'FOR_LOAD', scoreTypes: ['WEIGHT', 'LOAD'], requiredFields: [],
    allowedFields: ['REP_MAX', 'TIME_CAP', 'ATTEMPTS'], lineReps: 'WOD', quantities: ['REPS'], loads: [], team: true,
    segments: false, carriedLoad: false, blocks: false, cutoff: false, minLines: 1, maxLines: null
  },
  'TABATA:CLASSIC': {
    structure: 'CLASSIC', wodType: 'TABATA', scoreTypes: ['REPS'], requiredFields: [], allowedFields: ['WORK', 'REST', 'EMOM_ROUNDS'],
    lineReps: 'NONE', quantities: ['MAX', 'CALORIES'], loads: ['FIXED', 'PERCENT', 'BODYWEIGHT'], team: true, segments: false,
    carriedLoad: true, blocks: false, cutoff: false, minLines: 1, maxLines: null
  },
  'FOR_TIME:CHIPPER': {
    structure: 'CHIPPER', wodType: 'FOR_TIME', scoreTypes: ['TIME'], requiredFields: [], allowedFields: ['TIME_CAP'],
    lineReps: 'LINE', quantities: ['REPS', 'CALORIES', 'DISTANCE', 'TIME'], loads: ['FIXED', 'PERCENT', 'BODYWEIGHT'], team: true,
    segments: true, carriedLoad: true, blocks: true, cutoff: true, minLines: 1, maxLines: null
  }
};
