import {NgTemplateOutlet} from '@angular/common';
import {ChangeDetectionStrategy, Component, computed, DestroyRef, effect, inject, input, OnInit, output, signal, untracked} from '@angular/core';
import {takeUntilDestroyed, toObservable, toSignal} from '@angular/core/rxjs-interop';
import {HttpContext, HttpErrorResponse} from '@angular/common/http';
import {catchError, combineLatest, debounceTime, distinctUntilChanged, filter, map, of, switchMap, tap} from 'rxjs';
import {FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators} from '@angular/forms';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {NgIcon, provideIcons} from '@ng-icons/core';
import {HlmButton} from '@spartan-ng/helm/button';
import {HlmInput} from '@spartan-ng/helm/input';
import {HlmTextarea} from '@spartan-ng/helm/textarea';
import {HlmTabsImports} from '@spartan-ng/helm/tabs';
import {BalanceService} from '../../../api/aldebaran/services/balance.service';
import {BYPASS_LOADER} from '../../../core/interceptors/loading.interceptor';
import {WodWhiteboardComponent} from '../wod-whiteboard/wod-whiteboard.component';
import {EditorTeamComponent} from './editor-team/editor-team.component';
import {EditorAdvancedComponent} from './editor-advanced/editor-advanced.component';
import {LineOptionsComponent} from './line-options/line-options.component';
import {
  advancedForm,
  advisoryWarning,
  blocksRequest,
  EDITOR_TABS,
  EditorTab,
  editorWarnings,
  LineRulesForm,
  lineRulesForm,
  lineRulesRequest,
  scaledFormatForm,
  teamForm,
  teamGroupsRequest,
  wodRulesRequest
} from './wod-editor.form';
import {MovementService} from '../../../api/aldebaran/services/movement.service';
import {WodService} from '../../../api/aldebaran/services/wod.service';
import {MovementReferenceData, MovementResponse, MovementSummaryResponse, UsualNameOption} from '../../../api/aldebaran/models/movement.model';
import {WodMovementRequest,
  WodMovementResponse,
  WodRequest,
  WodResponse,
  PositionValue,
  TeamSplit,
  WodRules,
  FormatProfile,
  FormatField,
  WodSegment,
  ComponentTechnique,
  ImplementSizes,
  WodAdvisory, WodBenchmark} from '../../../api/aldebaran/models/wod.model';
import {ScaledLineComponent, ScaledLineForm, scaledLineGroup, scaledLineRequest, ScaledMeasures} from '../scaled-line/scaled-line.component';
import {UnitService} from '../../../core/services/unit.service';
import {AccessService} from '../../../core/services/access.service';
import {allows, fitProfile, measuresOf, profileOf, scoreOptions} from './format-profile';
import {
  defaultImplement,
  fitsImplement,
  gearChoices,
  implementChoices,
  implementOfLine,
  implementOptional,
  heightApplies,
  holdsLoad,
  LineFacts,
  lineMeasures,
  takesLoad,
  requiresEquipment,
  techniqueChoices
} from './movement-line';
import {boardName} from '../movement-board-name';
import {MovementComboboxComponent, usualNameOf} from '../../../shared/component/movement-combobox/movement-combobox.component';
import {toggleVariant, VariantPickerComponent} from '../../../shared/component/variant-picker/variant-picker.component';
import {NativeSelectDirective} from '../../../shared/component/native-select/native-select.directive';
import {
  ALL_EXTRAS,
  Implement,
  loadPresets,
  withCurrent,
  Extra,
  ladderValues,
  Measure,
  MEASURES,
  monotone,
  parseSets,
  roundsOf,
  scoreTypeOf,
  STRUCTURES,
  CATEGORIES,
  timed,
  WodCategory,
  withSegments,
  withSets
} from './wod-editor.utils';

import {heroArrowDown, heroArrowUp, heroClipboardDocumentList, heroEye, heroPlus, heroTrash, heroUserGroup} from '@ng-icons/heroicons/outline';
import {hugeChartDecrease, hugeDumbbell01, hugeSlidersHorizontal} from '@ng-icons/huge-icons';
const SCORE_TYPES = ['TIME', 'ROUNDS', 'REPS', 'WEIGHT', 'LOAD', 'CALORIES', 'DISTANCE', 'NONE'];
/** Values suggested per format (a tap fills the field). */
const LADDER_HINTS = ['21-15-9', '15-12-9', '10-9-8-7-6-5-4-3-2-1', '50-40-30-20-10'];
const PYRAMID_HINTS = ['1-2-3-4-5-4-3-2-1', '5-10-15-10-5'];
// Models only where typing is long: a scheme of reps per set (lot E, 5 quinquies: every other format has dedicated fields)
const SETS_HINTS: Record<string, string[]> = {SCHEME: ['5-5-3-3-1', '3-3-3-3-3', '1-1-1']};
// What a For Load / For Quality sub-category starts with, so a value never leaks from another one (5RM in Sets)
const SETS_DEFAULTS: Record<string, string> = {SETS: '5x5', SCHEME: '5-5-3-3-1', MAX: '1RM', COMPLEX: '5', PRACTICE: '3x10'};

/** How the sets of a strength or skill piece are written: sets × reps, reps per set, an N RM, or sets of a complex. */
/** A WOD text opened by its chip. */
export type WodText = 'notes' | 'description' | 'tiebreak' | 'standard';

export type SetsMode = 'SETS' | 'CELLS' | 'RM' | 'COMPLEX';

/** The reps of a scheme as cells ("5-5-3" → ['5', '5', '3']; an empty cell stays empty while typed). */
export function cellsOf(text: string): string[] {
  return text.trim() === '' ? [''] : text.split('-').map(c => c.trim());
}
const SEGMENTS: WodSegment[] = ['BUY_IN', 'MAIN', 'BUY_OUT'];

type VariantField = 'equipment' | 'techniques';

type MovementRow = FormGroup<{
  movementId: FormControl<number | null>;
  measure: FormControl<Measure>;
  reps: FormControl<string>;
  distance: FormControl<number | null>;
  calories: FormControl<number | null>;
  caloriesFemale: FormControl<number | null>;
  durationSeconds: FormControl<number | null>;
  weight: FormControl<number | null>;
  weightFemale: FormControl<number | null>;
  height: FormControl<number | null>;
  heightFemale: FormControl<number | null>;
  equipment: FormControl<string[]>;
  techniques: FormControl<string[]>;
  componentTechniques: FormControl<ComponentTechnique[]>;
  segment: FormControl<WodSegment>;
  teamSplit: FormControl<TeamSplit>;
  // For Load: load as a percentage of the RM of rmReps reps (1RM unless set elsewhere)
  percentOfRm: FormControl<number | null>;
  rmReps: FormControl<number | null>;
  // Units of the line's load and height: the line's own when edited (a WOD written in lb stays in lb, D149),
  // the user's for a new line
  weightUnit: FormControl<string>;
  heightUnit: FormControl<string>;
  // The line in the official Scaled version (lot S, D154)
  scaled: ScaledLineForm;
  // Unit of the distance: the line's own when edited (1 mile stays 1 mile), metres for a new line
  distanceUnit: FormControl<string>;
  // Lot E: line rules, values per position (kept as they were), complex group and per-line sets kept
  rules: LineRulesForm;
  positionValues: FormControl<PositionValue[]>;
  // Line fields the editor does not show, kept as they were (shuttle length, line notes, complex group...)
  kept: FormControl<KeptLine>;
}>;

/** Fields of a line the editor does not show. */
type KeptLine = Pick<WodMovementRequest, 'sets' | 'length' | 'lengthUnit' | 'durationDisplayUnit' | 'notesEn' | 'notesFr' | 'complexGroup'>;

/**
 * The WOD editor (lot E, D198, mockup v4), one for everyone (coaches, athletes, admins; rights decided by
 * Aldebaran): tabs WOD · Movements · Team · Scaled · Advanced · Preview, saved from any tab. The WOD tab picks
 * the category (For Time, AMRAP, EMOM, Tabata, For Load, For Quality) then its sub-category, which brings the
 * usual score type and the few structure fields it needs (the rep scheme is generated, never typed freely),
 * with the title, the family (Girls, Hero...) and the texts (the user's language first). Each movement line has
 * a quantity measure chosen from its catalogue movement, the load / height it usually needs, folded equipment
 * and technique and folded "More options" (line rules). The team, the official Scaled version and the rare
 * functions (blocks, carried load, partition, time gained, linked WOD, score modes) have their own tabs; the
 * preview shows the whiteboard and the points to check (never blocking). Rules the editor does not show are
 * kept as they were. Content projected with `[publication]` goes in the WOD tab (box, public, competition).
 * Hands the `WodRequest` back (`submitted`); the caller saves it.
 */
