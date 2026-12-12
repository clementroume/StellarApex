import {signal} from '@angular/core';
import {ComponentFixture, TestBed} from '@angular/core/testing';
import {provideRouter} from '@angular/router';
import {provideTranslateService} from '@ngx-translate/core';
import {WodWhiteboardComponent} from './wod-whiteboard.component';
import {WodResponse} from '../../../api/aldebaran/models/wod.model';
import {UnitService} from '../../../core/services/unit.service';
import {AuthService} from '../../../api/antares/services/auth.service';
import {UserResponse} from '../../../api/antares/models/user.model';
import {RecordService} from '../../../api/aldebaran/services/record.service';
import {WodService} from '../../../api/aldebaran/services/wod.service';
import {of} from 'rxjs';

describe('WodWhiteboardComponent', () => {
  let component: WodWhiteboardComponent;
  let fixture: ComponentFixture<WodWhiteboardComponent>;

  const movement = (id: number, name: string): any => ({id, name, category: 'SQUAT', equipment: [], techniques: [], targetedMuscles: []});

  const buildWod = (overrides: Partial<WodResponse> = {}): WodResponse => ({
    id: 1,
    title: 'Fran',
    wodType: 'FOR_TIME',
    scoreType: 'TIME',
    authorId: 10,
    isPublic: false, competition: false,
    timeCapSeconds: 600,
    modalities: ['WEIGHTLIFTING'],
    movements: [
      {id: 12, movement: movement(2, 'Pull-up'), orderIndex: 2, repsScheme: '21-15-9'},
      {id: 11, movement: movement(1, 'Thruster'), orderIndex: 1, repsScheme: '21-15-9', weight: 43, weightUnit: 'KG'}
    ],
    createdAt: '',
    updatedAt: '',
    ...overrides
  });

  // Unit conversion is tested in UnitService: "43/30 KG", the user's division value marked
  const pair = (v?: number | null, f?: number | null, u?: string | null, division?: string | null) =>
    v == null && f == null ? null : {
      values: [v, f].filter(x => x != null).map(String),
      unit: u ?? '',
      mine: v != null && f != null && division ? (division === 'MEN' ? 0 : 1) : null
    };
  const currentUser = signal<Partial<UserResponse> | null>({division: null});
  const recordService = {getMyRecords: vi.fn().mockName('RecordService.getMyRecords'), version: signal(0)};
  const wodService = {getWod: vi.fn().mockName('WodService.getWod')};

  const init = (wod: WodResponse = buildWod()) => {
    fixture = TestBed.createComponent(WodWhiteboardComponent);
    component = fixture.componentInstance;
    fixture.componentRef.setInput('wod', wod);
    fixture.detectChanges();
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [WodWhiteboardComponent],
      providers: [
        provideRouter([]),
        provideTranslateService(),
        {
          provide: UnitService,
          useValue: {
            formatDistance: (v?: number | null, f?: number | null, u?: string | null) =>
              v == null ? '' : `${v}${f ? '/' + f : ''} ${u}`,
            loadPair: pair,
            lineLoadPair: (l: any, d: any) => pair(l.weight, l.weightFemale, l.weightUnit, d),
            lineHeightPair: (l: any, d: any) => pair(l.height, l.heightFemale, l.heightUnit, d),
            distancePair: pair,
            formatPercentLoad: (kg: number) => `${Math.round(kg)} kg`
          }
        },
        {provide: AuthService, useValue: {currentUser}},
        {provide: RecordService, useValue: recordService},
        {provide: WodService, useValue: wodService}
      ]
    }).compileComponents();
  });

  it('should load my records only for percentage loads, and write my load from the base version', () => {
    recordService.getMyRecords.mockReset();
    init();
    expect(recordService.getMyRecords).not.toHaveBeenCalled();

    recordService.getMyRecords.mockReturnValue(of([{movementId: 1, movementName: 'Thruster', variants: [
      {variantKey: '', base: true, equipment: [], techniques: [], estimatedOneRepMaxKg: 110,
        records: [{reps: 3, weightKg: 100, date: '2026-11-01', scoreId: 1, wodId: 1, wodTitle: 'W'}], estimates: []}
    ]}]));
    const wod = buildWod({wodType: 'FOR_LOAD', movements: [
      {id: 11, movement: movement(1, 'Thruster'), orderIndex: 1, repsScheme: '3', sets: 5, percentOfRm: 80, rmReps: 1},
      {id: 12, movement: movement(1, 'Thruster'), orderIndex: 2, repsScheme: '3', percentOfRm: 90, rmReps: 3},
      {id: 13, movement: movement(2, 'Pull-up'), orderIndex: 3, repsScheme: '5', percentOfRm: 50, rmReps: 1}
    ]});
    init(wod);

    expect(recordService.getMyRecords).toHaveBeenCalledTimes(1);
    expect(component.percentLoad(wod.movements[0])).toMatchObject({text: '88 kg', estimated: true, source: 'RECORDS.PERCENT.SOURCE_ESTIMATED'});
    expect(component.percentLoad(wod.movements[1])).toMatchObject({text: '90 kg', estimated: false, source: 'RECORDS.PERCENT.SOURCE'});
    expect(component.percentLoad(wod.movements[2])).toBeNull();
    // A variant line refers to the record of the base version, and says so
    expect(component.percentLoad({...wod.movements[1], techniques: ['PAUSED'], display: {variant: true, percentBaseKey: ''}} as never)?.source).toBe('RECORDS.PERCENT.SOURCE_BASE');
    const percents = fixture.nativeElement.querySelectorAll('[data-slot="percent"]');
    expect(percents.length).toBe(2);
    expect(percents[0].textContent).toContain('≈ 88 kg');
    expect(fixture.nativeElement.querySelectorAll('[data-slot="percent-source"]').length).toBe(3);
    expect(fixture.nativeElement.querySelector('[data-slot="percent-no-record"]')).not.toBeNull();

    // A new score: the records are asked again
    recordService.version.set(1);
    fixture.detectChanges();
    expect(recordService.getMyRecords).toHaveBeenCalledTimes(2);
  });

  it('should list the movements by order', () => {
    init();
    expect(component.sortedMovements().map(m => m.movement.name)).toEqual(['Thruster', 'Pull-up']);
  });

  it('should write the WOD standard and each line standard, the Scaled one on the Scaled board (D198)', () => {
    const wod = buildWod({
      rules: {standardEn: 'Bar over the head', standardFr: 'Barre au-dessus de la tête'},
      movements: [{id: 11, movement: movement(1, 'Thruster'), orderIndex: 1, repsScheme: '21-15-9',
        rules: {standardEn: 'Full lockout', scaledStandardEn: 'Box squat allowed'}}]
    });
    init(wod);
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('#wod-standard')?.textContent).toContain('Bar over the head');
    expect(component.lineStandard(wod.movements[0])).toBe('Full lockout');
    expect(el.querySelector('.line-standard')?.textContent).toContain('Full lockout');
    component.version.set('SCALED');
    expect(component.lineStandard(wod.movements[0])).toBe('Box squat allowed');
  });

  it('should number the stations of an EMOM in rotation (10.4)', () => {
    const wod = buildWod({wodType: 'EMOM', structure: 'EVERY_MINUTE', scoreType: 'NONE', emomRounds: 15, emomInterval: 60,
      rules: {rotating: true}});
    init(wod);
    const el = fixture.nativeElement as HTMLElement;
    expect(Array.from(el.querySelectorAll('.rotation-slot')).map(e => e.textContent?.trim()))
      .toEqual(['WOD.BOARD.ROTATION_MINUTE', 'WOD.BOARD.ROTATION_MINUTE']);
    expect(el.querySelector('#rotation-badge')).not.toBeNull();
    init({...wod, rules: {rotating: false}});
    expect((fixture.nativeElement as HTMLElement).querySelector('.rotation-slot')).toBeNull();
  });

  it('should write the prescribed sets before the reps', () => {
    const wod = buildWod({wodType: 'FOR_LOAD', structure: 'SETS', repScheme: '5x5'});
    init(wod);

    expect(component.quantity({...wod.movements[0], repsScheme: '5', sets: 5}, wod)).toBe('5 x 5');
    expect(component.quantity({...wod.movements[0], repsScheme: undefined, sets: 3}, wod)).toBe('3 x');
    // A hold in sets keeps its duration (audit 10.1)
    expect(component.quantity({...wod.movements[0], repsScheme: undefined, sets: 3, durationSeconds: 30}, wod)).toBe('3 x 0:30');
  });

  it('should write a strength window, a practice duration and the rest between sets (4.4, 10.2)', () => {
    init();
    expect(component.timePill(buildWod({wodType: 'FOR_LOAD', timeCapSeconds: 900}))).toBe('WOD.BOARD.WINDOW_PILL');
    expect(component.timePill(buildWod({wodType: 'FOR_QUALITY', timeCapSeconds: 600}))).toBe('WOD.FIELDS.DURATION_MINUTES');
    expect(component.restLabel(buildWod({wodType: 'FOR_LOAD', restSeconds: 120}))).toBe('WOD.BOARD.REST_SETS');
    expect(component.restLabel(buildWod({restSeconds: 60}))).toBe('WOD.BOARD.REST');
  });

  it('should write the format, and the duration or the time cap in the time pastille', () => {
    init();
    const amrap = buildWod({wodType: 'AMRAP', timeCapSeconds: 1200});

    expect(component.formatLine(amrap)).toBe('WOD.WOD_TYPES.AMRAP');
    expect(component.timePill(amrap)).toBe('WOD.FIELDS.DURATION_MINUTES');
    expect(component.timePill({...amrap, timeCapSeconds: 425})).toBe("7'05");
    expect(component.formatLine({...amrap, rounds: 5})).toBe('5 × WOD.WOD_TYPES.AMRAP');
    expect(component.formatLine(buildWod())).toBe('WOD.WOD_TYPES.FOR_TIME');
    expect(component.timePill(buildWod())).toBe("WOD.FIELDS.TIME_CAP 10'");
    expect(component.timePill(buildWod({rules: {timeCapSecondsFemale: 720}}))).toBe("WOD.FIELDS.TIME_CAP 10'/12'");
    expect(component.timePill(buildWod({timeCapSeconds: undefined}))).toBe('');
    expect(fixture.nativeElement.querySelector('#time-pill').textContent).toContain("10'");
    expect(component.formatLine(buildWod({wodType: 'EMOM', emomInterval: 60, emomRounds: 10})))
      .toBe('WOD.WOD_TYPES.EMOM WOD.FIELDS.DURATION_MINUTES');
    expect(component.formatLine(buildWod({wodType: 'EMOM', emomInterval: 120, emomRounds: 5})))
      .toBe('WOD.WOD_TYPES.EMOM 5 x 2:00');
  });

  it('should write the rep scheme only when neither the format nor the movements already say it', () => {
    init();
    const fran = buildWod({repScheme: '21-15-9'});

    expect(component.repSchemeLine(fran)).toBe('21-15-9');
    expect(component.repSchemeLine(buildWod({repScheme: '5 rounds'}))).toBe('5 rounds');
    expect(component.repSchemeLine(buildWod({wodType: 'AMRAP', repScheme: 'AMRAP 20 min'}))).toBe('');
    expect(component.repSchemeLine(buildWod({repScheme: 'For time'}))).toBe('');
    expect(component.repSchemeLine(buildWod({repScheme: '30 reps'}))).toBe('');
    expect(component.repSchemeLine(buildWod({repScheme: '1 mile / 100 / 200 / 300 / 1 mile'}))).toBe('');
    expect(component.formatLine(buildWod({wodType: 'TABATA', repScheme: 'Tabata x 4'}))).toBe('Tabata x 4');
    expect(component.formatLine(buildWod({repScheme: 'For time'}))).toBe('WOD.WOD_TYPES.FOR_TIME');
  });

  it('should omit the reps that repeat the rep scheme and write the other quantities first', () => {
    const wod = buildWod({repScheme: '21-15-9'});
    init(wod);

    expect(component.quantity({...wod.movements[0]}, wod)).toBe('');
    expect(component.quantity({...wod.movements[0], repsScheme: '50'}, wod)).toBe('50');
    expect(component.quantity({...wod.movements[0], repsScheme: 'max'}, wod)).toBe('Max');
    expect(component.quantity({...wod.movements[0], repsScheme: undefined, calories: 60}, wod)).toBe('60 cal');
    expect(component.quantity({...wod.movements[0], repsScheme: undefined, calories: 14, caloriesFemale: 12}, wod))
      .toBe('14/12 cal');
    expect(component.quantity({...wod.movements[0], repsScheme: undefined, distance: 400, distanceUnit: 'METERS'}, wod))
      .toBe('400 METERS');
    expect(component.quantity({...wod.movements[0], repsScheme: undefined, durationSeconds: 60}, wod)).toBe('1:00');
  });

  it('should write the men/women load and height after the movement, without "@"', () => {
    init();
    const thruster = {...component.sortedMovements()[0], weightFemale: 30};

    expect(component.measures(thruster)).toEqual([{values: ['43', '30'], unit: 'KG', mine: null}]);
    expect(component.measures({...thruster, weight: undefined, weightFemale: undefined, height: 24, heightFemale: 20, heightUnit: 'INCHES'}))
      .toEqual([{values: ['24', '20'], unit: 'INCHES', mine: null}]);
    // A shuttle run shows its length after the movement, like a height
    expect(component.measures({...thruster, weight: undefined, weightFemale: undefined, length: 25, lengthUnit: 'FEET'}))
      .toEqual([{values: ['25'], unit: 'FEET', mine: null}]);
    // Two dumbbells: the load is per bell, "2 × 22.5/15 kg" (audit 2.10)
    expect(component.measures({...thruster, display: {implementCount: 2} as never})[0].prefix).toBe('2 ×');
    expect(fixture.nativeElement.textContent).toContain('43 KG');
    expect(fixture.nativeElement.textContent).not.toContain('@');
  });

  it('should list the variants and the texts in the user language', () => {
    init();
    const thruster = {
      ...component.sortedMovements()[0],
      equipment: ['BARBELL'],
      techniques: ['TOUCH_AND_GO'],
      notesEn: 'Squat below parallel',
      notesFr: 'Squat sous la parallèle',
    };

    // Variants built into the name in CrossFit English, plural for 21-15-9
    expect(component.movementName(thruster, component.wod())).toBe('Touch-and-Go Barbell Thrusters');
    expect(fixture.nativeElement.querySelector('.movement-name').textContent.trim()).toBe('Thrusters');
    // No language loaded in tests: English, with the French text as fallback when English is missing
    expect(component.movementNotes(thruster)).toBe('Squat below parallel');
    expect(component.movementNotes({...thruster, notesEn: undefined})).toBe('Squat sous la parallèle');
  });

  it('should show the official Scaled version on demand, with the RX line in reminder (D154)', () => {
    init(buildWod({movements: [
      {id: 12, movement: movement(2, 'Pull-up'), orderIndex: 2, repsScheme: '21-15-9',
        scaled: {movement: {id: 7, name: 'Ring Row'} as any, equipment: [], techniques: [], repsScheme: '21-15-9'}},
      {id: 11, movement: movement(1, 'Thruster'), orderIndex: 1, repsScheme: '21-15-9', weight: 43, weightUnit: 'KG'}
    ]}));
    expect(fixture.nativeElement.querySelector('#board-version')).not.toBeNull();
    expect(component.sortedMovements().map(m => m.movement.name)).toEqual(['Thruster', 'Pull-up']);

    component.version.set('SCALED');
    fixture.detectChanges();
    expect(component.sortedMovements().map(m => m.movement.name)).toEqual(['Thruster', 'Ring Row']);
    expect(component.rxReminder(component.sortedMovements()[1])).toContain('WOD.SCALED.BOARD_RX');
    expect(component.rxReminder(component.sortedMovements()[0])).toBe('');
  });

  it('should offer no version choice without an official Scaled version', () => {
    init();
    expect(fixture.nativeElement.querySelector('#board-version')).toBeNull();
  });

  it('should write how the WOD is ranked when it is not the usual way (lot E 10.3)', () => {
    init(buildWod({rules: {scoreMode: 'SUM_OF_ROUND_TIMES', higherIsBetter: true, attemptsPerLift: 3}}));
    expect(component.scoreRules()).toEqual(['WOD.BOARD.SCORE_RULES.SUM_OF_ROUND_TIMES',
      'WOD.BOARD.SCORE_RULES.LONGER_WINS', 'WOD.BOARD.SCORE_RULES.ATTEMPTS']);
    expect(fixture.nativeElement.querySelector('#score-rules')).not.toBeNull();

    init(buildWod({}));
    expect(fixture.nativeElement.querySelector('#score-rules')).toBeNull();
  });

  it('should not number the movements on the board', () => {
    init();
    const board: HTMLElement = fixture.nativeElement;
    expect(board.querySelector('.badge-secondary')).toBeNull();
  });
  it('should write the rounds in the frame, rest under it, the carried load as a badge and the buy-in / cash-out frames', () => {
    init(buildWod({
      title: 'Murph', rounds: 20, restSeconds: 120, carriedLoad: 20, carriedLoadFemale: 14, carriedLoadUnit: 'LBS',
      rules: {carriedLoadType: 'VEST', carriedLoadOptional: true, partitioned: true},
      movements: [
        {id: 1, movement: movement(6, 'Running'), orderIndex: 1, distance: 1600, distanceUnit: 'METERS', segment: 'BUY_IN'},
        {id: 2, movement: movement(2, 'Pull-up'), orderIndex: 2, repsScheme: '5'},
        {id: 3, movement: movement(6, 'Running'), orderIndex: 3, distance: 1600, distanceUnit: 'METERS', segment: 'BUY_OUT'}
      ]
    }));
    const board: HTMLElement = fixture.nativeElement;
    expect(board.querySelector('#format-line')?.textContent).toContain('WOD.WOD_TYPES.FOR_TIME');
    expect(board.querySelector('#carried-load-badge')?.textContent).toContain('WOD.BOARD.CARRIED.VEST 20/14 LBS · WOD.BOARD.CARRIED.OPTIONAL');
    expect(board.querySelector('#partition-badge')).not.toBeNull();
    const frames = [...board.querySelectorAll('[data-slot="frame"]')];
    expect(frames.map(f => f.getAttribute('data-segment'))).toEqual(['BUY_IN', null, 'BUY_OUT']);
    expect(frames[1].querySelector('[data-slot="frame-right"]')?.textContent).toContain('WOD.BOARD.ROUNDS');
    expect([...board.querySelectorAll('[data-slot="between"]')].map(e => e.textContent)).toEqual(['WOD.BOARD.REST']);
  });

  it('should frame each block with its rounds or time window, the time gained between and the repeat after', () => {
    const lines = [1, 2].map(i => ({id: i, movement: movement(i, 'Pull-up'), orderIndex: i, repsScheme: '10', rules: {blockIndex: i}}));
    init(buildWod({wodType: 'AMRAP', timeCapSeconds: 480, blocks: [{blockIndex: 1, timeCapSeconds: 240}, {blockIndex: 2, timeCapSeconds: 240}],
      rules: {timeGainSeconds: 240}, movements: lines}));
    expect(component.frames().map(f => [f.label, f.right])).toEqual([['WOD.BOARD.BLOCK', '0:00 – 4:00'], ['WOD.BOARD.BLOCK', '4:00 – 8:00']]);
    expect(component.frames()[0].after).toEqual(['WOD.BOARD.TIME_GAIN']);

    init(buildWod({wodType: 'AMRAP', blocks: [{blockIndex: 1, rounds: 2}, {blockIndex: 2, rounds: 2}], rules: {blocksRepeat: true}, movements: lines}));
    expect(component.frames().map(f => f.right)).toEqual(['WOD.BOARD.ROUNDS', 'WOD.BOARD.ROUNDS']);
    expect(component.frames().map(f => f.after)).toEqual([['WOD.BOARD.THEN'], ['WOD.BOARD.REPEAT_BLOCKS']]);
  });

  it('should frame each relay group with its place, its H/F pastilles and the scheme its lines share', () => {
    init(buildWod({
      teamSize: 2, teamMode: 'YOU_GO_I_GO', rules: {teamMen: 1, teamWomen: 1},
      teamGroups: [{groupIndex: 1, size: 1, women: 1}, {groupIndex: 2, size: 1, men: 1}],
      movements: [
        {id: 1, movement: movement(1, 'Clean'), orderIndex: 1, repsScheme: '21-15-9', rules: {groupIndex: 1}},
        {id: 2, movement: movement(2, 'Ring Dip'), orderIndex: 2, repsScheme: '21-15-9', rules: {groupIndex: 1}},
        {id: 3, movement: movement(3, 'Snatch'), orderIndex: 3, repsScheme: '30', rules: {groupIndex: 2}}
      ]
    }));
    const [first, second] = component.frames();
    expect([first.scheme, first.right, first.sexes]).toEqual(['21-15-9', 'WOD.BOARD.RELAY', ['WOMEN']]);
    expect(component.quantity(first.movements[0], first.wod, first.omitScheme)).toBe('');
    expect([second.scheme, second.sexes]).toEqual(['', ['MEN']]);
    expect(component.quantity(second.movements[0], second.wod, second.omitScheme)).toBe('30');
    expect(fixture.nativeElement.querySelector('#team-badge').textContent).toContain('WOD.TEAM.OF · WOD.BOARD.COMPOSITION');
    expect(fixture.nativeElement.querySelector('#team-mode-badge')).not.toBeNull();
  });

  it('should write the line pastilles in CrossFit English', () => {
    init();
    const wod = component.wod();
    const line = (rules: object) => component.linePills({...wod.movements[0], rules}, wod).map(p => p.text);
    expect(line({unbroken: true, maxReps: true})).toEqual(['WOD.BOARD.PILLS.UNBROKEN', 'WOD.BOARD.PILLS.MAX']);
    expect(line({cutoffSeconds: 480, cutoffSecondsFemale: 540, repsIncrement: 2})).toEqual(['WOD.BOARD.PILLS.CUTOFF', 'WOD.BOARD.PILLS.INCREMENT']);
    expect(line({repDistance: 5, repDistanceUnit: 'FEET', workersAtOnce: 3, performedBy: 'WOMEN'}))
      .toEqual(['WOD.BOARD.PILLS.REP_DISTANCE', 'WOD.BOARD.PILLS.AT_ONCE', 'WOD.BOARD.PILLS.WOMEN']);
    expect(component.measures({...wod.movements[0], weight: undefined, rules: {bodyweightRatio: 1.5, bodyweightRatioFemale: 1}}))
      .toEqual([{values: ['1.5', '1'], unit: 'WOD.BOARD.BODYWEIGHT', mine: null}]);
    expect(component.quantity({...wod.movements[0], repsScheme: '20', rules: {repsSchemeFemale: '15'}}, wod)).toBe('20/15');
    expect(component.quantity({...wod.movements[0], repsScheme: undefined,
      positionValues: [{position: 2, field: 'REPS', value: 13}, {position: 1, field: 'REPS', value: 15}]}, wod)).toBe('15-13');
  });

  it('should show the Scaled format, hide the lines removed in Scaled and add the Scaled-only lines', () => {
    init(buildWod({repScheme: '21-15-9', timeCapSeconds: 600, rules: {scaledRepScheme: '15-12-9', scaledTimeCapSeconds: 720},
      movements: [
        {id: 11, movement: movement(1, 'Thruster'), orderIndex: 1, repsScheme: '21-15-9'},
        {id: 12, movement: movement(2, 'Bar Muscle-up'), orderIndex: 2, repsScheme: '21-15-9', rules: {scaledRemoved: true}},
        {id: 13, movement: movement(3, 'Jumping Pull-up'), orderIndex: 3, repsScheme: '21-15-9', rules: {scaledOnly: true}}
      ]}));
    expect(fixture.nativeElement.querySelector('#board-version')).not.toBeNull();
    expect(component.sortedMovements().map(m => m.movement.name)).toEqual(['Thruster', 'Bar Muscle-up']);

    component.version.set('SCALED');
    fixture.detectChanges();
    expect(component.sortedMovements().map(m => m.movement.name)).toEqual(['Thruster', 'Jumping Pull-up']);
    expect(component.frames()[0].scheme).toBe('15-12-9');
    expect(component.timePill(component.board())).toBe("WOD.FIELDS.TIME_CAP 12'");
    expect(component.linePills(component.sortedMovements()[1], component.board()).map(p => p.text)).toEqual(['WOD.BOARD.PILLS.SCALED_ONLY']);
  });

  it('should write the fields of lot E bis: women\'s distance, implement, partner hold, rest as needed, bar interval', () => {
    init();
    const wod = component.wod();
    expect(component.linePills({...wod.movements[0], rules: {athletesOnImplement: 4, partnerHoldLine: 2}}, wod).map(p => p.text))
      .toEqual(['WOD.BOARD.PILLS.ON_IMPLEMENT', 'WOD.BOARD.PILLS.PARTNER_HOLD']);
    expect(component.quantity({...wod.movements[0], repsScheme: undefined, distance: 800, distanceUnit: 'METERS',
      rules: {distanceFemale: 400}}, wod)).toMatch(/^800\/400 /);
    expect(component.restLabel(buildWod({rules: {restAsNeeded: true}}))).toBe('WOD.BOARD.REST_AS_NEEDED');
    init(buildWod({wodType: 'FOR_LOAD', structure: 'MAX', rules: {barIntervalSeconds: 30}}));
    expect(component.frames()[0].after).toContain('WOD.BOARD.BAR_INTERVAL');
  });

  it('should say when the ties are broken by the linked WOD (M2)', () => {
    const first = buildWod({id: 5, title: '18.2', movements: [{id: 51, movement: movement(4, 'Burpee'), orderIndex: 1}]});
    wodService.getWod.mockReturnValue(of(first));
    init(buildWod({rules: {followsWodId: 5, followsTiebreak: true}}));
    expect(component.frames()[0].after).toEqual(['WOD.BOARD.THEN', 'WOD.BOARD.FOLLOWS_TIEBREAK']);
  });

  it('should write the linked WOD first, with a link, then "in the remaining time"', () => {
    const first = buildWod({id: 5, title: '18.2', repScheme: '1-2-3',
      movements: [{id: 51, movement: movement(4, 'Burpee'), orderIndex: 1, repsScheme: '1-2-3'}]});
    wodService.getWod.mockReturnValue(of(first));
    init(buildWod({rules: {followsWodId: 5, followsSharedCap: true}}));
    expect(wodService.getWod).toHaveBeenCalledWith(5);
    const [followed] = component.frames();
    expect([followed.label, followed.link, followed.after]).toEqual(['18.2', ['/wods', 5], ['WOD.BOARD.FOLLOWS_SHARED']]);
    expect(fixture.nativeElement.querySelector('[data-slot="frame"] a').textContent).toContain('18.2');
  });

  it('should write intervals, an ascending ladder and a Death by', () => {
    init(buildWod({wodType: 'TABATA', emomRounds: 8, workSeconds: 20, restSeconds: 10, timeCapSeconds: undefined}));
    expect(component.formatLine(component.wod())).toBe('WOD.WOD_TYPES.TABATA 8 x 20s / 10s');
    expect(component.restLabel(component.wod())).toBe('');
    expect(component.structureLine(buildWod({wodType: 'FOR_TIME', structure: 'LADDER', ladderStart: 3, ladderStep: 3}))).toBe('3-6-9-12…');
    // The last rung (Feeks climbs to 16): in full up to 6 rungs, else the first ones and the last
    expect(component.structureLine(buildWod({wodType: 'FOR_TIME', structure: 'LADDER', ladderStart: 2, ladderStep: 2,
      rules: {ladderEnd: 10}}))).toBe('2-4-6-8-10');
    expect(component.structureLine(buildWod({wodType: 'FOR_TIME', structure: 'LADDER', ladderStart: 3, ladderStep: 3,
      rules: {ladderEnd: 30}}))).toBe('3-6-9…30');
    expect(component.structureLine(buildWod({wodType: 'EMOM', structure: 'DEATH_BY', ladderStart: 1, ladderStep: 1})))
      .toBe('WOD.BOARD.DEATH_BY');
    expect(component.structureLine(buildWod({wodType: 'EMOM', structure: 'DEATH_BY', ladderStart: 10, ladderStep: 2, emomInterval: 180})))
      .toBe('WOD.BOARD.DEATH_BY_EVERY');
    expect(component.structureLine(buildWod({wodType: 'EMOM', structure: 'DEATH_BY', ladderStart: 10, ladderStep: 2, emomInterval: 180,
      rounds: 2}))).toBe('WOD.BOARD.DEATH_BY_EVERY · WOD.BOARD.WINDOW_ROUNDS');
  });

  it('should show the team and how much each line asks from it, a split shared by every line as a badge', () => {
    init(buildWod({
      teamSize: 2, teamMode: 'YOU_GO_I_GO',
      movements: [
        {id: 1, movement: movement(2, 'Pull-up'), orderIndex: 1, repsScheme: '50', teamSplit: 'EACH'},
        {id: 2, movement: movement(3, 'Push-up'), orderIndex: 2, repsScheme: '50'}
      ]
    }));
    expect(fixture.nativeElement.querySelector('#team-badge').textContent).toContain('WOD.TEAM.OF');
    const pullUp = component.sortedMovements()[0];
    expect(component.quantity(pullUp, component.board())).toBe('50');
    expect(component.teamSplit(pullUp, component.board())).toBe('WOD.BOARD.PILLS.EACH');
    expect(fixture.nativeElement.querySelector('.team-split').textContent.trim()).toBe('WOD.BOARD.PILLS.EACH');
    expect(fixture.nativeElement.querySelector('#split-badge')).toBeNull();

    init(buildWod({teamSize: 2, movements: [
      {id: 1, movement: movement(2, 'Pull-up'), orderIndex: 1, repsScheme: '50', teamSplit: 'EACH'},
      {id: 2, movement: movement(3, 'Push-up'), orderIndex: 2, repsScheme: '50', teamSplit: 'EACH'}
    ]}));
    expect(fixture.nativeElement.querySelector('#split-badge').textContent).toContain('WOD.BOARD.PILLS.EACH');
    expect(fixture.nativeElement.querySelector('.team-split')).toBeNull();
  });

  it('should write a carry done together as a partner carry, without a split', () => {
    const carry = {id: 2, movement: {...movement(3, 'Carry'), category: 'CARRY'}, orderIndex: 2, distance: 17,
      distanceUnit: 'METERS', equipment: ['BARBELL'], teamSplit: 'TOGETHER' as const};
    init(buildWod({teamSize: 2, movements: [carry]}));
    expect(component.movementName(carry, component.wod())).toBe('WOD.BOARD.SPLITS.PARTNER Barbell Carry');
    expect(component.teamSplit(carry, component.wod())).toBe('');
  });

  it('should keep the singular for one rep, a distance or calories', () => {
    init();
    const wod = buildWod({repScheme: undefined});
    const line = (repsScheme?: string, extra: object = {}) =>
      component.movementName({id: 1, movement: movement(1, 'Power Clean'), orderIndex: 1, repsScheme,
        techniques: ['HANG'], ...extra}, wod);
    expect(line('9')).toBe('Hang Power Cleans');
    expect(line('1')).toBe('Hang Power Clean');
    expect(line('1-1-1')).toBe('Hang Power Cleans');
    expect(line(undefined, {calories: 20})).toBe('Hang Power Clean');
  });

  it('should write an N RM test "5RM Thruster" on one line, without the WOD scheme (For Load › Max)', () => {
    init(buildWod({wodType: 'FOR_LOAD', structure: 'MAX', scoreType: 'WEIGHT', repMax: 5, repScheme: '5RM', timeCapSeconds: undefined,
      movements: [{id: 11, movement: movement(1, 'Thruster'), orderIndex: 1, repsScheme: '5'}]}));
    const el: HTMLElement = fixture.nativeElement;
    expect(el.querySelector('[data-slot="scheme"]')).toBeNull();
    const row = el.querySelector('li')!;
    expect(row.querySelector('span.font-extrabold')!.textContent!.trim()).toBe('5RM');
    expect(row.querySelector('.movement-name')!.textContent!.trim()).toBe('Thruster');
    // A total of maxes: each line its own N
    const total = buildWod({wodType: 'FOR_LOAD', structure: 'MAX', scoreType: 'LOAD', repMax: null, repScheme: undefined,
      movements: [{id: 11, movement: movement(1, 'Back Squat'), orderIndex: 1, repsScheme: '1'}]});
    expect(component.quantity(total.movements[0], total)).toBe('1RM');
  });

  it('should write the heading before the format on the same line', () => {
    init();
    fixture.componentRef.setInput('heading', 'Fran');
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('#format-line')!.textContent!.replace(/\s+/g, ' ').trim())
      .toBe('Fran · WOD.WOD_TYPES.FOR_TIME');
    // A generated title only repeats the board
    fixture.componentRef.setInput('heading', 'Thruster / Pull-up');
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('#board-heading')).toBeNull();
  });
});
