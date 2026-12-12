import {WodRequest} from '../../../api/aldebaran/models/wod.model';
import {PROFILES} from './format-profiles.testing';
import {fitProfile, measuresOf, profileOf, scoreOptions} from './format-profile';
import {MEASURES} from './wod-editor.utils';

const request = (patch: Partial<WodRequest>): WodRequest => ({
  title: 'T', wodType: 'FOR_LOAD', structure: 'SETS', scoreType: 'WEIGHT', isPublic: false, competition: false,
  movements: [{movementId: 1, orderIndex: 1, repsScheme: '5', sets: 5, weight: 100, percentOfRm: null}], ...patch
} as WodRequest);

describe('format profiles', () => {
  it('should find the profile of a format, and every measure while profiles load', () => {
    expect(profileOf(PROFILES, 'TABATA', 'CLASSIC')?.lineReps).toBe('NONE');
    expect(profileOf(null, 'TABATA', 'CLASSIC')).toBeNull();
    expect(measuresOf(PROFILES['TABATA:CLASSIC'], MEASURES)).toEqual(['MAX', 'CALORIES']);
    expect(measuresOf(null, MEASURES)).toEqual(MEASURES);
  });

  it('should drop what the format does not take: an old repMax, a vest, a team, rounds of another format', () => {
    const fitted = fitProfile(request({repMax: 1, rounds: 5, carriedLoad: 9, teamSize: 2, teamMode: 'SPLIT', timeCapSeconds: 600,
      rules: {ladderEnd: 10, carriedLoadType: 'VEST', teamMen: 1}}), PROFILES['FOR_LOAD:SETS']);
    expect(fitted).toMatchObject({repMax: null, rounds: null, carriedLoad: null, teamSize: null, teamMode: null,
      timeCapSeconds: undefined, scoreType: 'WEIGHT'});
    expect(fitted.rules).toMatchObject({ladderEnd: null, carriedLoadType: null, teamMen: null});
  });

  it('should write an N RM without load nor sets, a total of maxes as LOAD (CrossFit Total)', () => {
    const test = fitProfile(request({structure: 'MAX', repMax: 5,
      movements: [{movementId: 1, orderIndex: 1, repsScheme: '5', sets: 1, weight: 60, percentOfRm: 80}]}), PROFILES['FOR_LOAD:MAX']);
    expect(test).toMatchObject({scoreType: 'WEIGHT', repMax: 5});
    expect(test.movements[0]).toMatchObject({repsScheme: '5', sets: undefined, weight: undefined, percentOfRm: null});

    const total = fitProfile(request({structure: 'MAX', repMax: 1, movements: [1, 2, 3].map(i =>
      ({movementId: i, orderIndex: i, repsScheme: '1'}))}), PROFILES['FOR_LOAD:MAX']);
    expect(total).toMatchObject({scoreType: 'LOAD', repMax: null});
  });

  it('should keep a Tabata line a max, and buy-in lines only where the format takes them', () => {
    const tabata = fitProfile(request({wodType: 'TABATA', structure: 'CLASSIC', scoreType: 'TIME',
      movements: [{movementId: 1, orderIndex: 1, repsScheme: '20', distance: 400}]}), PROFILES['TABATA:CLASSIC']);
    expect(tabata.scoreType).toBe('REPS');
    expect(tabata.movements[0]).toMatchObject({repsScheme: undefined, distance: undefined});

    const lines = [{movementId: 1, orderIndex: 1, distance: 1600, segment: 'BUY_IN' as const}, {movementId: 2, orderIndex: 2, repsScheme: '100'}];
    const chipper = fitProfile(request({wodType: 'FOR_TIME', structure: 'CHIPPER', scoreType: 'TIME', movements: lines}),
      PROFILES['FOR_TIME:CHIPPER']);
    expect(chipper.movements[0].segment).toBe('BUY_IN');
    const sets = fitProfile(request({wodType: 'FOR_LOAD', structure: 'SETS', scoreType: 'WEIGHT', movements: lines}),
      PROFILES['FOR_LOAD:SETS']);
    expect(sets.movements[0].segment).toBe('MAIN');
  });

  it('should offer only the score options the WOD takes (lot E 6.1-7.5)', () => {
    const base = {wodType: 'FOR_TIME', structure: 'CHIPPER', scoreType: 'TIME', rounds: null, blocks: false, groups: false};
    const chipper = scoreOptions(PROFILES['FOR_TIME:CHIPPER'], base);
    expect(chipper).toMatchObject({roundTimes: true, longerWins: true, attempts: false, teamScoreModes: [],
      everyRound: false, timeGain: false, timeGainEveryRounds: false});

    const relay = scoreOptions(PROFILES['FOR_TIME:ROUNDS'], {...base, structure: 'ROUNDS', groups: true});
    expect(relay).toMatchObject({teamScoreModes: ['SUM_OF_GROUP_TIMES'], everyRound: true, timeGain: true});

    const amrap = scoreOptions(PROFILES['AMRAP:ROUNDS'], {...base, wodType: 'AMRAP', structure: 'ROUNDS', scoreType: 'REPS'});
    expect(amrap).toMatchObject({roundTimes: false, longerWins: false, teamScoreModes: []});

    const max = scoreOptions(PROFILES['FOR_LOAD:MAX'], {...base, wodType: 'FOR_LOAD', structure: 'MAX', scoreType: 'WEIGHT'});
    expect(max).toMatchObject({attempts: true, teamScoreModes: ['SUM_OF_MEMBER_BESTS', 'TOTAL_LOAD_LIFTED']});

    // Blocks: a time gained at the end of each block, never every N rounds without rounds
    expect(scoreOptions(PROFILES['FOR_TIME:CHIPPER'], {...base, blocks: true})).toMatchObject({timeGain: true, timeGainEveryRounds: false});
    // A Death by's rounds field is its last minute: no option acting on rounds (D253)
    expect(scoreOptions(null, {...base, wodType: 'EMOM', structure: 'DEATH_BY', scoreType: 'REPS', rounds: 10}))
      .toMatchObject({everyRound: false, timeGain: false, timeGainEveryRounds: false});
  });
});