@Component({
  viewProviders: [provideIcons({heroArrowDown, heroArrowUp, heroClipboardDocumentList, heroEye, heroPlus, heroTrash, heroUserGroup,
    hugeChartDecrease, hugeDumbbell01, hugeSlidersHorizontal})],
  selector: 'app-wod-editor',
  standalone: true,
  imports: [ReactiveFormsModule, NgTemplateOutlet, TranslatePipe, NgIcon, HlmButton, HlmInput, HlmTextarea, MovementComboboxComponent, VariantPickerComponent,
    NativeSelectDirective, ScaledLineComponent, HlmTabsImports, EditorTeamComponent, EditorAdvancedComponent, LineOptionsComponent,
    WodWhiteboardComponent],
  templateUrl: './wod-editor.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class WodEditorComponent implements OnInit {
  // --- INJECTIONS ---
  private readonly movementService = inject(MovementService);
  private readonly wodService = inject(WodService);
  private readonly unitService = inject(UnitService);
  private readonly translate = inject(TranslateService);
  private readonly balanceService = inject(BalanceService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly accessService = inject(AccessService);

  // --- STATE (SIGNALS & VARIABLES) ---
  /** WOD to edit (a block's own WOD), or null for a new one. */
  readonly initial = input<WodResponse | null>(null);
  /** Category of a new WOD (e.g. FOR_LOAD for a Skill block). */
  readonly defaultFormat = input('FOR_TIME');
  /** The box the WOD belongs to (null: personal), for the WODs it may follow; unset: the initial WOD's. */
  readonly gymId = input<number | null | undefined>(undefined);
  protected readonly linkGymId = computed(() => this.gymId() !== undefined ? this.gymId() ?? null : this.initial()?.gymId ?? null);
  /** Label of the save button ("Done" in a session, "Save" on the WOD page). */
  readonly submitLabel = input('SESSION.FORM.WOD_DONE');
  readonly busy = input(false);
  readonly submitted = output<WodRequest>();
  readonly cancelled = output<void>();
  /** In a session: the preview offers to borrow the public WOD this one reads as (A12) instead of writing a copy. */
  readonly offerBorrow = input(false);
  readonly borrowBenchmark = output<WodBenchmark>();

  protected readonly categories = CATEGORIES;
  protected readonly scoreTypes = SCORE_TYPES;
  protected readonly measures = MEASURES;
  protected readonly ladderHints = LADDER_HINTS;
  protected readonly pyramidHints = PYRAMID_HINTS;
  protected readonly movements = signal<MovementSummaryResponse[]>([]);
  protected readonly usualNames = signal<UsualNameOption[]>([]);
  protected readonly referenceData = signal<MovementReferenceData | null>(null);
  /** Full movements (allowed variants), loaded when picked. */
  private readonly details = signal<Record<number, MovementResponse>>({});
  protected readonly showScoreType = signal(false);
  protected readonly tabs = EDITOR_TABS;
  protected readonly tabIcons: Record<EditorTab, string> = {
    wod: 'heroClipboardDocumentList', movements: 'hugeDumbbell01', team: 'heroUserGroup', scaled: 'hugeChartDecrease',
    advanced: 'hugeSlidersHorizontal', preview: 'heroEye'
  };
  readonly tab = signal<EditorTab>('wod');
  /** Bumped on every form change: the child tabs are OnPush and read the form. */
  protected readonly revision = signal(0);
  /** Bumped when the lines are tidied (format, tab or line changed): line options opened but empty close. */
  protected readonly collapse = signal(0);
  /** WOD texts, each opened by its "+" chip (notes, description, tie-break, standard), closed again when left empty. */
  protected readonly texts: WodText[] = ['notes', 'description', 'tiebreak', 'standard'];
  protected readonly textLabels: Record<WodText, string> = {
    notes: 'WOD.QUICK.NOTES', description: 'WOD.FIELDS.DESCRIPTION', tiebreak: 'WOD.FIELDS.TIEBREAK',
    standard: 'WOD.EDITOR.WOD_STANDARD'
  };
  private readonly openedTexts = signal<ReadonlySet<WodText>>(new Set());
  /** WOD families (Girls, Hero, Open...), from Aldebaran's reference data: the admin's (catalog WODs, D200). */
  protected readonly families = signal<string[]>([]);
  protected readonly isAdmin = this.accessService.isAdmin;
  /** What makes sense in each format (Aldebaran's format profiles, lot E phase 5 bis). */
  private readonly profiles = signal<Record<string, FormatProfile> | null>(null);
  /** The title still follows the format and the movements until the writer types one (an empty field). */
  private pendingAutoTitle: string | null = null;
  /** The score type the coach picked and the lines do not take yet (calories before the Row line): restored then. */
  private wantedScore: string | null = null;
  private forcingScore = false;
  /** Per line: true when the weekly balance cannot read its text (D121, warning only). */
  private readonly unreadable = signal<boolean[]>([]);
  /** WOD rules the editor does not show, kept as they were. */
  private keptRules: WodRules = {};
  /** WOD fields the editor does not show, kept as they were (rep max of a test, women's AMRAP round...). */
  private kept: Partial<WodResponse> = {};
  /** Team WOD option unfolded (team size, mode, total / each / together per line). */
  protected readonly teamSplits: TeamSplit[] = ['TOTAL', 'EACH', 'EACH_IN_TURN', 'TOGETHER'];
  /**
   * Splits a line may take with the team mode (lot E 6.3, Aldebaran refuses the others): in synchro everyone works at
   * once (never each in turn or on their own); a team max is each member's own max (no split).
   */
  protected readonly teamSplitChoices = computed<TeamSplit[]>(() => {
    if (this.format() === 'FOR_LOAD:MAX') return ['TOTAL'];
    return this.value().team?.mode === 'SYNCHRO' ? ['TOTAL', 'TOGETHER'] : this.teamSplits;
  });
  /** Open equipment / technique choices, keyed "row:field". */
  protected readonly variantFields: VariantField[] = ['equipment', 'techniques'];
  /** Official Scaled version written with the WOD (D141, D154): a block "Scaled" under each line. */
  protected readonly withScaled = signal(false);
  /** Real sizes of kettlebells, dumbbells, medballs and plyo boxes, from Aldebaran (D155). */
  protected readonly sizes = signal<ImplementSizes | null>(null);
  /** Units a line's distance may be written in (1 mile Run, 50 ft Handstand Walk), audit 2.6. */
  protected readonly lineDistanceUnits = ['METERS', 'KILOMETERS', 'MILES', 'FEET', 'YARDS'];
  /** A percentage of the 1RM, or of an N RM (audit 2.5). */
  protected readonly rmChoices = [1, 2, 3, 5, 10];
  /** Unit of the carried load: the WOD's own when edited, the user's for a new WOD. */
  private readonly vestUnit = signal<string | null>(null);

  readonly form = new FormGroup({
    category: new FormControl<WodCategory>('FOR_TIME', {nonNullable: true}),
    structure: new FormControl<string>('ROUNDS', {nonNullable: true}),
    scoreType: new FormControl<string>('TIME', {nonNullable: true}),
    // Time cap (For Time, Rounds, Chipper, Ladder) or duration (AMRAP, ascending ladder), in minutes
    minutes: new FormControl<number | null>(null, Validators.min(0)),
    // Women's time cap when it differs, in minutes (D244)
    minutesFemale: new FormControl<number | null>(null, Validators.min(0)),
    // Rounds (Rounds, EMOM, Tabata)
    rounds: new FormControl<number | null>(null, Validators.min(1)),
    // EMOM: every X minutes (also a Death by's window)
    everyMinutes: new FormControl<number | null>(1, Validators.min(0.25)),
    // Death by: rounds of the lines in each window (D253)
    windowRounds: new FormControl<number | null>(null, Validators.min(1)),
    workSeconds: new FormControl<number | null>(null, Validators.min(1)),
    restSeconds: new FormControl<number | null>(null, Validators.min(0)),
    // Rest as long as needed (D244)
    restAsNeeded: new FormControl<boolean>(false, {nonNullable: true}),
    // For Load › Max: a bar every N seconds (D244)
    barIntervalSeconds: new FormControl<number | null>(null, Validators.min(1)),
    // Ladder: descending values ("21-15-9") or ascending start + step (also the Death by progression)
    ladderUp: new FormControl<boolean>(false, {nonNullable: true}),
    ladder: new FormControl<string>('21-15-9', {nonNullable: true, validators: Validators.maxLength(50)}),
    ladderStart: new FormControl<number | null>(3, Validators.min(1)),
    ladderStep: new FormControl<number | null>(3, Validators.min(1)),
    ladderEnd: new FormControl<number | null>(null, Validators.min(1)),
    // EMOM in rotation: one station per interval in turn (audit 10.4)
    rotating: new FormControl<boolean>(false, {nonNullable: true}),
    // Strength / skill sets ("5x5", "5-5-3-3-1", or free text)
    sets: new FormControl<string>('', {nonNullable: true, validators: Validators.maxLength(50)}),
    carriedLoad: new FormControl<number | null>(null, Validators.min(0)),
    carriedLoadFemale: new FormControl<number | null>(null, Validators.min(0)),
    title: new FormControl<string>('', {nonNullable: true, validators: Validators.maxLength(100)}),
    // Family of the WOD (Girls, Hero, Open...), not the format
    family: new FormControl<string | null>(null),
    notesFr: new FormControl<string>('', {nonNullable: true, validators: Validators.maxLength(4000)}),
    notesEn: new FormControl<string>('', {nonNullable: true, validators: Validators.maxLength(4000)}),
    descriptionFr: new FormControl<string>('', {nonNullable: true, validators: Validators.maxLength(4000)}),
    descriptionEn: new FormControl<string>('', {nonNullable: true, validators: Validators.maxLength(4000)}),
    tiebreakFr: new FormControl<string>('', {nonNullable: true, validators: Validators.maxLength(1000)}),
    tiebreakEn: new FormControl<string>('', {nonNullable: true, validators: Validators.maxLength(1000)}),
    // The WOD's standard (D198: rare rules in a standard text, WodRules.standardFr/En)
    standardFr: new FormControl<string>('', {nonNullable: true, validators: Validators.maxLength(4000)}),
    standardEn: new FormControl<string>('', {nonNullable: true, validators: Validators.maxLength(4000)}),
    // Lot E: team, official Scaled format, advanced functions
    team: teamForm(),
    scaledFormat: scaledFormatForm(),
    advanced: advancedForm(),
    rows: new FormArray<MovementRow>([])
  });
  protected readonly value = toSignal(this.form.valueChanges, {initialValue: this.form.getRawValue()});

  // --- COMPUTED STATE ---
  /** Bumped on every form change: child tabs are OnPush and read the form. */
  protected readonly primaryLang = computed<'Fr' | 'En'>(() => this.lang() === 'fr' ? 'Fr' : 'En');
  protected readonly teamOn = computed(() => !!this.value().team?.enabled && !this.inProgram());
  /** An imposed composition with men and women (lot E 3.7). */
  protected readonly teamMixed = computed(() => {
    const t = this.value().team;
    return !!t?.enabled && (t.men ?? 0) > 0 && (t.women ?? 0) > 0;
  });
  protected readonly blocksOn = computed(() => !!this.value().advanced?.blocksOn);
  protected readonly blockCount = computed(() => this.blocksOn() ? this.value().advanced?.blocks?.length ?? 0 : 0);
  protected readonly groupCount = computed(() => {
    const t = this.value().team;
    return t?.enabled && t.relayGroups ? t.groups?.length ?? 0 : 0;
  });
  /** The carried load is on some lines only: each line then says whether it carries it. */
  protected readonly carriedSome = computed(() => {
    const a = this.value().advanced;
    return !!a?.carriedOn && a.carriedLoadAllLines === false;
  });
  /** Points to check, shown in the preview with a red dot on their tab; never blocking. */
  readonly warnings = computed(() => {
    this.value();
    return editorWarnings({
      lines: this.form.controls.rows.controls.map(r => ({
        movementId: r.controls.movementId.value,
        blockIndex: r.controls.rules.controls.blockIndex.value,
        groupIndex: r.controls.rules.controls.groupIndex.value
      })),
      unreadable: this.unreadable(),
      team: this.form.controls.team,
      advanced: this.form.controls.advanced,
      carriedLoad: this.form.controls.carriedLoad.value,
      carriedLoadFemale: this.form.controls.carriedLoadFemale.value
    }).concat(this.advisories().map(advisoryWarning));
  });
  protected readonly warnedTabs = computed(() => new Set(this.warnings().map(w => w.tab)));
  /** The WOD as Aldebaran reads it (catalogue names, normalized lines), fetched while the preview tab is shown. */
  protected readonly served = signal<WodResponse | null>(null);
  /** Why Aldebaran refuses the WOD as written (format rule), shown in the preview; the save would fail the same way. */
  protected readonly refusal = signal<string | null>(null);
  /** Aldebaran's points to check of the WOD as written (lot E, audit § 8), from the last preview. */
  private readonly advisories = signal<WodAdvisory[]>([]);
  /** The public WOD the preview reads as (A12, Aldebaran), null when none. */
  protected readonly benchmark = signal<WodBenchmark | null>(null);
  private readonly previewTrigger = combineLatest([toObservable(this.tab), toObservable(this.revision)]);
  /** The WOD as written, for the preview whiteboard: Aldebaran's reading, else the local one while it loads. */
  readonly preview = computed<WodResponse>(() => {
    const served = this.served();
    if (served) return served;
    this.value();
    this.movements();
    this.details();
    return this.previewWod();
  });
  private readonly lang = computed(() => this.translate.currentLang() ?? this.translate.fallbackLang() ?? 'en');
  private readonly metric = computed(() => this.unitService.unitSystem() === 'METRIC');
  protected readonly massLabel = computed(() => this.metric() ? 'kg' : 'lb');
  /** Unit of the carried load as written: the WOD's own (Murph 20 lb stays 20 lb), audit 2.6. */
  protected readonly vestLabel = computed(() => (this.vestUnit() ?? this.unitService.massUnit()) === 'KG' ? 'kg' : 'lb');
  protected readonly heightLabel = computed(() => this.metric() ? 'cm' : 'in');
  protected readonly category = computed<WodCategory>(() => this.value().category ?? 'FOR_TIME');
  protected readonly structure = computed<string>(() => this.value().structure ?? 'ROUNDS');
  /** Sub-categories of the chosen category (second row of chips). */
  protected readonly structures = computed(() => STRUCTURES[this.category()]);
  /** "FOR_TIME:ROUNDS": one key for the template switches. */
  protected readonly format = computed(() => `${this.category()}:${this.structure()}`);
  /** The profile of the chosen format: the fields, measures, loads and options that make sense. */
  readonly profile = computed(() => {
    const profile = profileOf(this.profiles(), this.category(), this.structure());
    // A program takes no team (Aldebaran refuses it, 400): no Team tab, nothing of a team sent
    return profile && this.inProgram() ? {...profile, team: false} : profile;
  });
  /**
   * The WOD is written for a virtual program (the `gymId` input, else the initial WOD's gym): one of the user's
   * programs, or the WOD's own gym as Aldebaran tells (`capabilities.inProgram`, an admin who is not a member).
   */
  protected readonly inProgram = computed(() => {
    const gymId = this.gymId() === undefined ? this.initial()?.gymId : this.gymId();
    if (gymId == null) return false;
    const initial = this.initial();
    return !!this.accessService.memberships().find(m => m.gymId === gymId)?.gymProgramming
      || (initial?.gymId === gymId && !!initial.capabilities?.inProgram);
  });
  /** Score options the WOD takes (team score, sum of round times, attempts, time gained...), lot E 6.1-7.5. */
  readonly scoreOptions = computed(() => {
    const v = this.value();
    const team = v.team;
    return scoreOptions(this.profile(), {
      wodType: this.category(),
      structure: this.structure(),
      scoreType: v.scoreType ?? '',
      rounds: v.rounds ?? null,
      blocks: this.blockCount() > 0,
      groups: !!team?.enabled && !!team?.relayGroups && (team?.groups?.length ?? 0) > 0
    });
  });
  /** Fields the official Scaled format may change in this format (lot E 5.4, Aldebaran refuses the others). */
  protected readonly scaledFields = computed(() => {
    const profile = this.profile();
    return {
      rounds: this.has('ROUNDS') || this.has('EMOM_ROUNDS'),
      timeCap: this.timed(),
      scheme: profile ? profile.lineReps === 'WOD' : this.usesValues()
    };
  });
  /** What the minutes field means (audit 4.4): an AMRAP's or a practice's duration, a strength window, else a cap. */
  protected readonly timeLabel = computed(() => {
    switch (this.category()) {
      case 'AMRAP':
      case 'FOR_QUALITY':
        return 'WOD.QUICK.DURATION';
      case 'FOR_LOAD':
        return 'WOD.QUICK.WINDOW';
      default:
        return 'WOD.QUICK.TIME_CAP';
    }
  });
  protected readonly timed = computed(() => {
    const profile = this.profile();
    return profile ? allows(profile, 'TIME_CAP') : timed(this.category(), this.structure());
  });
  /**
   * Score types of the format, its default first; sets of several movements are a total or no score, never their best
   * set (it would mix movements, lot E 4.2).
   */
  protected readonly scoreChoices = computed(() => {
    const types = this.profile()?.scoreTypes ?? this.scoreTypes;
    const severalSets = this.category() === 'FOR_LOAD' && ['SETS', 'SCHEME'].includes(this.structure())
      && (this.value().rows?.length ?? 0) > 1;
    this.details();
    // Calories or distance only when a line counts them, once every movement is known (lot E 4.3)
    const rows = this.form.controls.rows.controls;
    const facts = rows.map((_, i) => this.factsOf(i));
    const known = rows.length > 0 && facts.every(f => f != null);
    const counts = (quantity: 'CALORIES' | 'DISTANCE') => !known || rows.some((r, i) =>
      r.controls.measure.value === quantity || (facts[i]?.detail.quantities ?? []).includes(quantity));
    return types.filter(t => (t !== 'WEIGHT' || !severalSets)
      && (t !== 'CALORIES' || counts('CALORIES')) && (t !== 'DISTANCE' || counts('DISTANCE')));
  });
  /** Reps added every N rounds: only in a format that repeats rounds (AMRAP, EMOM, Tabata, For Time rounds). */
  protected readonly incrementsShown = computed(() => ['AMRAP', 'EMOM', 'TABATA'].includes(this.category())
    || this.has('ROUNDS'));
  /** Measures a line may use in the format (a Tabata line is a max, an N RM line has none to pick). */
  protected readonly measureChoices = computed(() => measuresOf(this.profile(), this.measures));
  protected readonly allowsLoad = computed(() => this.profile()?.loads.includes('FIXED') ?? true);
  protected readonly allowsPercent = computed(() => this.profile()?.loads.includes('PERCENT') ?? this.category() === 'FOR_LOAD');
  /** Rounds (For Time, Max reps), minutes (EMOM) or the Death by's last minute, when the format takes them. */
  protected readonly showRounds = computed(() => this.format() !== 'TABATA:CLASSIC'
    && (this.has('ROUNDS') || this.has('EMOM_ROUNDS')));
  protected readonly roundsLabel = computed(() => this.structure() === 'DEATH_BY' ? 'WOD.QUICK.DEATH_MAX'
    : this.structure() === 'EVERY_MINUTE' ? 'WOD.QUICK.MINUTES' : 'WOD.QUICK.ROUNDS');
  protected readonly allowsLadderEnd = computed(() => allows(this.profile(), 'LADDER_END') && this.usesStartStep()
    && this.structure() !== 'DEATH_BY');
  /** Lines may be added up to the format's limit (a Death by takes two movements at most). */
  protected readonly canAddRow = computed(() => {
    this.value();
    const max = this.profile()?.maxLines;
    return max == null || this.form.controls.rows.length < max;
  });
  protected readonly visibleTabs = computed(() => this.profile()?.team === false || this.inProgram()
    ? this.tabs.filter(t => t !== 'team') : this.tabs);
  protected readonly withVest = computed(() => this.value().advanced?.carriedOn === true);
  protected readonly withSegments = computed(() => {
    const profile = this.profile();
    return profile ? profile.segments
      : withSegments(this.category(), this.structure());
  });
  protected readonly withSets = computed(() => withSets(this.category()));
  protected readonly setsHints = computed(() => this.withSets() ? SETS_HINTS[this.structure()] ?? [] : []);
  protected readonly parsedSets = computed(() => this.withSets() ? parseSets(this.value().sets ?? '') : null);
  /** The dedicated fields of the sets (lot E, 5 quinquies): never a free text. */
  protected readonly setsMode = computed<SetsMode | null>(() => {
    if (!this.withSets()) return null;
    switch (this.structure()) {
      case 'SCHEME': return 'CELLS';
      case 'MAX': return 'RM';
      case 'COMPLEX': return 'COMPLEX';
      default: return 'SETS';
    }
  });
  protected readonly setsParts = computed(() => {
    const m = /^\s*(\d*)\s*[x×]\s*(\d*)\s*$/i.exec(this.value().sets ?? '');
    return {sets: m?.[1] ?? '', reps: m?.[2] ?? ''};
  });
  protected readonly rmReps = computed(() => /^\s*(\d*)\s*RM\s*$/i.exec(this.value().sets ?? '')?.[1] ?? '');
  protected readonly complexSets = computed(() => /^\s*(\d*)\s*$/.exec(this.value().sets ?? '')?.[1] ?? '');
  protected readonly setsCells = computed(() => cellsOf(this.value().sets ?? ''));
  protected readonly ladderCells = computed(() => cellsOf(this.value().ladder ?? ''));
  /** Shared rep values (For Time › Schéma, Ladder by values) or a start + step ladder. */
  protected readonly usesValues = computed(() =>
    this.category() === 'FOR_TIME' && (this.structure() === 'SCHEME' || (this.structure() === 'LADDER' && !this.value().ladderUp)));
  protected readonly usesStartStep = computed(() =>
    (this.structure() === 'LADDER' && (this.category() === 'AMRAP' || !!this.value().ladderUp)) || this.structure() === 'DEATH_BY');
  /** Reps shared by every movement (a scheme, a ladder, a Death by, sets): none asked per line. */
  protected readonly sharedReps = computed(() => {
    if (this.usesStartStep()) return true;
    if (this.usesValues()) return ladderValues(this.value().ladder ?? '') != null;
    return this.parsedSets() != null;
  });
  protected readonly rowControls = computed(() => {
    this.value();
    return this.form.controls.rows.controls;
  });
  /** Title given to an untitled WOD: "Back Squat 5x5", "21-15-9 Thruster / Pull-up", "5 rounds Run / Pull-up". */
  protected readonly generatedTitle = computed(() => {
    this.value();
    this.movements();
    return this.generateTitle();
  });

  constructor() {
    // Profiles arrive after the form: the score type and the line measures follow them once known
    effect(() => {
      const profile = this.profile();
      if (!profile) return;
      this.fitRowMeasures();
    });
    // A line's split stays one the team mode takes (synchro: no "each"), lot E 6.3
    effect(() => {
      const choices = this.teamSplitChoices();
      untracked(() => this.form.controls.rows.controls.forEach(r => {
        if (!choices.includes(r.controls.teamSplit.value)) r.controls.teamSplit.setValue('TOTAL');
      }));
    });
    // The score type stays one the format and its lines take (a second line of sets: a total)
    effect(() => {
      if (!this.profile()) return;
      const choices = this.scoreChoices();
      const score = this.form.controls.scoreType;
      const wanted = this.wantedScore;
      untracked(() => {
        this.forcingScore = true;
        if (wanted != null && wanted !== score.value && choices.includes(wanted)) {
          score.setValue(wanted);
          this.wantedScore = null;
        } else if (!choices.includes(score.value)) {
          this.wantedScore = score.value;
          score.setValue(choices[0]);
        }
        this.forcingScore = false;
      });
    });
    // A score type the coach picks (or the format sets) is no longer waiting for its lines
    this.form.controls.scoreType.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => {
      if (!this.forcingScore) this.wantedScore = null;
    });
    // A saved title that is the generated one stays generated: it follows the format and movements again
    effect(() => {
      this.movements();
      this.usualNames();
      const pending = this.pendingAutoTitle;
      if (pending == null || this.movements().length === 0) return;
      if (pending === this.generateTitle()) this.form.controls.title.setValue('');
      this.pendingAutoTitle = null;
    });
  }

  // --- LIFECYCLE ---
  ngOnInit(): void {
    this.movementService.getMovements().subscribe(list =>
      this.movements.set([...list].sort((a, b) => a.name.localeCompare(b.name))));
    this.movementService.getUsualNames().subscribe(list => this.usualNames.set(list));
    this.movementService.getReferenceData().subscribe(reference => this.referenceData.set(reference));
    this.wodService.getReferenceData().subscribe({
      next: reference => {
        this.sizes.set(reference.implementSizes ?? null);
        this.families.set(reference.categories ?? []);
        this.profiles.set(reference.formatProfiles ?? null);
      },
      error: () => {}
    });
    this.watchLineTexts();
    this.watchPreview();
    const initial = this.initial();
    if (initial) {
      this.fill(initial);
    } else {
      const category = this.defaultFormat() as WodCategory;
      this.setCategory(CATEGORIES.includes(category) ? category : 'FOR_TIME');
      this.addRow();
    }
  }

  // --- ACTIONS & EVENTS ---
  /** A category brings its usual sub-category (first chip). */
  setCategory(category: WodCategory): void {
    this.form.controls.category.setValue(category);
    this.setStructure(STRUCTURES[category][0]);
  }

  /** A sub-category brings its usual score type (changeable apart) and its usual structure values. */
  setStructure(structure: string): void {
    const v = this.form.getRawValue();
    const patch: Partial<typeof v> = {structure};
    if (v.category === 'TABATA') {
      Object.assign(patch, {rounds: 8, workSeconds: 20, restSeconds: 10});
    } else if (v.structure === 'CLASSIC' || v.structure === 'CUSTOM') {
      Object.assign(patch, {rounds: null, workSeconds: null, restSeconds: null});
    }
    const rounds = 'rounds' in patch ? patch.rounds : v.rounds;
    if (structure === 'ROUNDS' && v.category === 'FOR_TIME' && rounds == null) patch.rounds = 5;
    if (structure === 'MAX_REPS' && rounds == null) patch.rounds = 5;
    if (v.category === 'EMOM' && structure !== 'DEATH_BY' && rounds == null) patch.rounds = 10;
    if (structure === 'EVERY_MINUTE') patch.everyMinutes = 1;
    if (structure === 'EVERY_X' && (v.everyMinutes ?? 1) <= 1) patch.everyMinutes = 2;
    if (structure === 'INTERVALS' && v.workSeconds == null) Object.assign(patch, {workSeconds: 40, restSeconds: 20});
    if (structure === 'DEATH_BY') Object.assign(patch, {ladderStart: 1, ladderStep: 1, everyMinutes: 1});
    else if (v.structure === 'DEATH_BY') Object.assign(patch, {ladderStart: 3, ladderStep: 3});
    if (structure === 'SCHEME' && v.category === 'FOR_TIME' && !ladderValues(v.ladder)) patch.ladder = '21-15-9';
    if (structure === 'LADDER' && v.category === 'FOR_TIME' && monotone(ladderValues(v.ladder) ?? [])) {
      patch.ladder = '1-2-3-4-5-4-3-2-1';
    }
    if (withSets(v.category) && structure !== v.structure) patch.sets = SETS_DEFAULTS[structure] ?? '';
    this.form.patchValue(patch);
    this.refreshScoreType();
    this.tidyLines(true);
  }

  openText(text: WodText): void {
    this.openedTexts.update(s => new Set([...s, text]));
  }

  /** Another tab: the lines are tidied on the way. */
  openTab(tab: EditorTab): void {
    this.tab.set(tab);
    this.tidyLines(false);
  }

  /**
   * Tidies the lines (lot E, 5 quinquies): options opened but left empty close (men / women reps, cut-off...); on a
   * format change, what the new format does not take is also cleared (women's reps of a 5RM, a cut-off, Unbroken in
   * a strength piece, a % of 1RM outside For Load), so no hidden value is saved.
   */
  tidyLines(format: boolean): void {
    const profile = this.profile();
    this.form.controls.rows.controls.forEach((row, i) => {
      const rules = row.controls.rules;
      const r = rules.getRawValue();
      if (format) {
        const patch: Partial<typeof r> = {};
        if (!this.showReps(i)) Object.assign(patch, {repsFemaleOn: false, repsSchemeFemale: ''});
        if (!this.incrementsShown()) Object.assign(patch, {repsIncrement: null, repsIncrementEveryRounds: null});
        if (profile && !profile.cutoff) Object.assign(patch, {cutoffSeconds: null, cutoffSecondsFemale: null});
        if (profile && !profile.loads.includes('BODYWEIGHT')) Object.assign(patch, {bodyweightRatio: null, bodyweightRatioFemale: null});
        if (!this.unbrokenShown(i)) patch.unbroken = false;
        if (!this.maxShown(i) || (profile && !profile.quantities.includes('MAX'))) patch.maxReps = false;
        rules.patchValue(patch);
        // Loads follow the profile only: never cleared on a guess while the profiles load
        if (profile && !profile.loads.includes('PERCENT')) row.patchValue({percentOfRm: null});
        if (profile && !profile.loads.includes('FIXED')) row.patchValue({weight: null, weightFemale: null});
      }
      if (rules.controls.repsFemaleOn.value && !rules.controls.repsSchemeFemale.value.trim()) {
        rules.controls.repsFemaleOn.setValue(false);
      }
    });
    this.collapse.update(n => n + 1);
    this.openedTexts.set(new Set());
  }

  setLadderUp(up: boolean): void {
    this.form.controls.ladderUp.setValue(up);
  }

  setLadder(values: string): void {
    this.form.controls.ladder.setValue(values);
  }

  setSets(sets: string): void {
    this.form.controls.sets.setValue(sets);
  }

  /** Sets × reps (5 × 5). */
  setSetsPart(part: 'sets' | 'reps', value: string): void {
    const parts = {...this.setsParts(), [part]: value.replace(/\D/g, '')};
    this.setSets(`${parts.sets}x${parts.reps}`);
  }

  /** The N of a max test (5 → 5RM). */
  setRmReps(value: string): void {
    this.setSets(`${value.replace(/\D/g, '')}RM`);
  }

  /** The sets of a complex (its reps are on each line). */
  setComplexSets(value: string): void {
    this.setSets(value.replace(/\D/g, ''));
  }

  /** One cell of a scheme of reps (For Load › Scheme, For Time › Scheme or Ladder). */
  setCell(field: 'sets' | 'ladder', index: number, value: string): void {
    const cells = cellsOf(this.form.controls[field].value);
    cells[index] = value.replace(/\D/g, '');
    this.form.controls[field].setValue(cells.join('-'));
  }

  addCell(field: 'sets' | 'ladder'): void {
    const cells = cellsOf(this.form.controls[field].value);
    cells.push(cells.at(-1) ?? '');
    this.form.controls[field].setValue(cells.join('-'));
  }

  removeCell(field: 'sets' | 'ladder', index: number): void {
    const cells = cellsOf(this.form.controls[field].value);
    if (cells.length <= 1) return;
    cells.splice(index, 1);
    this.form.controls[field].setValue(cells.join('-'));
  }

  /**
   * Adds a movement line: a buy-in after the other buy-in lines, a cash-out at the end, a line of the
   * rounds before the cash-out (at the end when the WOD has no parts).
   */
  addRow(segment: WodSegment = 'MAIN'): void {
    const rows = this.form.controls.rows;
    const segments = rows.controls.map(r => r.controls.segment.value);
    let index = rows.length;
    if (segment === 'BUY_IN') index = segments.filter(s => s === 'BUY_IN').length;
    else if (segment === 'MAIN' && this.withSegments()) index = rows.length - segments.filter(s => s === 'BUY_OUT').length;
    this.tidyLines(false);
    rows.insert(index, this.row({segment}));
  }

  removeRow(index: number): void {
    this.form.controls.rows.removeAt(index);
  }

  /**
   * Name picked: its movement and identity (lot E, 5 ter: the name's load position, reception... stay fixed), then,
   * once the movement's sheet is loaded, its implement, its usual quantity, and what the new movement does not take
   * (a load, a height, a distance per rep) cleared.
   */
  onPicked(index: number, option: UsualNameOption | null): void {
    const row = this.form.controls.rows.at(index);
    const movementId = option?.movementId ?? null;
    row.patchValue({
      movementId,
      equipment: [...(option?.equipment ?? [])],
      techniques: (option?.techniques ?? []).filter(t => !t.includes(':')),
      componentTechniques: (option?.techniques ?? []).filter(t => t.includes(':')).map(t => {
        const [order, technique] = t.split(':');
        return {componentOrder: Number(order), technique};
      })
    });
    if (movementId == null) return;
    this.loadDetail(movementId, () => {
      if (row.controls.movementId.value !== movementId) return;
      const facts = this.factsOf(index);
      if (!facts) return;
      const r = row.getRawValue();
      const choices = implementChoices(facts, r.techniques);
      const implement = r.equipment.find(e => holdsLoad(facts, e)) ?? defaultImplement(facts, choices);
      const gear = r.equipment.filter(e => !holdsLoad(facts, e));
      const measures = lineMeasures(this.measureChoices(), facts);
      const untouched = !r.reps.trim() && r.distance == null && r.calories == null && r.durationSeconds == null;
      row.patchValue({
        equipment: implement ? [implement, ...gear] : gear,
        ...(untouched || !measures.includes(r.measure) ? {measure: measures[0]} : {}),
        ...(takesLoad(facts) ? {} : {weight: null, weightFemale: null, percentOfRm: null}),
        ...(heightApplies(facts, implement ? [implement, ...gear] : gear, r.techniques) ? {} : {height: null, heightFemale: null})
      });
      if (!facts.detail.advancing) row.controls.rules.controls.repDistance.setValue(null);
      if (!takesLoad(facts)) {
        row.controls.rules.patchValue({bodyweightRatio: null, bodyweightRatioFemale: null});
      }
    });
  }

  /**
   * Picks the implement of a line (one load: barbell, dumbbells...); refinements it does not fit are dropped. Picking
   * the pressed one again leaves a bodyweight line when the movement allows one (Walking Lunge).
   */
  pickImplement(index: number, implement: string): void {
    const facts = this.factsOf(index);
    if (!facts) return;
    const row = this.form.controls.rows.at(index);
    const r = row.getRawValue();
    const picked = this.implementOf(index) === implement && implementOptional(facts) ? null : implement;
    row.patchValue({
      equipment: [...(picked ? [picked] : []), ...r.equipment.filter(e => !holdsLoad(facts, e))],
      techniques: r.techniques.filter(t => fitsImplement(facts, t, picked))
    });
  }

  toggleVariant(index: number, field: VariantField, value: string): void {
    const control = this.form.controls.rows.at(index).controls[field];
    const reference = this.referenceData();
    if (field === 'equipment') {
      // One apparatus and one machine at most: another one of the same role replaces it (accessories add up)
      const slots = reference?.equipmentSlots ?? {};
      const slot = slots[value];
      const others = slot && slot !== 'ACCESSORY' ? control.value.filter(e => e !== value && slots[e] === slot) : [];
      // Muscle-up: rings or bar, never none (unpicking would leave a line Aldebaran refuses)
      const facts = this.factsOf(index);
      if (control.value.includes(value) && others.length === 0 && facts && requiresEquipment(facts)
        && control.value.filter(e => slots[e] === slot).length === 1) return;
      control.setValue(toggleVariant(control.value.filter(e => !others.includes(e)), value, null));
      this.dropHeightIfGone(index);
      return;
    }
    control.setValue(toggleVariant(control.value, value, reference?.exclusiveTechniqueSets));
    this.dropHeightIfGone(index);
  }

  /** A box, deficit or platform height leaves with its box or technique (Back Squat without Box). */
  private dropHeightIfGone(index: number): void {
    const row = this.form.controls.rows.at(index);
    const facts = this.factsOf(index);
    const r = row.getRawValue();
    if (facts && !heightApplies(facts, r.equipment, r.techniques)) row.patchValue({height: null, heightFemale: null});
  }

  onSubmit(): void {
    const rows = this.form.controls.rows.controls;
    if (this.form.invalid || rows.length === 0 || rows.some(r => r.controls.movementId.value == null)) {
      this.form.markAllAsTouched();
      rows.forEach(r => r.controls.movementId.markAsTouched());
      this.tab.set(rows.length === 0 || rows.some(r => r.controls.movementId.invalid) ? 'movements' : 'wod');
      return;
    }
    this.submitted.emit(this.buildRequest());
  }

  // --- HELPERS ---
  /** Whether the format takes a structure field (its profile; the former rules while the profiles load). */
  has(field: FormatField): boolean {
    const profile = this.profile();
    if (profile) return allows(profile, field);
    const category = this.category();
    const structure = this.structure();
    switch (field) {
      case 'ROUNDS': return category === 'FOR_TIME' && structure === 'ROUNDS' || structure === 'MAX_REPS'
        || structure === 'DEATH_BY';
      case 'EMOM_ROUNDS': return category === 'EMOM' && structure !== 'DEATH_BY' || category === 'TABATA';
      case 'WORK': return category === 'TABATA' || structure === 'INTERVALS';
      case 'ROTATION': return category === 'EMOM' && structure !== 'DEATH_BY';
      case 'REST': return category === 'TABATA' || structure === 'INTERVALS' || category === 'FOR_TIME' && structure === 'ROUNDS';
      default: return true;
    }
  }

  /** Heading before a line opening a part of the WOD (buy-in, the rounds, cash-out), when it has parts. */
  segmentHeading(index: number): WodSegment | null {
    if (!this.withSegments()) return null;
    const segments = this.form.controls.rows.controls.map(r => r.controls.segment.value);
    if (segments.every(s => s === 'MAIN')) return null;
    return index === 0 || segments[index] !== segments[index - 1] ? segments[index] : null;
  }

  measureOfRow(index: number): Measure {
    return this.form.controls.rows.at(index).controls.measure.value;
  }

  /** The reps field of a line: only for a reps measure when the structure does not give them. */
  showReps(index: number): boolean {
    return this.measureOfRow(index) === 'REPS' && !this.sharedReps() && (this.profile()?.lineReps ?? 'LINE') === 'LINE';
  }

  /**
   * Extra measures shown on a row (lot E, 5 ter, from the movement's sheet): the load when the line holds an
   * implement, a weighted variant, a carry or a sled, the height when the movement has a box or a target; a value
   * already written stays shown.
   */
  extrasOf(index: number): Extra[] {
    const row = this.form.controls.rows.at(index).getRawValue();
    const facts = this.factsOf(index);
    const shown = new Set<Extra>();
    if (row.weight != null || row.weightFemale != null) shown.add('LOAD');
    if (row.height != null || row.heightFemale != null) shown.add('HEIGHT');
    if (facts) {
      const category = facts.detail.category;
      if (takesLoad(facts) && (implementOfLine(facts, row.equipment, row.techniques) != null
        || row.techniques.includes('WEIGHTED') || category === 'CARRY' || category === 'SLED')) shown.add('LOAD');
      if (heightApplies(facts, row.equipment, row.techniques)) shown.add('HEIGHT');
    }
    return ALL_EXTRAS.filter(m => shown.has(m) && (m !== 'LOAD' || this.allowsLoad()));
  }

  /** A distance line of a format that repeats rounds: its distance may change each round ("200-400-600", D198). */
  distanceRoundsOf(index: number): boolean {
    return this.measureOfRow(index) === 'DISTANCE' && this.incrementsShown();
  }

  /** The row's movement covers ground (distance per rep). */
  advancingOf(index: number): boolean {
    return this.factsOf(index)?.detail.advancing ?? false;
  }

  /** The row's movement may carry a load (bodyweight multiple). */
  loadableOf(index: number): boolean {
    return takesLoad(this.factsOf(index));
  }

  /**
   * A percentage of 1RM: a loaded line counted in reps (never a Walking Lunge in metres or a hold); a value already
   * written stays shown (lot E, 5 quinquies).
   */
  percentOf(index: number): boolean {
    if (!this.allowsPercent()) return false;
    const row = this.form.controls.rows.at(index).getRawValue();
    if (row.percentOfRm != null) return true;
    const facts = this.factsOf(index);
    return !!facts && takesLoad(facts) && (row.measure === 'REPS' || row.measure === 'MAX');
  }

  /** Unbroken: a set of reps outside a strength piece (never a distance, calories or a time). */
  unbrokenShown(index: number): boolean {
    return this.category() !== 'FOR_LOAD' && ['REPS', 'MAX'].includes(this.measureOfRow(index));
  }

  /** "Max" as an option: a max of calories or distance (max reps is the measure itself). */
  maxShown(index: number): boolean {
    return ['CALORIES', 'DISTANCE'].includes(this.measureOfRow(index));
  }

  /** Quantities a row may use: the format's, those its movement takes, the usual one first. */
  measureChoicesOf(index: number): Measure[] {
    return lineMeasures(this.measureChoices(), this.factsOf(index));
  }

  /** Implements a row may hold, when there is a choice (Thruster: barbell, dumbbells, kettlebells). */
  implementsOf(index: number): string[] {
    const facts = this.factsOf(index);
    if (!facts) return [];
    const choices = implementChoices(facts, this.form.controls.rows.at(index).controls.techniques.value);
    return choices.length > 1 || (choices.length === 1 && implementOptional(facts)) ? choices : [];
  }

  /** A WOD text shows when opened or written (in either language). */
  textShown(text: WodText): boolean {
    this.value();
    const c = this.form.controls;
    return this.openedTexts().has(text) || !!(c[`${text}En`].value?.trim() || c[`${text}Fr`].value?.trim());
  }

  /** The prescription zone of a row, when it holds a field (an N RM line has none: its reps are the test's). */
  prescriptionShown(index: number): boolean {
    const measure = this.measureOfRow(index);
    return this.measureChoicesOf(index).length > 1 || (measure === 'REPS' ? this.showReps(index) : measure !== 'MAX')
      || this.extrasOf(index).length > 0 || this.percentOf(index);
  }

  /** The "implement and variant" zone of a row: an implement to pick or equipment / techniques to add. */
  gearShown(index: number): boolean {
    return this.implementsOf(index).length > 0 || this.variantFields.some(f => this.variantsOf(index, f).length > 0);
  }

  /** The implement a row holds: written, else implied. */
  implementOf(index: number): string | null {
    const facts = this.factsOf(index);
    const r = this.form.controls.rows.at(index).getRawValue();
    return facts ? implementOfLine(facts, r.equipment, r.techniques) : null;
  }

  /** Standard weights of the row's kettlebell or dumbbell in the user's unit, or null for a free load. */
  loadChoices(index: number): number[] | null {
    const row = this.form.controls.rows.at(index).getRawValue();
    const presets = loadPresets(sized(this.implementOf(index)), row.weightUnit === 'KG', this.sizes());
    return presets && withCurrent(presets, row.weight, row.weightFemale);
  }

  /** Real sizes of the row's implement for its Scaled line (same unit as the line). */
  scaledLoadChoices(index: number): number[] | null {
    const row = this.form.controls.rows.at(index).getRawValue();
    // A changed Scaled line offers the sizes of its own implement (D317)
    const facts = row.scaled.changed && row.scaled.movementId !== row.movementId ? this.scaledFactsOf(index) : null;
    const implement = facts ? implementOfLine(facts, row.scaled.equipment, row.scaled.techniques) : this.implementOf(index);
    return loadPresets(sized(implement), row.weightUnit === 'KG', this.sizes());
  }

  /** Units of a shuttle's course. */
  protected readonly shuttleUnits = ['METERS', 'FEET', 'YARDS'];

  /** A shuttle run (technique SHUTTLE): its course length is asked (audit 2.11). */
  isShuttle(index: number): boolean {
    return this.form.controls.rows.at(index).controls.techniques.value.includes('SHUTTLE');
  }

  setShuttleLength(index: number, text: string): void {
    const kept = this.form.controls.rows.at(index).controls.kept;
    const value = text.trim() === '' ? null : Number(text);
    const length = value != null && Number.isFinite(value) && value > 0 ? value : undefined;
    kept.setValue({...kept.value, length, lengthUnit: length != null ? kept.value.lengthUnit ?? 'METERS' : undefined});
  }

  setShuttleUnit(index: number, unit: string): void {
    const kept = this.form.controls.rows.at(index).controls.kept;
    kept.setValue({...kept.value, lengthUnit: unit});
  }

  /** The row's load is per bell (dumbbells, kettlebells): its label says so (audit 2.10). */
  perBell(index: number): boolean {
    return ['DUMBBELL', 'KETTLEBELL'].includes(this.implementOf(index) ?? '');
  }

  /** "kg" or "lb": the unit of the row's load. */
  rowMassLabel(index: number): string {
    return this.form.controls.rows.at(index).controls.weightUnit.value === 'KG' ? 'kg' : 'lb';
  }

  /** "cm" or "in": the unit of the row's height. */
  rowHeightLabel(index: number): string {
    return this.form.controls.rows.at(index).controls.heightUnit.value === 'INCHES' ? 'in' : 'cm';
  }

  /**
   * The quantities a row's Scaled line asks (D317): those of the RX line, or, once the line changes movement, those
   * the Scaled movement's sheet takes (a Row in metres scaled to a Bike asks calories). The RX quantity is kept when
   * the Scaled movement takes it, else its first one; load and height when the movement takes them.
   */
  scaledMeasures(index: number): ScaledMeasures {
    const row = this.form.controls.rows.at(index).getRawValue();
    const rx: ScaledMeasures = {
      load: row.weight != null || row.weightFemale != null,
      distance: row.measure === 'DISTANCE',
      calories: row.measure === 'CALORIES',
      height: row.height != null || row.heightFemale != null,
      duration: row.measure === 'TIME'
    };
    const scaled = row.scaled;
    const facts = this.scaledFactsOf(index);
    if (!scaled.changed || !facts || scaled.movementId === row.movementId) return rx;
    const allowed = lineMeasures(this.measureChoices(), facts);
    const measure = allowed.includes(row.measure) ? row.measure : allowed.find(m => m !== 'MAX') ?? 'REPS';
    return {
      load: takesLoad(facts) && (rx.load || implementOfLine(facts, scaled.equipment, scaled.techniques) !== null),
      distance: measure === 'DISTANCE',
      calories: measure === 'CALORIES',
      height: heightApplies(facts, scaled.equipment, scaled.techniques),
      duration: measure === 'TIME'
    };
  }

  /** Loads the sheet of the movement a Scaled line picked, so its quantities follow it. */
  onScaledPicked(movementId: number): void {
    this.loadDetail(movementId);
  }

  /** The Scaled block of a row (official Scaled version). */
  scaledOf(index: number): ScaledLineForm {
    return this.form.controls.rows.at(index).controls.scaled;
  }

  /** Switches the official Scaled version on or off (off: every line RX again). */
  toggleScaled(): void {
    const on = !this.withScaled();
    this.withScaled.set(on);
    if (!on) this.form.controls.rows.controls.forEach(r => r.controls.scaled.controls.changed.setValue(false));
  }

  /**
   * Usual heights from Aldebaran: the three plyo boxes (20/24/30 in, 51/61/76 cm) for a movement on a box, the wall ball
   * targets (8/9/10 ft) for a target (audit 2.9); null for a free height (a deficit, a platform).
   */
  heightChoices(index: number): number[] | null {
    const row = this.form.controls.rows.at(index).getRawValue();
    const kind = this.factsOf(index)?.detail.heightKind;
    const sizes = this.sizes();
    if (!sizes || (kind !== 'BOX' && kind !== 'TARGET')) return null;
    const inches = row.heightUnit === 'INCHES';
    const presets = kind === 'BOX' ? (inches ? sizes.boxIn : sizes.boxCm) : (inches ? sizes.targetIn : sizes.targetCm);
    return presets ? withCurrent(presets, row.height, row.heightFemale) : null;
  }

  /** A duration as m:ss (90 → 1:30), empty when none. */
  clock(seconds: number | null): string {
    if (seconds == null) return '';
    return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
  }

  /**
   * A line's duration typed as m:ss, or as seconds when a plain number (audit 2.7); unreadable: cleared, and the
   * field rewritten (an unchanged null value would not refresh it).
   */
  setDuration(index: number, text: string, input?: HTMLInputElement): void {
    const control = this.form.controls.rows.at(index).controls.durationSeconds;
    const m = /^\s*(?:(\d+)\s*:\s*([0-5]?\d)|(\d+))\s*$/.exec(text);
    control.setValue(!m ? null : m[3] != null ? Number(m[3]) : Number(m[1]) * 60 + Number(m[2]));
    if (input) input.value = this.clock(control.value);
  }

  /** Equipment or techniques the row's movement allows, once loaded. */
  /** The techniques of a line, a component's written 1:POWER as the usual names do. */
  lineTechniques(line: {techniques?: string[] | null; componentTechniques?: {componentOrder: number; technique: string}[] | null}): string[] {
    return [...(line.techniques ?? []), ...(line.componentTechniques ?? []).map(c => `${c.componentOrder}:${c.technique}`)];
  }

  /**
   * What a row may add besides its name (lot E, 5 ter): apparatus and accessories (the implement has its own
   * choice), refinements that fit its implement (the name's identity is changed in the list).
   */
  variantsOf(index: number, field: VariantField): string[] {
    const facts = this.factsOf(index);
    if (!facts) return [];
    const r = this.form.controls.rows.at(index).getRawValue();
    return field === 'equipment'
      ? gearChoices(facts, r.techniques)
      : techniqueChoices(facts, this.implementOf(index), r.equipment);
  }

  variantKey(field: VariantField, value: string): string {
    return (field === 'equipment' ? 'MOVEMENT.EQUIPMENT.' : 'MOVEMENT.TECHNIQUES.') + value;
  }

  isVariantSelected(index: number, field: VariantField, value: string): boolean {
    return this.form.controls.rows.at(index).controls[field].value.includes(value);
  }

  /** Whether a tab has a point to check (red dot). */
  isWarned(tab: EditorTab): boolean {
    return this.warnedTabs().has(tab);
  }

  /** Blocks for the line's block picker: "Block 1", "Block 2"... */
  blockIndexes(): number[] {
    return Array.from({length: this.blockCount()}, (_, i) => i + 1);
  }

  groupIndexes(): number[] {
    return Array.from({length: this.groupCount()}, (_, i) => i + 1);
  }

  rulesOf(index: number): LineRulesForm {
    return this.form.controls.rows.at(index).controls.rules;
  }

  /** Moves a line up or down (within the whole list; buy-in and cash-out keep their place by their part). */
  moveRow(index: number, delta: -1 | 1): void {
    const rows = this.form.controls.rows;
    const target = index + delta;
    if (target < 0 || target >= rows.length) return;
    const row = rows.at(index);
    rows.removeAt(index, {emitEvent: false});
    rows.insert(target, row);
  }

  /**
   * The line as the board writes it, when it is not the name picked (lot E, 5 quater): Back Squat + Box reads
   * "Box Squat", Front Squat + Block "Block Front Squat"; null when the name says it all.
   */
  liveNameOf(index: number): string | null {
    const r = this.form.controls.rows.at(index).getRawValue();
    if (r.movementId == null) return null;
    const movement = this.movements().find(m => m.id === r.movementId);
    if (!movement) return null;
    const techniques = this.lineTechniques(r);
    const option = usualNameOf(this.usualNames(), r.movementId, techniques, r.equipment);
    const implied = this.details()[r.movementId]?.impliedEquipment;
    const name = boardName({
      name: movement.name,
      allowed: this.details()[r.movementId]?.equipment ?? null,
      equipment: r.equipment,
      techniques,
      display: option ? {
        usualNameEn: option.nameEn,
        remainingEquipment: r.equipment.filter(e => !option.equipment.includes(e) && e !== implied),
        remainingTechniques: techniques.filter(t => !option.techniques.includes(t))
      } : null
    });
    return name !== (option?.nameEn ?? movement.name) ? name : null;
  }

  /** The movement name of a line, for the Scaled tab. */
  rowName(index: number): string {
    const r = this.form.controls.rows.at(index).getRawValue();
    return usualNameOf(this.usualNames(), r.movementId, this.lineTechniques(r), r.equipment)?.nameEn
      ?? this.movements().find(m => m.id === r.movementId)?.name ?? '–';
  }

  /**
   * Asks Aldebaran which line texts the weekly balance cannot read (D121: repetitions for strength, a Death by
   * ladder): a warning in the preview, never a block. Blank texts are not asked; a failed check warns nothing.
   */
  private watchPreview(): void {
    this.previewTrigger.pipe(
      filter(([tab]) => tab === 'preview'),
      map(() => this.buildRequest()),
      distinctUntilChanged((a, b) => JSON.stringify(a) === JSON.stringify(b)),
      debounceTime(300),
      switchMap(request => !request.movements.length || request.movements.some(m => m.movementId == null)
        ? of({wod: null, advisories: [] as WodAdvisory[], refusal: null, benchmark: null})
        : this.wodService.previewWod(request, new HttpContext().set(BYPASS_LOADER, true)).pipe(
        map(preview => ({wod: preview.wod, advisories: preview.advisories ?? [], refusal: null as string | null,
          benchmark: preview.benchmark ?? null})),
        catchError((error: HttpErrorResponse) => of({
          wod: null,
          advisories: [] as WodAdvisory[],
          refusal: error.status === 400 ? (error.error?.detail ?? error.message) : null,
          benchmark: null
        })))),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(({wod, advisories, refusal, benchmark}) => {
      this.served.set(wod);
      this.advisories.set(advisories);
      this.refusal.set(refusal);
      this.benchmark.set(benchmark);
    });
  }

  private watchLineTexts(): void {
    this.form.valueChanges.pipe(
      tap(() => this.revision.update(n => n + 1)),
      map(() => {
        const request = this.buildRequest();
        return {
          texts: request.movements.map(m => (m.repsScheme ?? '').trim()),
          wodType: request.wodType, scoreType: request.scoreType,
          ladderStart: request.ladderStart ?? null, ladderStep: request.ladderStep ?? null, repMax: request.repMax ?? null
        };
      }),
      distinctUntilChanged((a, b) => JSON.stringify(a) === JSON.stringify(b)),
      tap(() => this.unreadable.set([])),
      debounceTime(400),
      switchMap(check => check.texts.some(t => t)
        ? this.balanceService.readableTexts(check, new HttpContext().set(BYPASS_LOADER, true))
          .pipe(catchError(() => of(check.texts.map(() => true))))
        : of(check.texts.map(() => true))),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(flags => this.unreadable.set(flags.map(readable => !readable)));
  }

  /** The request shown as a WOD response, for the preview whiteboard. */
  private previewWod(): WodResponse {
    const request = this.buildRequest();
    const initial = this.initial();
    const movementOf = (id: number) => {
      const summary = this.movements().find(m => m.id === id);
      const detail = this.details()[id];
      return {id, name: summary?.name ?? detail?.name ?? '–', category: summary?.category ?? detail?.category,
        equipment: detail?.equipment ?? []} as WodMovementResponse['movement'];
    };
    return {
      ...request,
      id: initial?.id ?? 0,
      modalities: [],
      createdAt: '',
      updatedAt: '',
      movements: request.movements.map((m, i) => ({
        ...m,
        id: -(i + 1),
        orderIndex: m.orderIndex ?? i + 1,
        movement: movementOf(m.movementId),
        scaled: m.scaled ? {...m.scaled, movement: movementOf(m.scaled.movementId ?? m.movementId)} as never : null
      })) as WodMovementResponse[]
    } as WodResponse;
  }

  buildRequest(): WodRequest {
    const v = this.form.getRawValue();
    const category = v.category;
    const structure = v.structure;
    const values = this.usesValues() ? ladderValues(v.ladder) : null;
    const startStep = this.usesStartStep();
    const complexOn = category === 'FOR_LOAD' && structure === 'COMPLEX';
    const sets = withSets(category) && !complexOn ? parseSets(v.sets) : null;
    // A complex: its sets on every line, the reps of each line kept (1 Power Clean + 2 Front Squats)
    const complexSets = complexOn && /^\d+$/.test(v.sets.trim()) ? Number(v.sets.trim()) : null;
    const metric = this.metric();
    const segments = withSegments(category, structure);
    const complex = category === 'FOR_LOAD' && structure === 'COMPLEX';
    const team = v.team.enabled && !this.inProgram();
    const context = {
      blocks: v.advanced.blocksOn && v.advanced.blocks.length > 0,
      groups: team && v.team.relayGroups && v.team.groups.length > 0,
      carriedSome: v.advanced.carriedOn && !v.advanced.carriedLoadAllLines
    };
    // A distance scheme stands for the line's distance when none is typed: its first round
    const schemeStart = (i: number) => {
      const first = Number(this.form.controls.rows.at(i).controls.rules.controls.distanceScheme.value.split('-')[0]);
      return this.distanceRoundsOf(i) && first > 0 ? first : undefined;
    };
    // For Load › Max: "5RM" gives each line its N (a total of maxes when several lines)
    const rmN = category === 'FOR_LOAD' && structure === 'MAX' ? /^\s*(\d+)\s*RM\s*$/i.exec(v.sets)?.[1] : undefined;
    const movements: WodMovementRequest[] = v.rows.map((r, i) => {
      const measure = r.measure;
      let repsScheme: string | undefined;
      if (measure === 'MAX') repsScheme = 'max';
      else if (rmN) repsScheme = rmN;
      else if (measure === 'REPS') {
        if (values) repsScheme = values.join('-');
        else if (sets) repsScheme = sets.reps;
        else if (!startStep) repsScheme = r.reps.trim() || undefined;
      }
      const load = r.weight != null || r.weightFemale != null;
      const height = r.height != null || r.heightFemale != null;
      return {
        ...r.kept,
        movementId: r.movementId as number,
        orderIndex: i + 1,
        repsScheme,
        // The WOD's sets ("5x5"), else the line's own (an accessory "3 x 30 s" hold)
        sets: sets ? sets.sets : complexSets ?? r.kept.sets ?? undefined,
        distance: measure === 'DISTANCE' ? r.distance ?? schemeStart(i) : undefined,
        distanceUnit: measure === 'DISTANCE' && (r.distance ?? schemeStart(i)) != null ? r.distanceUnit : undefined,
        calories: measure === 'CALORIES' ? r.calories ?? undefined : undefined,
        caloriesFemale: measure === 'CALORIES' ? r.caloriesFemale ?? undefined : undefined,
        durationSeconds: measure === 'TIME' ? r.durationSeconds ?? undefined : undefined,
        weight: r.weight ?? undefined,
        weightFemale: r.weightFemale ?? undefined,
        weightUnit: load ? r.weightUnit : undefined,
        height: r.height ?? undefined,
        heightFemale: r.heightFemale ?? undefined,
        heightUnit: height ? r.heightUnit : undefined,
        equipment: r.equipment,
        techniques: r.techniques,
        componentTechniques: r.componentTechniques,
        segment: segments ? r.segment : 'MAIN',
        teamSplit: team && this.teamSplitChoices().includes(r.teamSplit) ? r.teamSplit : 'TOTAL',
        complexGroup: complex ? r.kept.complexGroup ?? 1 : null,
        percentOfRm: r.percentOfRm ?? null,
        rmReps: r.percentOfRm != null ? r.rmReps ?? 1 : null,
        // The line in the official Scaled version, in the line's units
        scaled: this.withScaled()
          ? scaledLineRequest(this.form.controls.rows.at(i).controls.scaled,
            {weightUnit: r.weightUnit, distanceUnit: r.distanceUnit, heightUnit: r.heightUnit},
            // Another movement: only the quantities it takes are sent (D317)
            // (sent as typed while its sheet is still loading)
            r.scaled.changed && r.scaled.movementId !== r.movementId && this.scaledFactsOf(i) ? this.scaledMeasures(i) : undefined)
          : null,
        rules: lineRulesRequest(this.form.controls.rows.at(i).controls.rules,
          {...context, team, distanceRounds: this.distanceRoundsOf(i), distance: measure === 'DISTANCE'}),
        positionValues: r.positionValues
      };
    });
    const minutes = v.minutes != null && v.minutes > 0 ? Math.round(v.minutes * 60) : undefined;
    const vest = this.withVest() && (v.carriedLoad != null || v.carriedLoadFemale != null);
    const text = (value: string) => value.trim() || undefined;
    const repMax = category === 'FOR_LOAD' && structure === 'MAX' ? /^\s*(\d+)\s*RM\s*$/i.exec(v.sets)?.[1] : undefined;
    const rules = wodRulesRequest(this.keptRules, this.form.controls.team, this.form.controls.scaledFormat,
      this.withScaled(), this.form.controls.advanced, this.scoreOptions());
    rules.standardFr = text(v.standardFr) ?? null;
    rules.standardEn = text(v.standardEn) ?? null;
    // The Scaled format sends only what the format has (lot E 5.4)
    const scaledFields = this.scaledFields();
    if (!scaledFields.rounds) rules.scaledRounds = null;
    if (!scaledFields.timeCap) rules.scaledTimeCapSeconds = null;
    if (!scaledFields.scheme) rules.scaledRepScheme = null;
    rules.ladderEnd = startStep && structure !== 'DEATH_BY' ? v.ladderEnd : null;
    rules.rotating = this.has('ROTATION') && v.rotating && v.rows.filter(r => r.segment === 'MAIN').length > 1;
    rules.restAsNeeded = this.has('REST') && v.restAsNeeded;
    rules.timeCapSecondsFemale = this.timed() && this.has('TIME_CAP') && v.minutesFemale != null && v.minutesFemale > 0
      ? Math.round(v.minutesFemale * 60) : null;
    rules.barIntervalSeconds = category === 'FOR_LOAD' && structure === 'MAX' ? v.barIntervalSeconds : null;
    // Reps per round (men's and women's) are Aldebaran's, worked out from the lines (lot E 4.7); the
    // stored values travel back unchanged so a WOD counting distance or time keeps its own
    return fitProfile({
      title: v.title.trim() || this.generateTitle(),
      wodType: category,
      structure,
      scoreType: v.scoreType,
      category: v.family || null,
      isPublic: this.kept.isPublic ?? false,
      competition: this.kept.competition ?? false,
      gymId: this.kept.gymId,
      authorId: this.kept.authorId,
      notesFr: text(v.notesFr),
      notesEn: text(v.notesEn),
      descriptionFr: text(v.descriptionFr),
      descriptionEn: text(v.descriptionEn),
      tiebreakFr: text(v.tiebreakFr),
      tiebreakEn: text(v.tiebreakEn),
      repMax: repMax ? Number(repMax) : this.kept.repMax ?? null,
      repsPerRound: this.kept.repsPerRound,
      timeCapSeconds: this.timed() ? minutes : undefined,
      // A Death by's rounds are those of each window; its rounds field is the last minute (emomRounds)
      rounds: structure === 'DEATH_BY' ? (this.has('ROUNDS') && (v.windowRounds ?? 0) > 1 ? v.windowRounds : null)
        : this.has('ROUNDS') ? v.rounds : null,
      emomRounds: this.has('EMOM_ROUNDS') ? v.rounds ?? undefined : undefined,
      emomInterval: structure === 'EVERY_MINUTE' ? 60
        : (structure === 'EVERY_X' || structure === 'DEATH_BY') && v.everyMinutes ? Math.round(v.everyMinutes * 60)
        : structure === 'DEATH_BY' ? 60 : undefined,
      workSeconds: this.has('WORK') ? v.workSeconds : null,
      restSeconds: this.has('REST') ? v.restSeconds : null,
      ladderStart: startStep ? v.ladderStart : null,
      ladderStep: startStep ? v.ladderStep : null,
      repScheme: values ? values.join('-') : withSets(category) && !complexOn ? v.sets.trim() || undefined : undefined,
      carriedLoad: vest ? v.carriedLoad : null,
      carriedLoadFemale: vest ? v.carriedLoadFemale : null,
      carriedLoadUnit: vest ? this.vestUnit() ?? this.unitService.massUnit() : null,
      teamSize: team ? v.team.size : null,
      teamMode: team ? v.team.mode : null,
      rules,
      blocks: blocksRequest(this.form.controls.advanced),
      teamGroups: teamGroupsRequest(this.form.controls.team),
      movements
    }, this.profile());
  }

  /** The score type follows the category and sub-category. */
  private refreshScoreType(): void {
    const v = this.form.getRawValue();
    const usual = scoreTypeOf(v.category, v.structure);
    const choices = profileOf(this.profiles(), v.category, v.structure)?.scoreTypes;
    this.form.controls.scoreType.setValue(!choices || choices.includes(usual) ? usual : choices[0]);
    this.fitRowMeasures();
  }

  /** A line whose measure the format does not take gets the format's first measure (a Tabata line becomes a max). */
  private fitRowMeasures(): void {
    const choices = measuresOf(this.profile(), this.measures);
    if (choices.length === 0) return;
    for (const row of this.form.controls.rows.controls) {
      if (!choices.includes(row.controls.measure.value)) row.controls.measure.setValue(choices[0]);
    }
  }

  /** "21-15-9", "5 rounds", "3-6-9…", "EMOM 10", "5x5", or nothing (the category name is used). */
  private structureLabel(): string {
    const v = this.form.getRawValue();
    if (this.usesStartStep() && v.structure !== 'DEATH_BY' && v.ladderStart && v.ladderStep) {
      return [0, 1, 2].map(i => (v.ladderStart as number) + i * (v.ladderStep as number)).join('-') + '…';
    }
    if (this.usesValues()) return ladderValues(v.ladder)?.join('-') ?? '';
    if (withSets(v.category) && v.structure === 'COMPLEX') {
      return v.sets.trim() ? this.translate.instant('WOD.QUICK.N_SETS', {count: v.sets.trim()}) : '';
    }
    // A total of maxes (CrossFit Total) when several lines are tested (audit 4.5)
    if (v.category === 'FOR_LOAD' && v.structure === 'MAX' && v.rows.length > 1 && v.sets.trim()) {
      return this.translate.instant('WOD.QUICK.TOTAL_OF', {rm: v.sets.trim()});
    }
    if (withSets(v.category)) return v.sets.trim();
    if ((v.structure === 'ROUNDS' && v.category === 'FOR_TIME') || v.structure === 'MAX_REPS') {
      return v.rounds ? this.translate.instant('WOD.QUICK.N_ROUNDS', {count: v.rounds}) : '';
    }
    // AMRAP 20, Death by, 5 × 1:00 (audit 4.5)
    if (v.category === 'AMRAP' && v.structure === 'ROUNDS') return v.minutes ? `AMRAP ${v.minutes}` : '';
    if (v.structure === 'DEATH_BY') return this.translate.instant('WOD.STRUCTURES.EMOM.DEATH_BY');
    if (v.structure === 'INTERVALS') {
      return v.rounds && v.workSeconds ? `${v.rounds} × ${this.clock(v.workSeconds)}` : '';
    }
    if (v.category === 'EMOM') return v.rounds ? `EMOM ${v.rounds}` : '';
    return '';
  }

  private generateTitle(): string {
    const v = this.form.getRawValue();
    const names = v.rows
      .map(r => usualNameOf(this.usualNames(), r.movementId, this.lineTechniques(r), r.equipment)?.nameEn
        ?? this.movements().find(m => m.id === r.movementId)?.name)
      .filter((n): n is string => !!n);
    const formatName = this.translate.instant('WOD.WOD_TYPES.' + v.category);
    const structure = this.structureLabel();
    // "Back Squat 5x5", "Burpee 3-6-9…"; a timed format first ("AMRAP 20 Burpee", "Death by Burpee", "EMOM 10 Burpee")
    const formatFirst = (v.category === 'AMRAP' && v.structure === 'ROUNDS') || v.category === 'EMOM';
    if (names.length === 1 && structure && !formatFirst) return `${names[0]} ${structure}`.slice(0, 100);
    const parts = [structure || formatName, names.join(' / ')].filter(Boolean);
    return parts.join(' ').slice(0, 100) || formatName;
  }

  /** Category and sub-category of a saved WOD; without a sub-category, the closest one from its fields. */
  private formatOf(wod: WodResponse): {category: WodCategory; structure: string} {
    const category = CATEGORIES.includes(wod.wodType as WodCategory) ? wod.wodType as WodCategory : 'FOR_TIME';
    const structure = wod.structure && STRUCTURES[category].includes(wod.structure)
      ? wod.structure : this.guessStructure(category, wod);
    return {category, structure};
  }

  private guessStructure(category: WodCategory, wod: WodResponse): string {
    const values = ladderValues(wod.repScheme ?? '');
    switch (category) {
      case 'FOR_TIME':
        if ((wod.rounds ?? 0) > 1 || roundsOf(wod.repScheme) != null) return 'ROUNDS';
        if (wod.ladderStart != null) return 'LADDER';
        if (values) return monotone(values) ? 'SCHEME' : 'LADDER';
        return 'SINGLE';
      case 'AMRAP':
        return wod.ladderStart != null ? 'LADDER' : 'ROUNDS';
      case 'EMOM':
        if (wod.workSeconds != null) return 'INTERVALS';
        return wod.emomInterval && wod.emomInterval !== 60 ? 'EVERY_X' : 'EVERY_MINUTE';
      case 'TABATA':
        return (wod.workSeconds ?? 20) === 20 && (wod.restSeconds ?? 10) === 10 ? 'CLASSIC' : 'CUSTOM';
      case 'FOR_LOAD':
        if (/^\s*\d+\s*[x×]\s*\d+\s*$/i.test(wod.repScheme ?? '')) return 'SETS';
        return values ? 'SCHEME' : 'MAX';
      default:
        return STRUCTURES[category][0];
    }
  }

  private fill(wod: WodResponse): void {
    const {category, structure} = this.formatOf(wod);
    const forTimeLadderUp = category === 'FOR_TIME' && structure === 'LADDER' && wod.ladderStart != null;
    const usesValues = category === 'FOR_TIME' && (structure === 'SCHEME' || (structure === 'LADDER' && !forTimeLadderUp));
    this.form.patchValue({
      category,
      structure,
      scoreType: wod.scoreType,
      minutes: wod.timeCapSeconds ? Math.round(wod.timeCapSeconds / 6) / 10 : null,
      minutesFemale: wod.rules?.timeCapSecondsFemale ? Math.round(wod.rules.timeCapSecondsFemale / 6) / 10 : null,
      rounds: (category === 'FOR_TIME' && structure === 'ROUNDS') || structure === 'MAX_REPS'
        ? wod.rounds ?? roundsOf(wod.repScheme) : wod.emomRounds ?? null,
      everyMinutes: wod.emomInterval ? wod.emomInterval / 60 : 1,
      windowRounds: structure === 'DEATH_BY' ? wod.rounds ?? null : null,
      workSeconds: wod.workSeconds ?? null,
      restSeconds: wod.restSeconds ?? null,
      restAsNeeded: wod.rules?.restAsNeeded ?? false,
      barIntervalSeconds: wod.rules?.barIntervalSeconds ?? null,
      ladderUp: forTimeLadderUp,
      ladder: usesValues ? wod.repScheme ?? '' : '21-15-9',
      ladderStart: wod.ladderStart ?? (structure === 'DEATH_BY' ? 1 : 3),
      ladderStep: wod.ladderStep ?? (structure === 'DEATH_BY' ? 1 : 3),
      ladderEnd: wod.rules?.ladderEnd ?? null,
      rotating: wod.rules?.rotating ?? false,
      sets: !withSets(category) ? ''
        : structure === 'COMPLEX' ? String(wod.movements[0]?.sets ?? parseSets(wod.repScheme ?? '')?.sets ?? '')
          : wod.repScheme ?? '',
      carriedLoad: wod.carriedLoad ?? null,
      carriedLoadFemale: wod.carriedLoadFemale ?? null,
      title: wod.title ?? '',
      family: wod.category ?? null,
      notesFr: wod.notesFr ?? '', notesEn: wod.notesEn ?? '',
      descriptionFr: wod.descriptionFr ?? '', descriptionEn: wod.descriptionEn ?? '',
      tiebreakFr: wod.tiebreakFr ?? '', tiebreakEn: wod.tiebreakEn ?? '',
      standardFr: wod.rules?.standardFr ?? '', standardEn: wod.rules?.standardEn ?? ''
    });
    this.keptRules = {...(wod.rules ?? {})};
    this.pendingAutoTitle = wod.title ?? null;
    this.kept = {isPublic: wod.isPublic, competition: wod.competition, gymId: wod.gymId, authorId: wod.authorId,
      repMax: wod.repMax ?? null, repsPerRound: wod.repsPerRound};
    this.form.setControl('team', teamForm(wod));
    this.form.setControl('scaledFormat', scaledFormatForm(wod));
    this.form.setControl('advanced', advancedForm(wod));
    if (wod.rules?.followsWodId) {
      this.wodService.getWod(wod.rules.followsWodId).subscribe({
        next: followed => this.form.controls.advanced.controls.followsTitle.setValue(followed.title),
        error: () => {}
      });
    }
    this.vestUnit.set(wod.carriedLoadUnit ?? null);
    const r = wod.rules ?? {};
    this.withScaled.set(wod.movements.some(wm => !!wm.scaled || !!wm.rules?.scaledOnly || !!wm.rules?.scaledRemoved)
      || [r.scaledRounds, r.scaledTimeCapSeconds, r.scaledRepScheme].some(x => x != null && x !== ''));
    const shared = this.sharedReps();
    // Buy-in lines first, cash-out lines last, whatever their order in older WODs
    const rank = (wm: WodMovementResponse) => SEGMENTS.indexOf(wm.segment ?? 'MAIN');
    [...wod.movements].sort((a, b) => rank(a) - rank(b) || a.orderIndex - b.orderIndex).forEach(wm => {
      const measure = this.measureOf(wm);
      this.form.controls.rows.push(this.row({
        movementId: wm.movement.id,
        measure,
        reps: measure === 'REPS' && !shared ? wm.repsScheme ?? '' : '',
        distance: wm.distance ?? null, calories: wm.calories ?? null, caloriesFemale: wm.caloriesFemale ?? null,
        durationSeconds: wm.durationSeconds ?? null,
        weight: wm.weight ?? null, weightFemale: wm.weightFemale ?? null,
        height: wm.height ?? null, heightFemale: wm.heightFemale ?? null,
        equipment: wm.equipment ?? [], techniques: wm.techniques ?? [],
        componentTechniques: wm.componentTechniques ?? [],
        segment: wm.segment ?? 'MAIN',
        teamSplit: wm.teamSplit ?? 'TOTAL',
        percentOfRm: wm.percentOfRm ?? null,
        rmReps: wm.rmReps ?? null,
        weightUnit: wm.weightUnit ?? undefined,
        heightUnit: wm.heightUnit ?? undefined,
        distanceUnit: wm.distanceUnit ?? undefined,
        positionValues: wm.positionValues ?? [],
        kept: {length: wm.length, lengthUnit: wm.lengthUnit, durationDisplayUnit: wm.durationDisplayUnit,
          notesEn: wm.notesEn, notesFr: wm.notesFr, complexGroup: wm.complexGroup, sets: wm.sets}
      }, wm.scaled, wm));
      this.loadDetail(wm.movement.id);
      if (wm.scaled) this.loadDetail(wm.scaled.movement.id);
    });
  }

  /** Measure of a saved line: max reps, distance, calories, a time without reps, else reps. */
  private measureOf(wm: WodMovementResponse): Measure {
    if (/^max\b/i.test(wm.repsScheme ?? '')) return 'MAX';
    if (wm.distance != null) return 'DISTANCE';
    if (wm.calories != null || wm.caloriesFemale != null) return 'CALORIES';
    if (wm.durationSeconds != null && !wm.repsScheme) return 'TIME';
    return 'REPS';
  }

  private row(v: Partial<Omit<ReturnType<MovementRow['getRawValue']>, 'scaled' | 'rules'>> = {},
              scaled?: WodMovementResponse['scaled'], line?: WodMovementResponse): MovementRow {
    const number = (value?: number | null) => new FormControl<number | null>(value ?? null, Validators.min(0));
    return new FormGroup({
      movementId: new FormControl<number | null>(v.movementId ?? null, Validators.required),
      measure: new FormControl<Measure>(v.measure ?? 'REPS', {nonNullable: true}),
      reps: new FormControl<string>(v.reps ?? '', {nonNullable: true, validators: Validators.maxLength(50)}),
      distance: number(v.distance), calories: number(v.calories), caloriesFemale: number(v.caloriesFemale),
      durationSeconds: number(v.durationSeconds),
      weight: number(v.weight), weightFemale: number(v.weightFemale),
      height: number(v.height), heightFemale: number(v.heightFemale),
      equipment: new FormControl<string[]>(v.equipment ?? [], {nonNullable: true}),
      techniques: new FormControl<string[]>(v.techniques ?? [], {nonNullable: true}),
      componentTechniques: new FormControl<ComponentTechnique[]>(v.componentTechniques ?? [], {nonNullable: true}),
      segment: new FormControl<WodSegment>(v.segment ?? 'MAIN', {nonNullable: true}),
      teamSplit: new FormControl<TeamSplit>(v.teamSplit ?? 'TOTAL', {nonNullable: true}),
      percentOfRm: new FormControl<number | null>(v.percentOfRm ?? null, [Validators.min(1), Validators.max(150)]),
      rmReps: new FormControl<number | null>(v.rmReps ?? 1),
      weightUnit: new FormControl<string>(v.weightUnit ?? this.unitService.massUnit(), {nonNullable: true}),
      heightUnit: new FormControl<string>(v.heightUnit ?? (this.metric() ? 'CENTIMETERS' : 'INCHES'), {nonNullable: true}),
      scaled: scaledLineGroup(scaled),
      distanceUnit: new FormControl<string>(v.distanceUnit ?? 'METERS', {nonNullable: true}),
      rules: lineRulesForm(line),
      positionValues: new FormControl<PositionValue[]>(v.positionValues ?? [], {nonNullable: true}),
      kept: new FormControl<KeptLine>(v.kept ?? {}, {nonNullable: true})
    });
  }

  /** The movement sheet of a row and the usual name it reads under, once loaded. */
  private factsOf(index: number): LineFacts | null {
    const r = this.form.controls.rows.at(index).getRawValue();
    const detail = r.movementId == null ? null : this.details()[r.movementId];
    if (!detail) return null;
    const option = usualNameOf(this.usualNames(), r.movementId, this.lineTechniques(r), r.equipment);
    const usual = option
      ? detail.usualNames?.find(u => u.nameEn === option.nameEn) ?? {techniques: option.techniques, equipment: option.equipment}
      : null;
    return {detail, usual, reference: this.referenceData()};
  }

  /** The sheet of a row's Scaled movement and the usual name it reads under, once loaded. */
  private scaledFactsOf(index: number): LineFacts | null {
    const v = this.form.controls.rows.at(index).controls.scaled.getRawValue();
    const detail = v.movementId == null ? null : this.details()[v.movementId];
    if (!detail) return null;
    const option = usualNameOf(this.usualNames(), v.movementId, v.techniques, v.equipment);
    const usual = option
      ? detail.usualNames?.find(u => u.nameEn === option.nameEn) ?? {techniques: option.techniques, equipment: option.equipment}
      : null;
    return {detail, usual, reference: this.referenceData()};
  }

  private loadDetail(id: number, then?: (detail: MovementResponse) => void): void {
    const known = this.details()[id];
    if (known) {
      then?.(known);
      return;
    }
    this.movementService.getMovement(id).subscribe(detail => {
      this.details.update(d => ({...d, [id]: detail}));
      then?.(detail);
    });
  }
}

/** The implement whose real sizes are offered (D155), or null for a free load. */
function sized(equipment: string | null): Implement | null {
  switch (equipment) {
    case 'KETTLEBELL': return 'KETTLEBELL';
    case 'DUMBBELL': return 'DUMBBELL';
    case 'MEDICINE_BALL': return 'MEDBALL';
    default: return null;
  }
}
