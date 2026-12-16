import {By} from '@angular/platform-browser';
import {EditorAdvancedComponent} from './editor-advanced/editor-advanced.component';
import {Component, input} from '@angular/core';
import {WodWhiteboardComponent} from '../wod-whiteboard/wod-whiteboard.component';
import {HttpErrorResponse} from '@angular/common/http';
import {ComponentFixture, TestBed} from '@angular/core/testing';
import {signal} from '@angular/core';
import {provideTranslateService} from '@ngx-translate/core';
import {provideIcons} from '@ng-icons/core';
import {of, throwError} from 'rxjs';
import {vi} from 'vitest';
import {WodEditorComponent} from './wod-editor.component';
import {APP_ICONS} from '../../../app.config';
import {WodService} from '../../../api/aldebaran/services/wod.service';
import {MovementService} from '../../../api/aldebaran/services/movement.service';
import {UnitService} from '../../../core/services/unit.service';
import {BalanceService} from '../../../api/aldebaran/services/balance.service';
import {WodRequest, WodResponse} from '../../../api/aldebaran/models/wod.model';
import {blockForm, teamGroupForm} from './wod-editor.form';
import {PROFILES} from './format-profiles.testing';
import {AccessService} from '../../../core/services/access.service';

/** The whiteboard has its own spec: the editor only hands it the WOD to show. */
@Component({selector: 'app-wod-whiteboard', template: ''})
class FakeWhiteboardComponent {
  readonly wod = input<unknown>();
}

describe('WodEditorComponent', () => {
  let fixture: ComponentFixture<WodEditorComponent>;
  let component: WodEditorComponent;
  /** Picks a movement the way the search does: its usual name is the movement's name here. */
  const pick = (index: number, id: number) => {
    let list: {id: number; name: string; category: string}[] = [];
    movementService.getMovements().subscribe((l: typeof list) => list = l);
    const m = list.find(x => x.id === id)!;
    component.onPicked(index, {movementId: id, movementName: m.name, category: m.category, nameEn: m.name === 'Running' ? 'Run' : m.name, techniques: [], equipment: []});
  };
  const movementService = {
    getUsualNames: vi.fn().mockReturnValue(of([])),
    getReferenceData: vi.fn().mockReturnValue(of({categoryGroups: {}, equipmentGroups: {}, techniqueGroups: {SWING_STYLE: ['KIPPING', 'BUTTERFLY', 'STRICT']}, exclusiveTechniqueSets: [],
      equipmentSlots: {BARBELL: 'LOAD', DUMBBELL: 'LOAD', KETTLEBELL: 'LOAD', MEDICINE_BALL: 'LOAD', BOX: 'APPARATUS', PULL_UP_BAR: 'APPARATUS', RINGS: 'APPARATUS', ROWER: 'MACHINE'},
      techniqueLoads: {}})),
    getMovements: vi.fn().mockReturnValue(of([
      {id: 1, name: 'Thruster', category: 'COMPLEXES'},
      {id: 2, name: 'Pull-up', category: 'PULLING'},
      {id: 3, name: 'Back Squat', category: 'SQUAT'},
      {id: 4, name: 'Rowing', category: 'CARDIO_MACHINES'},
      {id: 5, name: 'Wall-ball Shot', category: 'THROWS_AND_SLAMS'},
      {id: 6, name: 'Running', category: 'CARDIO'},
      {id: 7, name: 'Burpee', category: 'BURPEES'},
      {id: 8, name: 'American Kettlebell Swing', category: 'SWING'},
      {id: 9, name: 'Box Jump', category: 'JUMPING'},
      {id: 10, name: 'Snatch', category: 'SNATCH'}
    ])),
    // Each movement's prescription sheet as Aldebaran sends it (lot E, 5 ter)
    getMovement: vi.fn().mockImplementation((id: number) => of({
      id, name: 'M' + id,
      equipment: id === 2 ? ['PULL_UP_BAR', 'RINGS'] : id === 1 || id === 10 ? ['BARBELL', 'DUMBBELL'] : id === 8 ? ['KETTLEBELL'] : id === 9 ? ['BOX'] : [],
      techniques: id === 2 ? ['KIPPING', 'STRICT'] : [],
      impliedEquipment: ({1: 'BARBELL', 3: 'BARBELL', 4: 'ROWER', 5: 'MEDICINE_BALL', 8: 'KETTLEBELL', 9: 'BOX', 10: 'BARBELL'} as Record<number, string>)[id] ?? null,
      quantities: id === 4 ? ['CALORIES', 'DISTANCE', 'TIME'] : id === 6 ? ['DISTANCE', 'TIME', 'REPS'] : ['REPS', 'TIME'],
      heightKind: id === 9 ? 'BOX' : id === 5 ? 'TARGET' : null,
      loadable: [1, 3, 5, 8, 10].includes(id)
    }))
  };

  const previewWod = vi.fn();
  const getWods = vi.fn().mockReturnValue(of({content: [], last: true}));
  const readableTexts = vi.fn().mockImplementation((check: {texts: string[]}) => of(check.texts.map(t => t !== 'abc')));
  const init = (inputs: Record<string, unknown> = {}) => {
    fixture = TestBed.createComponent(WodEditorComponent);
    component = fixture.componentInstance;
    for (const [k, v] of Object.entries(inputs)) fixture.componentRef.setInput(k, v);
    fixture.detectChanges();
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [WodEditorComponent],
      providers: [provideTranslateService(), provideIcons(APP_ICONS),
        {provide: MovementService, useValue: movementService},
        // Real sizes of the implements, sent by Aldebaran (D155)
        {provide: WodService, useValue: {getReferenceData: () => of({implementSizes: {
          kettlebellKg: [4, 6, 8, 12, 16, 20, 24, 28, 32, 36, 40, 48], kettlebellLb: [9, 13, 18, 26, 35, 44, 53, 62, 70, 80, 88, 106],
          dumbbellKg: [2.5, 5, 7.5, 10], dumbbellLb: [5, 10, 15], medballKg: [3, 4, 6, 9], medballLb: [6, 10, 14, 20],
          boxCm: [51, 61, 76], boxIn: [20, 24, 30], targetCm: [244, 274, 305], targetIn: [96, 108, 120]}, categories: ['GIRLS', 'HERO']}), getWod: () => of({title: '18.2'}), previewWod, getWods}},
        {provide: BalanceService, useValue: {readableTexts}},
        {provide: UnitService, useValue: {unitSystem: signal('METRIC'), massUnit: signal('KG')}}]
    }).compileComponents();
  });

  it('should write Fran as a descending ladder: no reps per movement, only the load, title generated', () => {
    init();
    component.setCategory('FOR_TIME');
    component.setStructure('SCHEME');
    component.form.patchValue({minutes: 10});
    pick(0, 1);
    component.addRow();
    pick(1, 2);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelectorAll('input[formControlName="reps"]').length).toBe(0);
    expect(component.extrasOf(0)).toEqual(['LOAD']);
    expect(component.extrasOf(1)).toEqual([]);
    component.form.controls.rows.at(0).patchValue({weight: 43, weightFemale: 29});

    const request = component.buildRequest();
    expect(request).toMatchObject({title: '21-15-9 Thruster / Pull-up', wodType: 'FOR_TIME', structure: 'SCHEME', scoreType: 'TIME',
      timeCapSeconds: 600, repScheme: '21-15-9', ladderStart: null});
    expect(request.movements[0]).toMatchObject({movementId: 1, repsScheme: '21-15-9', weight: 43, weightFemale: 29,
      weightUnit: 'KG', segment: 'MAIN'});
    expect(request.movements[1]).toMatchObject({movementId: 2, repsScheme: '21-15-9', weight: undefined});
  });

  it('should take sets and reps of a strength WOD from its sets field', () => {
    init({defaultFormat: 'FOR_LOAD'});
    expect(component.form.controls.scoreType.value).toBe('WEIGHT');
    component.setSets('5x5');
    pick(0, 3);
    component.form.controls.rows.at(0).patchValue({weight: 100});
    const submitted = vi.fn();
    component.submitted.subscribe(submitted);
    component.onSubmit();

    const request: WodRequest = submitted.mock.calls[0][0];
    expect(request).toMatchObject({title: 'Back Squat 5x5', wodType: 'FOR_LOAD', structure: 'SETS', repScheme: '5x5', carriedLoad: null});
    expect(request.movements[0]).toMatchObject({sets: 5, repsScheme: '5', weight: 100});
  });

  it('should write a For Load line as a percentage of the 1RM, and keep it when editing', () => {
    init({defaultFormat: 'FOR_LOAD'});
    component.setSets('5x3');
    pick(0, 3);
    fixture.detectChanges();
    const input = fixture.nativeElement.querySelector('.percent-input') as HTMLInputElement;
    expect(input).not.toBeNull();
    component.form.controls.rows.at(0).patchValue({percentOfRm: 80});
    expect(component.buildRequest().movements[0]).toMatchObject({sets: 5, repsScheme: '3', percentOfRm: 80, rmReps: 1});

    // A strength EMOM also prescribes a percentage (lot E format profiles); For Load › Max prescribes none
    component.setCategory('EMOM');
    expect(component.buildRequest().movements[0]).toMatchObject({percentOfRm: 80, rmReps: 1});

    const saved = {
      id: 31, title: 'Squat', wodType: 'FOR_LOAD', structure: 'SETS', scoreType: 'WEIGHT', isPublic: false, competition: false,
      repScheme: '5x3', modalities: [], createdAt: '', updatedAt: '',
      movements: [{id: 1, orderIndex: 1, movement: {id: 3, name: 'Back Squat'}, repsScheme: '3', sets: 5, percentOfRm: 85, rmReps: 3}]
    } as unknown as WodResponse;
    init({initial: saved});
    expect(component.buildRequest().movements[0]).toMatchObject({percentOfRm: 85, rmReps: 3});
  });

  it('should pick the measure of each movement and ask reps only where needed (reps per round from Aldebaran)', () => {
    init();
    component.setCategory('AMRAP');
    component.form.patchValue({minutes: 12});
    pick(0, 4);
    component.addRow();
    pick(1, 5);
    component.form.controls.rows.at(0).patchValue({calories: 15});
    component.form.controls.rows.at(1).patchValue({reps: '20', weight: 9, weightFemale: 6, height: 3, heightFemale: 2.7});
    fixture.detectChanges();

    expect(component.measureOfRow(0)).toBe('CALORIES');
    expect(fixture.nativeElement.querySelectorAll('input[formControlName="reps"]').length).toBe(1);
    expect(component.extrasOf(1)).toEqual(['LOAD', 'HEIGHT']);
    const request = component.buildRequest();
    expect(request).toMatchObject({wodType: 'AMRAP', structure: 'ROUNDS', scoreType: 'REPS', timeCapSeconds: 720});
    expect(request.repsPerRound).toBeUndefined();
    expect(request.movements[0]).toMatchObject({calories: 15, repsScheme: undefined});
    expect(request.movements[1]).toMatchObject({repsScheme: '20', heightUnit: 'CENTIMETERS'});
  });

  it('should write Murph: rounds, buy-in and cash-out runs, weight vest', () => {
    init();
    component.setCategory('FOR_TIME');
    component.form.patchValue({rounds: 20, minutes: 60});
    pick(0, 2);
    component.form.controls.rows.at(0).patchValue({reps: '5'});
    // The cash-out goes last, the buy-in first, a new line of the rounds before the cash-out
    component.addRow('BUY_OUT');
    component.addRow('BUY_IN');
    component.addRow();
    expect(component.form.controls.rows.controls.map(r => r.controls.segment.value))
      .toEqual(['BUY_IN', 'MAIN', 'MAIN', 'BUY_OUT']);
    component.removeRow(2);
    pick(0, 6);
    pick(2, 6);
    component.form.controls.rows.at(0).patchValue({distance: 1600});
    component.form.controls.rows.at(2).patchValue({distance: 1600});
    component.form.controls.advanced.patchValue({carriedOn: true});
    component.form.patchValue({carriedLoad: 9, carriedLoadFemale: 6});
    fixture.detectChanges();

    expect(component.measureOfRow(0)).toBe('DISTANCE');
    const headings = [...fixture.nativeElement.querySelectorAll('.segment-heading')] as HTMLElement[];
    expect(headings.map(h => h.dataset['segment'])).toEqual(['BUY_IN', 'MAIN', 'BUY_OUT']);
    const request = component.buildRequest();
    expect(request).toMatchObject({wodType: 'FOR_TIME', structure: 'ROUNDS', scoreType: 'TIME', rounds: 20, timeCapSeconds: 3600,
      carriedLoad: 9, carriedLoadFemale: 6, carriedLoadUnit: 'KG', repScheme: undefined});
    expect(request.movements.map(m => m.segment)).toEqual(['BUY_IN', 'MAIN', 'BUY_OUT']);
    expect(request.movements[0]).toMatchObject({distance: 1600, distanceUnit: 'METERS', repsScheme: undefined});
    expect(request.title).toBe('WOD.QUICK.N_ROUNDS Running / Pull-up / Running');
  });

  it('should write an ascending ladder in reps and a Death by in rounds', () => {
    init();
    component.setCategory('AMRAP');
    component.setStructure('LADDER');
    component.form.patchValue({ladderStart: 3, ladderStep: 3, minutes: 12});
    pick(0, 7);
    expect(component.buildRequest()).toMatchObject({wodType: 'AMRAP', structure: 'LADDER', scoreType: 'REPS', ladderStart: 3,
      ladderStep: 3, repScheme: undefined, title: 'Burpee 3-6-9…'});

    component.setCategory('EMOM');
    component.setStructure('DEATH_BY');
    const request = component.buildRequest();
    expect(request).toMatchObject({wodType: 'EMOM', structure: 'DEATH_BY', scoreType: 'ROUNDS', ladderStart: 1, ladderStep: 1,
      emomInterval: 60, timeCapSeconds: undefined, rounds: null});
    expect(request.movements[0].repsScheme).toBeUndefined();

    // Open 14.2 (D253): a window every 3 minutes, two rounds in each
    component.form.patchValue({everyMinutes: 3, windowRounds: 2, ladderStart: 10, ladderStep: 2});
    expect(component.buildRequest()).toMatchObject({structure: 'DEATH_BY', emomInterval: 180, rounds: 2,
      ladderStart: 10, ladderStep: 2});
  });

  it('should preset a Tabata and turn an EMOM with work / rest into intervals', () => {
    init();
    component.setCategory('TABATA');
    pick(0, 7);
    expect(component.buildRequest()).toMatchObject({wodType: 'TABATA', scoreType: 'REPS', emomRounds: 8,
      workSeconds: 20, restSeconds: 10});

    component.setCategory('EMOM');
    expect(component.buildRequest()).toMatchObject({wodType: 'EMOM', scoreType: 'ROUNDS', emomRounds: 10,
      emomInterval: 60, workSeconds: null});
    component.setStructure('INTERVALS');
    component.form.patchValue({rounds: 5, workSeconds: 180, restSeconds: 60});
    expect(component.buildRequest()).toMatchObject({wodType: 'EMOM', structure: 'INTERVALS', scoreType: 'REPS', emomRounds: 5,
      emomInterval: undefined, workSeconds: 180, restSeconds: 60});
  });

  it('should show equipment, technique and line options without folds', () => {
    init();
    pick(0, 2);
    fixture.detectChanges();
    const blocks = [...fixture.nativeElement.querySelectorAll('.variant-block')] as HTMLElement[];
    expect(blocks.map(b => b.dataset['field'])).toEqual(['equipment', 'techniques']);
    const chips = [...fixture.nativeElement.querySelectorAll('.variant-block [aria-pressed]')] as HTMLButtonElement[];
    chips.find(c => c.textContent?.includes('MOVEMENT.TECHNIQUES.KIPPING'))!.click();
    fixture.detectChanges();
    expect(component.buildRequest().movements[0].techniques).toEqual(['KIPPING']);
    // No "other language": the standard opens from its chip, in the user's language
    expect(fixture.nativeElement.textContent).not.toContain('WOD.EDITOR.OTHER_LANGUAGE');
    (fixture.nativeElement.querySelector('[data-option="STANDARD"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.line-standard')).toBeTruthy();

    // A pull-up takes no load nor height: nothing to unfold (lot E, 5 ter)
    expect(component.extrasOf(0)).toEqual([]);
    // Buy-in / cash-out only on Rounds (the default For Time sub-category) and AMRAP
    expect(fixture.nativeElement.querySelector('#add-buy-in')).toBeTruthy();
    component.setStructure('SINGLE');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#add-buy-in')).toBeNull();
    expect(fixture.nativeElement.querySelector('#add-cash-out')).toBeNull();
  });

  it('should title a WOD with the usual names of its lines', () => {
    movementService.getUsualNames.mockReturnValueOnce(of([
      {movementId: 10, movementName: 'Snatch', category: 'SNATCH', nameEn: 'Snatch', techniques: [], equipment: []},
      {movementId: 10, movementName: 'Snatch', category: 'SNATCH', nameEn: 'Power Snatch', techniques: ['POWER'], equipment: []}
    ]));
    init();
    component.setCategory('FOR_TIME');
    component.setStructure('SCHEME');
    component.onPicked(0, {movementId: 10, movementName: 'Snatch', category: 'SNATCH', nameEn: 'Power Snatch', techniques: ['POWER'], equipment: []});
    expect(component.buildRequest().title).toBe('Power Snatch 21-15-9');
    expect(component.lineTechniques({techniques: ['HANG'], componentTechniques: [{componentOrder: 1, technique: 'POWER'}]}))
      .toEqual(['HANG', '1:POWER']);
  });

  it('should refuse a movement line without movement, and fill a saved WOD back', () => {
    init();
    const submitted = vi.fn();
    component.submitted.subscribe(submitted);
    component.onSubmit();
    expect(submitted).not.toHaveBeenCalled();

    const saved = {
      id: 30, title: 'Back Squat 5x5', wodType: 'FOR_LOAD', structure: 'SETS', scoreType: 'WEIGHT', isPublic: false, competition: false,
      repScheme: '5x5', modalities: [], createdAt: '', updatedAt: '', notesFr: 'Tempo 3-1-1',
      movements: [{id: 1, orderIndex: 1, movement: {id: 3, name: 'Back Squat'}, repsScheme: '5', sets: 5, weight: 100, weightUnit: 'KG'}]
    } as unknown as WodResponse;
    init({initial: saved});
    // The saved title is the generated one: it stays generated (an empty field following the format)
    expect(component.form.getRawValue()).toMatchObject({category: 'FOR_LOAD', structure: 'SETS', sets: '5x5', title: ''});
    expect(component.buildRequest().title).toBe('Back Squat 5x5');
    expect(component.form.controls.rows.at(0).getRawValue()).toMatchObject({movementId: 3, weight: 100, reps: ''});
  });

  it('should keep what the format takes when saving again: line sets, a complex cap, rest, a max effort (5 ter)', () => {
    const accessory = {
      id: 32, title: 'Accessory', wodType: 'FOR_QUALITY', structure: 'MAX', scoreType: 'TIME', isPublic: false, competition: false,
      modalities: [], createdAt: '', updatedAt: '',
      movements: [{id: 1, orderIndex: 1, movement: {id: 2, name: 'Pull-up'}, durationSeconds: 30, sets: 3}]
    } as unknown as WodResponse;
    init({initial: accessory});
    expect(component.form.getRawValue()).toMatchObject({category: 'FOR_QUALITY', structure: 'MAX'});
    expect(component.buildRequest().movements[0].sets).toBe(3);

    const complex = {
      id: 33, title: '21.4', wodType: 'FOR_LOAD', structure: 'COMPLEX', scoreType: 'WEIGHT', isPublic: false, competition: false,
      timeCapSeconds: 420, restSeconds: 120, modalities: [], createdAt: '', updatedAt: '',
      movements: [{id: 1, orderIndex: 1, movement: {id: 10, name: 'Snatch'}, repsScheme: '1', complexGroup: 1},
        {id: 2, orderIndex: 2, movement: {id: 1, name: 'Thruster'}, repsScheme: '1', complexGroup: 1}]
    } as unknown as WodResponse;
    init({initial: complex});
    (component as any).profiles.set({'FOR_LOAD:COMPLEX': {...PROFILES['FOR_LOAD:SETS'], structure: 'COMPLEX',
      scoreTypes: ['WEIGHT', 'NONE'], requiredFields: [], allowedFields: ['TIME_CAP', 'REST'], minLines: 2}});
    fixture.detectChanges();
    expect(component.buildRequest()).toMatchObject({timeCapSeconds: 420, restSeconds: 120});
    expect((fixture.nativeElement as HTMLElement).querySelector('#quick-rest')).not.toBeNull();
  });

  it('should read a former "5 rounds" For Time as Rounds, with its measures, parts and vest', () => {
    const saved = {
      id: 31, title: 'Murph', wodType: 'FOR_TIME', scoreType: 'TIME', isPublic: false, competition: false,
      repScheme: '20 rounds', carriedLoad: 20, carriedLoadFemale: 14, carriedLoadUnit: 'LBS',
      modalities: [], createdAt: '', updatedAt: '',
      movements: [
        {id: 1, orderIndex: 1, movement: {id: 6, name: 'Running'}, distance: 1600, distanceUnit: 'METERS', segment: 'BUY_IN'},
        {id: 2, orderIndex: 2, movement: {id: 2, name: 'Pull-up'}, repsScheme: 'max'}
      ]
    } as unknown as WodResponse;
    init({initial: saved});
    expect(component.form.getRawValue()).toMatchObject({category: 'FOR_TIME', structure: 'ROUNDS', rounds: 20, carriedLoad: 20});
    expect(component.form.controls.rows.at(0).getRawValue()).toMatchObject({measure: 'DISTANCE', segment: 'BUY_IN'});
    expect(component.measureOfRow(1)).toBe('MAX');
    expect(component.buildRequest().movements[1].repsScheme).toBe('max');
  });

  it('should group the lines of a complex and offer the sub-categories of the category', () => {
    init();
    component.setCategory('FOR_LOAD');
    fixture.detectChanges();
    const chips = [...fixture.nativeElement.querySelectorAll('[id^="structure-"]')].map((b: Element) => b.id);
    expect(chips).toEqual(['structure-SETS', 'structure-SCHEME', 'structure-MAX', 'structure-COMPLEX']);

    component.setStructure('COMPLEX');
    component.setComplexSets('5');
    pick(0, 3);
    component.form.controls.rows.at(0).controls.reps.setValue('1');
    component.addRow();
    pick(1, 1);
    component.form.controls.rows.at(1).controls.reps.setValue('2');
    const request = component.buildRequest();
    expect(request).toMatchObject({wodType: 'FOR_LOAD', structure: 'COMPLEX', scoreType: 'WEIGHT'});
    expect(request.repScheme).toBeUndefined();
    expect(request.movements.map(m => m.complexGroup)).toEqual([1, 1]);
    // Each line keeps its reps (1 Power Clean + 2 Front Squats), the complex's sets on every line
    expect(request.movements.map(m => [m.sets, m.repsScheme])).toEqual([[5, '1'], [5, '2']]);
  });

  it('should open the WOD texts from their chips and hide an empty prescription zone (lot E, 5 quinquies)', () => {
    init();
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('#editor-notes')).toBeNull();
    component.openText('notes');
    fixture.detectChanges();
    expect(el.querySelector('#editor-notes')).not.toBeNull();
    component.openTab('movements');
    fixture.detectChanges();
    expect(component.textShown('notes')).toBe(false);
    component.form.controls.tiebreakEn.setValue('Time at the end of round 2');
    expect(component.textShown('tiebreak')).toBe(true);

    pick(0, 3);
    expect(component.prescriptionShown(0)).toBe(true);
    component.setCategory('FOR_LOAD');
    component.setStructure('MAX');
    component.form.controls.rows.at(0).patchValue({measure: 'MAX', weight: null, weightFemale: null, percentOfRm: null});
    expect(component.prescriptionShown(0)).toBe(component.extrasOf(0).length > 0 || component.percentOf(0)
      || component.measureChoicesOf(0).length > 1);
  });

  it('should tidy the lines: empty options close, a new format clears what it does not take (lot E, 5 quinquies)', () => {
    init();
    pick(0, 3);
    const rules = component.rulesOf(0);
    rules.patchValue({repsFemaleOn: true});
    component.openTab('advanced');
    expect(rules.controls.repsFemaleOn.value).toBe(false);

    rules.patchValue({repsFemaleOn: true, repsSchemeFemale: '15', unbroken: true});
    component.addRow();
    expect(rules.controls.repsFemaleOn.value).toBe(true);

    component.setCategory('FOR_LOAD');
    expect(component.showReps(0)).toBe(false);
    expect(rules.getRawValue()).toMatchObject({repsFemaleOn: false, repsSchemeFemale: '', unbroken: false});
    expect(component.buildRequest().movements[0].rules?.repsSchemeFemale ?? null).toBeNull();
  });

  it('should write the sets in dedicated fields and start each sub-category afresh (lot E, 5 quinquies)', () => {
    init();
    component.setCategory('FOR_LOAD');
    expect(component.form.controls.sets.value).toBe('5x5');
    component.setSetsPart('reps', '3');
    expect(component.form.controls.sets.value).toBe('5x3');
    component.setStructure('MAX');
    expect(component.form.controls.sets.value).toBe('1RM');
    component.setRmReps('5');
    expect(component.form.controls.sets.value).toBe('5RM');
    // 5RM never stays when the coach goes to Scheme or Sets
    component.setStructure('SCHEME');
    expect(component.form.controls.sets.value).toBe('5-5-3-3-1');
    component.setCell('sets', 4, '2');
    component.addCell('sets');
    component.removeCell('sets', 0);
    expect(component.form.controls.sets.value).toBe('5-3-3-2-2');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('[data-cells="sets"] .rep-cell').length).toBe(5);
    component.setStructure('SETS');
    expect(component.form.controls.sets.value).toBe('5x5');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#sets-count')).not.toBeNull();
  });

  it('should keep Fran a For Time scheme and read a saved pyramid as a Ladder', () => {
    const pyramid = {
      id: 40, title: 'Pyramid', wodType: 'FOR_TIME', scoreType: 'TIME', isPublic: false, competition: false,
      repScheme: '1-2-3-2-1', modalities: [], createdAt: '', updatedAt: '',
      movements: [{id: 1, orderIndex: 1, movement: {id: 7, name: 'Burpee'}, repsScheme: '1-2-3-2-1'}]
    } as unknown as WodResponse;
    init({initial: pyramid});
    expect(component.form.getRawValue()).toMatchObject({category: 'FOR_TIME', structure: 'LADDER', ladder: '1-2-3-2-1'});
    expect(component.buildRequest()).toMatchObject({wodType: 'FOR_TIME', structure: 'LADDER', repScheme: '1-2-3-2-1'});
  });

  it('should write a team WOD: size, mode and each line in total, by each or together', () => {
    init();
    component.form.controls.team.patchValue({enabled: true, size: 3, mode: 'SPLIT'});
    fixture.detectChanges();
    pick(0, 2);
    component.form.controls.rows.at(0).patchValue({reps: '50', teamSplit: 'EACH'});

    const request = component.buildRequest();
    expect(request).toMatchObject({teamSize: 3, teamMode: 'SPLIT'});
    expect(request.movements[0].teamSplit).toBe('EACH');
    expect(fixture.nativeElement.querySelectorAll('.team-split-select').length).toBe(1);
  });
  it('should offer no team for a program, and send none (Aldebaran refuses it)', () => {
    TestBed.overrideProvider(AccessService, {useValue: {isAdmin: signal(false),
      memberships: signal([{gymId: 7, gymName: 'Prog', gymProgramming: true}])}});
    init({gymId: 7});
    component.form.controls.team.patchValue({enabled: true, size: 2});
    pick(0, 2);
    component.form.controls.rows.at(0).patchValue({reps: '50'});
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('#brn-tabs-label-team')).toBeNull();
    expect(component.buildRequest().teamSize).toBeNull();
  });
  it('should offer no team for a program WOD to an admin who is not a member (told by Aldebaran)', () => {
    TestBed.overrideProvider(AccessService, {useValue: {isAdmin: signal(true), memberships: signal([])}});
    init({initial: {id: 3, title: 'Prog WOD', wodType: 'FOR_TIME', structure: 'SINGLE', scoreType: 'TIME', gymId: 9,
      movements: [], capabilities: {canModify: true, locked: false, canJudge: false, canPublish: true, inProgram: true}} as unknown as WodResponse});
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#brn-tabs-label-team')).toBeNull();
  });
  it('should offer standard kettlebell and dumbbell weights and the three box heights', () => {
    init();
    pick(0, 8);
    component.addRow();
    pick(1, 9);
    component.addRow();
    pick(2, 10);
    fixture.detectChanges();

    // The implied implement is picked at once; the box stays implied, its heights come from the sheet (5 ter)
    expect(component.form.controls.rows.at(0).controls.equipment.value).toEqual(['KETTLEBELL']);
    expect(component.form.controls.rows.at(1).controls.equipment.value).toEqual([]);
    expect(component.loadChoices(0)).toEqual([4, 6, 8, 12, 16, 20, 24, 28, 32, 36, 40, 48]);
    expect(component.heightChoices(1)).toEqual([51, 61, 76]);
    // A barbell snatch keeps a free load, a dumbbell one gets the 2.5 kg steps
    expect(component.loadChoices(2)).toBeNull();
    expect(component.implementsOf(2)).toEqual(['BARBELL', 'DUMBBELL']);
    component.pickImplement(2, 'DUMBBELL');
    expect(component.form.controls.rows.at(2).controls.equipment.value).toEqual(['DUMBBELL']);
    expect(component.loadChoices(2)?.slice(0, 3)).toEqual([2.5, 5, 7.5]);
    // A weight already written stays offered
    component.form.controls.rows.at(0).patchValue({weight: 22});
    expect(component.loadChoices(0)).toContain(22);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('select.load-preset').length).toBe(4);
    expect(fixture.nativeElement.querySelectorAll('select.height-preset').length).toBe(2);
  });

  it('should show on a 5RM Thruster only what it takes: a load, no height, no rep distance, increments or unbroken (5 ter)', () => {
    init();
    component.setCategory('FOR_LOAD');
    component.setStructure('MAX');
    pick(0, 1);
    fixture.detectChanges();
    expect(component.extrasOf(0)).toEqual(['LOAD']);
    expect(component.implementOf(0)).toBe('BARBELL');
    expect(component.advancingOf(0)).toBe(false);
    expect(component.unbrokenShown(0)).toBe(false);
    expect((component as any).incrementsShown()).toBe(false);
    // A box jump shows its box heights; a row its calories first and no load
    component.addRow();
    pick(1, 9);
    component.addRow();
    pick(2, 4);
    expect(component.extrasOf(1)).toEqual(['HEIGHT']);
    component.setCategory('AMRAP');
    expect(component.measureChoicesOf(2)[0]).toBe('CALORIES');
    expect(component.extrasOf(2)).toEqual([]);
  });

  it('should keep the units of a line written in lb when a metric coach edits it (D149)', () => {
    init({initial: {
      id: 3, title: 'Fran', wodType: 'FOR_TIME', structure: 'SCHEME', scoreType: 'TIME', repScheme: '21-15-9',
      isPublic: false, competition: false, modalities: [], createdAt: '', updatedAt: '',
      movements: [{id: 30, orderIndex: 1, movement: {id: 8, name: 'Thruster'}, repsScheme: '21-15-9',
        weight: 95, weightFemale: 65, weightUnit: 'LBS', equipment: [], techniques: []}]
    }});
    expect(component.rowMassLabel(0)).toBe('lb');
    expect(component.buildRequest().movements[0]).toMatchObject({weight: 95, weightFemale: 65, weightUnit: 'LBS'});
  });

  it('should ask the quantities of the Scaled movement once the line changes movement (D317)', () => {
    init();
    pick(0, 6);
    component.form.controls.rows.at(0).patchValue({measure: 'DISTANCE', distance: 400});
    component.toggleScaled();
    // Kept on the RX movement: the RX quantities
    expect(component.scaledMeasures(0)).toMatchObject({distance: true, calories: false, load: false});

    // Run 400 m scaled to a row: still a distance, the rower takes it
    component.scaledOf(0).patchValue({changed: true, movementId: 4, distance: 500, calories: 20});
    component.onScaledPicked(4);
    expect(component.scaledMeasures(0)).toMatchObject({distance: true, calories: false});
    // The calories typed before are not sent: the line asks a distance
    expect(component.buildRequest().movements[0].scaled).toMatchObject({movementId: 4, distance: 500, calories: null});

    // Run scaled to burpees: reps only, the distance is dropped
    component.scaledOf(0).patchValue({movementId: 7, reps: '20'});
    component.onScaledPicked(7);
    expect(component.scaledMeasures(0)).toMatchObject({distance: false, calories: false, duration: false, load: false});
    expect(component.buildRequest().movements[0].scaled).toMatchObject({movementId: 7, repsScheme: '20', distance: null});
  });

  it('should offer a load on a Scaled line whose movement takes one, and a box height on a box jump (D317)', () => {
    init();
    pick(0, 7);
    component.toggleScaled();
    // The kettlebell is implied, never written
    component.scaledOf(0).patchValue({changed: true, movementId: 8, equipment: []});
    component.onScaledPicked(8);
    expect(component.scaledMeasures(0)).toMatchObject({load: true, height: false});
    expect(component.scaledLoadChoices(0)).toContain(16);

    component.scaledOf(0).patchValue({movementId: 9, equipment: ['BOX']});
    component.onScaledPicked(9);
    expect(component.scaledMeasures(0)).toMatchObject({load: false, height: true});

    // A wall ball: its implied medicine ball takes a load, its target a height
    component.scaledOf(0).patchValue({movementId: 5, equipment: []});
    component.onScaledPicked(5);
    expect(component.scaledMeasures(0)).toMatchObject({load: true, height: true});
    expect(component.scaledLoadChoices(0)).toContain(9);
  });

  it('should write the official Scaled version under each line, kept RX by default (D154)', () => {
    init();
    pick(0, 8);
    component.addRow();
    pick(1, 9);
    component.toggleScaled();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('app-scaled-line').length).toBe(2);
    component.scaledOf(0).patchValue({changed: true, movementId: 8, weight: 16});
    const movements = component.buildRequest().movements;
    expect(movements[0].scaled).toMatchObject({movementId: 8, weight: 16, weightUnit: 'KG'});
    expect(movements[1].scaled).toBeNull();

    component.toggleScaled();
    expect(component.buildRequest().movements[0].scaled).toBeNull();
  });

  it('should show six tabs, open the movements tab on a line without movement and save from any tab', () => {
    init();
    const triggers = [...fixture.nativeElement.querySelectorAll('[id^="brn-tabs-label-"]')].map((b: Element) => b.id);
    expect(triggers).toEqual(['brn-tabs-label-wod', 'brn-tabs-label-movements', 'brn-tabs-label-team', 'brn-tabs-label-scaled', 'brn-tabs-label-advanced',
      'brn-tabs-label-preview']);
    const submitted = vi.fn();
    component.submitted.subscribe(submitted);
    component.onSubmit();
    expect(component.tab()).toBe('movements');
    pick(0, 2);
    component.tab.set('team');
    fixture.nativeElement.querySelector('#quick-submit').click();
    expect(submitted).toHaveBeenCalledTimes(1);
  });

  it('should write the lot E model: team composition and relay groups, blocks, line rules (D198)', () => {
    init();
    component.setCategory('AMRAP');
    pick(0, 2);
    component.addRow();
    pick(1, 7);
    component.form.controls.team.patchValue({enabled: true, size: 2, mode: 'YOU_GO_I_GO', compositionImposed: true, men: 1, women: 1,
      relayGroups: true, relayHandover: 'EVERY_ROUND'});
    component.form.controls.team.controls.groups.push(teamGroupForm({size: 1, men: 1}));
    component.form.controls.team.controls.groups.push(teamGroupForm({size: 1, women: 1}));
    component.form.controls.advanced.patchValue({blocksOn: true, blocksRepeat: true, partitioned: true, timeGainOn: true, timeGainMinutes: 4});
    component.form.controls.advanced.controls.blocks.push(blockForm({rounds: 2}));
    component.form.controls.advanced.controls.blocks.push(blockForm({timeCapSeconds: 240}));
    component.rulesOf(0).patchValue({blockIndex: 1, groupIndex: 1, unbroken: true, cutoffSeconds: 480, repsIncrement: 2});
    component.rulesOf(1).patchValue({blockIndex: 2, groupIndex: 2, repsFemaleOn: true, repsSchemeFemale: '15'});

    const request = component.buildRequest();
    expect(request.rules).toMatchObject({teamMen: 1, teamWomen: 1, relayHandover: 'EVERY_ROUND', blocksRepeat: true, partitioned: true,
      timeGainSeconds: 240, scoreMode: 'NORMAL'});
    expect(request.blocks).toEqual([{blockIndex: 1, rounds: 2, timeCapSeconds: null, restAfterSeconds: null},
      {blockIndex: 2, rounds: null, timeCapSeconds: 240, restAfterSeconds: null}]);
    expect(request.teamGroups).toEqual([{groupIndex: 1, size: 1, men: 1, women: null}, {groupIndex: 2, size: 1, men: null, women: 1}]);
    expect(request.movements[0].rules).toMatchObject({blockIndex: 1, groupIndex: 1, unbroken: true, cutoffSeconds: 480, repsIncrement: 2});
    expect(request.movements[1].rules).toMatchObject({blockIndex: 2, groupIndex: 2, repsSchemeFemale: '15'});

    // Functions turned off send nothing
    component.form.controls.team.patchValue({enabled: false});
    component.form.controls.advanced.patchValue({blocksOn: false});
    const off = component.buildRequest();
    expect(off.blocks).toEqual([]);
    expect(off.teamGroups).toEqual([]);
    expect(off.rules).toMatchObject({teamMen: null, blocksRepeat: false});
    expect(off.movements[0].rules).toMatchObject({blockIndex: null, groupIndex: null});
  });

  it('should keep what it does not show: WOD rules, line fields, texts of both languages', () => {
    const saved = {
      id: 50, title: '18.2a', wodType: 'FOR_LOAD', structure: 'MAX', scoreType: 'WEIGHT', isPublic: true, competition: false,
      repScheme: '1RM', repMax: 1, category: 'GIRLS', notesFr: 'Barre au sol', notesEn: 'Bar on the floor', tiebreakEn: 'Time',
      modalities: [], createdAt: '', updatedAt: '',
      rules: {followsWodId: 9, followsSharedCap: true, restAsNeeded: true, standardEn: 'Full extension'},
      movements: [{id: 1, orderIndex: 1, movement: {id: 10, name: 'Snatch'}, repsScheme: '1', distance: 1, distanceUnit: 'MILES',
        length: 25, lengthUnit: 'FEET', notesEn: 'Squat or power', rules: {partnerHoldLine: 2, unbroken: true},
        positionValues: [{position: 1, field: 'REPS', value: 3}]}]
    } as unknown as WodResponse;
    init({initial: saved});
    const request = component.buildRequest();
    expect(request).toMatchObject({category: 'GIRLS', isPublic: true, repMax: 1, notesFr: 'Barre au sol', notesEn: 'Bar on the floor',
      tiebreakEn: 'Time'});
    expect(request.rules).toMatchObject({followsWodId: 9, followsSharedCap: true, standardEn: 'Full extension'});
    // Rest as needed is a field of the formats with a rest (D244): a max test has none
    expect(request.rules?.restAsNeeded).toBe(false);
    expect(request.movements[0]).toMatchObject({length: 25, lengthUnit: 'FEET', notesEn: 'Squat or power',
      positionValues: [{position: 1, field: 'REPS', value: 3}]});
    // The partner hold is a team field (D244): this WOD has no team
    expect(request.movements[0].rules).toMatchObject({partnerHoldLine: null, unbroken: true});
    // The linked WOD's title is fetched for the Advanced tab
    expect(component.form.controls.advanced.controls.followsTitle.value).toBe('18.2');
  });

  it('should edit the fields of lot E bis: women\'s cap and distance, implement, partner hold, tie by the WOD followed', () => {
    const saved = {
      id: 52, title: 'Team Run', wodType: 'FOR_TIME', structure: 'CHIPPER', scoreType: 'TIME', isPublic: false, competition: false,
      timeCapSeconds: 600, teamSize: 4, teamMode: 'SYNCHRO', modalities: [], createdAt: '', updatedAt: '',
      rules: {timeCapSecondsFemale: 720, followsWodId: 9, followsTiebreak: true},
      movements: [{id: 1, orderIndex: 1, movement: {id: 6, name: 'Running'}, distance: 800, distanceUnit: 'METERS',
        rules: {distanceFemale: 400, athletesOnImplement: 4, partnerHoldLine: 2}}]
    } as unknown as WodResponse;
    init({initial: saved});
    expect(component.form.controls.minutesFemale.value).toBe(12);
    const request = component.buildRequest();
    expect(request.rules).toMatchObject({timeCapSecondsFemale: 720, followsWodId: 9, followsTiebreak: true});
    expect(request.movements[0].rules).toMatchObject({distanceFemale: 400, athletesOnImplement: 4, partnerHoldLine: 2});

    // Without a team or a distance, these fields are not sent
    component.form.controls.team.patchValue({enabled: false});
    component.form.controls.advanced.patchValue({followsOn: false});
    const solo = component.buildRequest();
    expect(solo.rules?.followsTiebreak).toBe(false);
    expect(solo.movements[0].rules).toMatchObject({distanceFemale: 400, athletesOnImplement: null, partnerHoldLine: null});
  });

  it('should keep rest as needed on a format with a rest (D244)', () => {
    const saved = {
      id: 53, title: 'Back Squat', wodType: 'FOR_LOAD', structure: 'SETS', scoreType: 'WEIGHT', isPublic: false, competition: false,
      repScheme: '5x5', modalities: [], createdAt: '', updatedAt: '', rules: {restAsNeeded: true},
      movements: [{id: 1, orderIndex: 1, movement: {id: 10, name: 'Snatch'}, repsScheme: '5'}]
    } as unknown as WodResponse;
    init({initial: saved});
    (component as unknown as {profiles: {set: (p: unknown) => void}}).profiles.set(PROFILES);
    expect(component.buildRequest().rules?.restAsNeeded).toBe(true);
  });

  it('should keep a line distance in its unit (1 mile stays 1 mile)', () => {
    const saved = {
      id: 51, title: 'Run', wodType: 'FOR_TIME', structure: 'SINGLE', scoreType: 'TIME', isPublic: false, competition: false,
      modalities: [], createdAt: '', updatedAt: '',
      movements: [{id: 1, orderIndex: 1, movement: {id: 6, name: 'Running'}, distance: 1, distanceUnit: 'MILES'}]
    } as unknown as WodResponse;
    init({initial: saved});
    expect(component.buildRequest().movements[0]).toMatchObject({distance: 1, distanceUnit: 'MILES'});
  });

  it('should gather the points to check with a red dot on their tab, never blocking', async () => {
    vi.useFakeTimers();
    try {
      init();
      pick(0, 2);
      component.form.controls.rows.at(0).patchValue({reps: 'abc'});
      component.addRow();
      component.form.controls.team.patchValue({enabled: true, size: 3, relayGroups: true});
      component.form.controls.team.controls.groups.push(teamGroupForm({size: 1}));
      vi.advanceTimersByTime(500);
      fixture.detectChanges();
      const keys = component.warnings().map(w => w.key);
      expect(keys).toEqual(expect.arrayContaining(['WOD.EDITOR.WARNINGS.NO_MOVEMENT', 'WOD.EDITOR.WARNINGS.UNREADABLE',
        'WOD.EDITOR.WARNINGS.GROUP_SIZES', 'WOD.EDITOR.WARNINGS.EMPTY_GROUP']));
      const dots = [...fixture.nativeElement.querySelectorAll('[data-slot="tab-warning"]')]
        .map((d: Element) => d.closest('button')?.id);
      expect(dots).toEqual(['brn-tabs-label-movements', 'brn-tabs-label-team']);
    } finally {
      vi.useRealTimers();
    }
  });

  it('should preview the WOD as written, with the catalogue names and the Scaled lines', () => {
    init();
    pick(0, 2);
    component.toggleScaled();
    component.rulesOf(0).patchValue({scaledOnly: true});
    const preview = component.preview();
    expect(preview.movements[0]).toMatchObject({movement: {id: 2, name: 'Pull-up'}, rules: {scaledOnly: true}});
  });

  it('should preview what Aldebaran reads (usual names), and show its refusal', async () => {
    TestBed.overrideComponent(WodEditorComponent, {remove: {imports: [WodWhiteboardComponent]}, add: {imports: [FakeWhiteboardComponent]}});
    vi.useFakeTimers();
    try {
      init();
      pick(0, 2);
      previewWod.mockReturnValueOnce(of({wod: {title: 'Served', movements: [{id: 1, orderIndex: 1, movement: {id: 2, name: 'Pull-up'},
        display: {usualNameEn: 'Back Squat'}}]}, advisories: [{code: 'SCALED_SAME_AS_RX', line: 1}]}));
      component.tab.set('preview');
      fixture.detectChanges();
      vi.advanceTimersByTime(400);
      expect(previewWod).toHaveBeenCalledTimes(1);
      expect(component.preview().title).toBe('Served');
      // Aldebaran's points to check join the editor's, on the tab where they are fixed (audit § 8)
      expect(component.warnings()).toContainEqual({tab: 'scaled', key: 'WOD.EDITOR.WARNINGS.ADVISORIES.SCALED_SAME_AS_RX', params: {line: 1}});

      previewWod.mockReturnValueOnce(throwError(() => new HttpErrorResponse({status: 400, error: {detail: 'Une seule ligne'}})));
      component.form.patchValue({title: 'Other'});
      fixture.detectChanges();
      vi.advanceTimersByTime(400);
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('#editor-refusal')?.textContent).toContain('Une seule ligne');
      expect(component.preview().title).toBe('Other');
      expect(component.warnings().some(w => w.key.includes('ADVISORIES'))).toBe(false);
    } finally {
      vi.useRealTimers();
    }
  });

  it('should tell which public WOD the preview reads as, and offer to borrow it in a session (A12)', () => {
    TestBed.overrideComponent(WodEditorComponent, {remove: {imports: [WodWhiteboardComponent]}, add: {imports: [FakeWhiteboardComponent]}});
    vi.useFakeTimers();
    try {
      init();
      pick(0, 2);
      previewWod.mockReturnValueOnce(of({wod: {title: 'Mon Fran', movements: []}, advisories: [], benchmark: {id: 139, title: 'Fran'}}));
      component.tab.set('preview');
      fixture.detectChanges();
      vi.advanceTimersByTime(400);
      fixture.detectChanges();
      const note: HTMLElement = fixture.nativeElement.querySelector('#editor-benchmark');
      expect(note.textContent).toContain('Fran');
      expect(note.querySelector('a')?.getAttribute('href')).toBe('/wods/139');
      expect(fixture.nativeElement.querySelector('#borrow-benchmark')).toBeNull();

      fixture.componentRef.setInput('offerBorrow', true);
      fixture.detectChanges();
      let borrowed: unknown = null;
      component.borrowBenchmark.subscribe(b => borrowed = b);
      fixture.nativeElement.querySelector('#borrow-benchmark').click();
      expect(borrowed).toEqual({id: 139, title: 'Fran'});
    } finally {
      vi.useRealTimers();
    }
  });

  it('should score sets of several movements as a total, never by their best set (4.2)', () => {
    init();
    (component as unknown as {profiles: {set: (p: unknown) => void}}).profiles.set(PROFILES);
    component.setCategory('FOR_LOAD');
    component.setStructure('SETS');
    pick(0, 3);
    fixture.detectChanges();
    expect(component.buildRequest().scoreType).toBe('WEIGHT');
    component.addRow();
    pick(1, 1);
    fixture.detectChanges();
    expect(component.buildRequest().scoreType).toBe('LOAD');
  });

  it('should write distances per round, the WOD standard and a Scaled standard (D198)', () => {
    init();
    component.setCategory('FOR_TIME');
    component.form.patchValue({rounds: 3});
    pick(0, 6);
    fixture.detectChanges();
    const row = component.form.controls.rows.at(0);
    row.patchValue({measure: 'DISTANCE', distance: null});
    expect(component.distanceRoundsOf(0)).toBe(true);
    row.controls.rules.patchValue({distanceScheme: '200-400-600', scaledStandardEn: 'Walk allowed', scaledStandardFr: ''});
    component.form.patchValue({standardEn: 'Run outside', standardFr: ''});

    const request = component.buildRequest();
    expect(request.movements[0]).toMatchObject({distance: 200, distanceUnit: 'METERS'});
    expect(request.movements[0].rules).toMatchObject({distanceScheme: '200-400-600', scaledStandardEn: 'Walk allowed'});
    expect(request.rules).toMatchObject({standardEn: 'Run outside', standardFr: null});

    // A format without rounds drops the distances per round
    component.setStructure('SINGLE');
    expect(component.distanceRoundsOf(0)).toBe(false);
    expect(component.buildRequest().movements[0].rules?.distanceScheme ?? null).toBeNull();
  });

  it('should send an EMOM in rotation, never with a single line or outside EMOM (10.4)', () => {
    init();
    component.setCategory('EMOM');
    pick(0, 2);
    component.addRow();
    pick(1, 3);
    component.form.patchValue({rotating: true});
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('#emom-rotating')).not.toBeNull();
    expect(component.buildRequest().rules?.rotating).toBe(true);

    component.setCategory('AMRAP');
    expect(component.buildRequest().rules?.rotating).toBe(false);
  });

  it('should search only the WODs the WOD may follow: public ones and its box (7.7)', () => {
    vi.useFakeTimers();
    try {
      init({gymId: 300});
      const advanced = fixture.debugElement.query(By.directive(EditorAdvancedComponent)).componentInstance as EditorAdvancedComponent;
      advanced.search('18.2');
      vi.advanceTimersByTime(400);
      expect(getWods).toHaveBeenCalledWith({search: '18.2', scope: 'LINKABLE', gymId: 300}, 0, 8, expect.anything());
    } finally {
      vi.useRealTimers();
    }
  });

  it('should give back a calories score once a line counts calories (review)', () => {
    init();
    (component as any).profiles.set({'FOR_TIME:CHIPPER': {...PROFILES['FOR_TIME:CHIPPER'], scoreTypes: ['TIME', 'CALORIES']}});
    component.setCategory('FOR_TIME');
    component.setStructure('CHIPPER');
    fixture.detectChanges();
    component.form.controls.scoreType.setValue('CALORIES');
    pick(0, 2);
    fixture.detectChanges();
    expect(component.form.controls.scoreType.value).toBe('TIME');

    component.addRow();
    pick(1, 4);
    fixture.detectChanges();
    expect(component.form.controls.scoreType.value).toBe('CALORIES');
  });

  it('should drop a waiting score type the coach replaced (review)', () => {
    init();
    (component as any).profiles.set({'FOR_TIME:CHIPPER': {...PROFILES['FOR_TIME:CHIPPER'], scoreTypes: ['TIME', 'REPS', 'CALORIES']}});
    component.setCategory('FOR_TIME');
    component.setStructure('CHIPPER');
    component.form.controls.scoreType.setValue('CALORIES');
    pick(0, 2);
    fixture.detectChanges();
    component.form.controls.scoreType.setValue('REPS');
    component.addRow();
    pick(1, 4);
    fixture.detectChanges();
    expect(component.form.controls.scoreType.value).toBe('REPS');
  });

  it('should rewrite an unreadable duration as empty (review)', () => {
    init();
    pick(0, 2);
    const input = document.createElement('input');
    input.value = '2min';
    component.setDuration(0, input.value, input);
    expect(input.value).toBe('');
    input.value = '90';
    component.setDuration(0, input.value, input);
    expect(input.value).toBe('1:30');
  });

  it('should write a line distance in its unit, a duration as m:ss and a % of an N RM (2.5-2.7)', () => {
    init();
    pick(0, 6);
    const row = component.form.controls.rows.at(0);
    row.patchValue({measure: 'DISTANCE', distance: 1, distanceUnit: 'MILES'});
    expect(component.buildRequest().movements[0]).toMatchObject({distance: 1, distanceUnit: 'MILES'});

    row.patchValue({measure: 'TIME'});
    component.setDuration(0, '2:30');
    expect(row.controls.durationSeconds.value).toBe(150);
    expect(component.clock(150)).toBe('2:30');
    component.setDuration(0, '45');
    expect(row.controls.durationSeconds.value).toBe(45);
    component.setDuration(0, 'abc');
    expect(row.controls.durationSeconds.value).toBeNull();

    row.patchValue({measure: 'REPS', reps: '5', percentOfRm: 80, rmReps: 3});
    expect(component.buildRequest().movements[0]).toMatchObject({percentOfRm: 80, rmReps: 3});
  });

  it('should offer the wall ball targets and keep line splits that fit the team mode (2.9, 6.3)', () => {
    init();
    pick(0, 5);
    expect(component.heightChoices(0)).toEqual([244, 274, 305]);
    component.form.controls.team.patchValue({enabled: true, size: 2, mode: 'SYNCHRO'});
    component.form.controls.rows.at(0).controls.teamSplit.setValue('EACH');
    fixture.detectChanges();
    expect(component.form.controls.rows.at(0).controls.teamSplit.value).toBe('TOTAL');
    expect((component as unknown as {teamSplitChoices: () => string[]}).teamSplitChoices()).toEqual(['TOTAL', 'TOGETHER']);
  });

  it('should ask a shuttle length, a per-bell load, the men / women split only with a mixed team (2.10, 2.11, 3.7)', () => {
    init();
    pick(0, 6);
    const row = component.form.controls.rows.at(0);
    row.controls.techniques.setValue(['SHUTTLE']);
    expect(component.isShuttle(0)).toBe(true);
    component.setShuttleLength(0, '25');
    component.setShuttleUnit(0, 'FEET');
    expect(component.buildRequest().movements[0]).toMatchObject({length: 25, lengthUnit: 'FEET'});
    component.setShuttleLength(0, '');
    expect(component.buildRequest().movements[0].length).toBeUndefined();

    pick(0, 8);
    expect(component.perBell(0)).toBe(true);

    component.form.controls.team.patchValue({enabled: true, size: 2, men: 1, women: 1});
    expect((component as unknown as {teamMixed: () => boolean}).teamMixed()).toBe(true);
    component.form.controls.team.patchValue({men: null, women: null});
    expect((component as unknown as {teamMixed: () => boolean}).teamMixed()).toBe(false);
  });

  it('should show and send only the Scaled format fields of the format (5.4)', () => {
    init();
    (component as unknown as {profiles: {set: (p: unknown) => void}}).profiles.set(PROFILES);
    component.setCategory('FOR_LOAD');
    component.setStructure('SETS');
    pick(0, 3);
    component.toggleScaled();
    component.form.controls.scaledFormat.patchValue({rounds: 3, timeCapMinutes: 10, repScheme: '15-12-9'});
    expect(component.buildRequest().rules).toMatchObject({scaledRounds: null, scaledTimeCapSeconds: null, scaledRepScheme: null});
  });

  it('should title a timed format first: AMRAP 20, Death by (4.5)', () => {
    init();
    component.setCategory('AMRAP');
    component.setStructure('ROUNDS');
    pick(0, 7);
    component.form.patchValue({minutes: 20});
    expect(component.buildRequest().title).toBe('AMRAP 20 Burpee');
    component.setCategory('EMOM');
    component.setStructure('DEATH_BY');
    expect(component.buildRequest().title).toContain('Burpee');
    expect(component.buildRequest().title).not.toMatch(/^EMOM/);
  });

  it('should offer only what the format takes (profiles of Aldebaran): an N RM line has no measure nor load', () => {
    init();
    (component as unknown as {profiles: {set: (p: unknown) => void}}).profiles.set(PROFILES);
    component.setCategory('FOR_LOAD');
    component.setStructure('MAX');
    component.setSets('5RM');
    pick(0, 3);
    component.form.controls.rows.at(0).patchValue({weight: 100, percentOfRm: 80});
    fixture.detectChanges();
    const row = fixture.nativeElement.querySelector('#editor-rows li, ol li') as HTMLElement;
    expect(row.querySelector('.measure-select')).toBeNull();
    expect(row.querySelector('.percent-input')).toBeNull();
    // No team tab in For Load › Sets (a team max exists), no family for a coach
    component.setStructure('SETS');
    fixture.detectChanges();
    const tabs = [...fixture.nativeElement.querySelectorAll('[id^="brn-tabs-label-"]')].map((b: Element) => b.id);
    expect(tabs).not.toContain('brn-tabs-label-team');
    expect(fixture.nativeElement.querySelector('#editor-family')).toBeNull();
    component.setStructure('MAX');
    component.setSets('5RM');

    const request = component.buildRequest();
    expect(request).toMatchObject({scoreType: 'WEIGHT', repMax: 5});
    expect(request.movements[0]).toMatchObject({repsScheme: '5', sets: undefined, weight: undefined, percentOfRm: null});

    // A Tabata line is a max
    component.setCategory('TABATA');
    expect(component.form.controls.rows.at(0).controls.measure.value).toBe('MAX');
    expect(component.buildRequest().scoreType).toBe('REPS');
  });
});
