import {ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked} from '@angular/core';
import {ReactiveFormsModule} from '@angular/forms';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {HlmInput} from '@spartan-ng/helm/input';
import {HlmTextarea} from '@spartan-ng/helm/textarea';
import {NativeSelectDirective} from '../../../../shared/component/native-select/native-select.directive';
import {FormatProfile, PerformedBy} from '../../../../api/aldebaran/models/wod.model';
import {LineRulesForm} from '../wod-editor.form';

/** Options opened by a "+" chip. */
export type LineOption = 'REP_DISTANCE' | 'DISTANCE_SCHEME' | 'INCREMENT' | 'BODYWEIGHT' | 'CUTOFF' | 'TEAM' | 'STANDARD';

/**
 * Options of a WOD line (lot E, 5 quater), never folded: each option the format and the movement allow is a "+"
 * chip that opens its field on the line (distance per rep, reps added every N rounds, bodyweight
 * multiple, cut-off, team options, the movement standard); Unbroken, Max and the carried load are toggle chips. An
 * option already set is shown; an empty one closes when the editor tidies its lines (format, tab or line
 * changed: `collapse`), and one the line no longer takes is never shown. Men / women reps sit with the reps. The standard is written in the user's language; the other one is kept unchanged.
 */
@Component({
  selector: 'app-line-options',
  standalone: true,
  imports: [ReactiveFormsModule, TranslatePipe, HlmInput, HlmTextarea, NativeSelectDirective],
  templateUrl: './line-options.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class LineOptionsComponent {
  // --- INJECTIONS ---
  private readonly translate = inject(TranslateService);

  // --- STATE (SIGNALS & VARIABLES) ---
  readonly group = input.required<LineRulesForm>();
  readonly team = input(false);
  /** The team's composition is imposed and mixed: a line may be done by the men or the women only (3.7). */
  readonly mixed = input(false);
  /** Athletes working at once never exceed the team. */
  readonly teamSize = input<number | null>(null);
  /** The carried load is on some lines only: each line says whether it carries it. */
  readonly carriedSome = input(false);
  /** The format's profile: options it does not take are not offered (null while it loads: all). */
  readonly profile = input<FormatProfile | null>(null);
  protected readonly allowsBodyweight = computed(() => (this.profile()?.loads.includes('BODYWEIGHT') ?? true) && this.loadable());
  protected readonly allowsCutoff = computed(() => this.profile()?.cutoff ?? true);
  protected readonly allowsMax = computed(() => (this.profile()?.quantities.includes('MAX') ?? true) && this.maxShown());
  readonly revision = input(0);
  // What the line's movement and measure take (lot E, 5 ter); a value already set stays shown
  /** The movement covers ground: distance per rep. */
  readonly advancing = input(true);
  /** A distance line of a format that repeats rounds: distances per round ("200-400-600"). */
  readonly distanceRounds = input(false);
  /** The unit of the line's distance, which the distances per round share. */
  readonly distanceUnitLabel = input('');
  /** The format repeats rounds: reps added every N rounds. */
  readonly increments = input(true);
  /** A set to keep unbroken: not a strength set, not a distance or a time. */
  readonly unbrokenShown = input(true);
  /** A max of calories or distance (max reps is the measure itself). */
  readonly maxShown = input(true);
  /** The movement takes a load: bodyweight multiple. */
  readonly loadable = input(true);
  /** Bumped by the editor when it tidies its lines: options opened but left empty close. */
  readonly collapse = input(0);
  /** Options opened by their chip on this line. */
  readonly opened = signal<ReadonlySet<LineOption>>(new Set());
  protected readonly performers: PerformedBy[] = ['MEN', 'WOMEN'];
  /** Units of a distance per rep (a 5-ft section of lunges, 1 m of a broad jump). */
  protected readonly repDistanceUnits = ['METERS', 'FEET', 'YARDS'];

  /** The unit of the distance per rep: the line's own, metres for a new one. */
  repDistanceUnit(): string {
    this.revision();
    return this.group().controls.kept.value.repDistanceUnit ?? 'METERS';
  }

  setRepDistanceUnit(unit: string): void {
    const kept = this.group().controls.kept;
    kept.setValue({...kept.value, repDistanceUnit: unit});
  }

  // --- COMPUTED STATE ---
  /** The standard is written in the user's language. */
  protected readonly primary = computed(() => (this.translate.currentLang() ?? this.translate.fallbackLang()) === 'fr' ? 'Fr' : 'En');

  constructor() {
    effect(() => {
      if (this.collapse() > 0) untracked(() => this.opened.set(new Set()));
    });
  }

  // --- ACTIONS & EVENTS ---
  openOption(option: LineOption): void {
    this.opened.update(s => new Set([...s, option]));
  }

  // --- HELPERS ---
  /** The standard's language: the user's, or the one a coach already wrote it in. */
  standardLang(): 'Fr' | 'En' {
    this.revision();
    const c = this.group().controls;
    const other = this.primary() === 'Fr' ? 'En' : 'Fr';
    return !c['standard' + this.primary() as 'standardFr'].value.trim() && c['standard' + other as 'standardFr'].value.trim()
      ? other : this.primary();
  }

  /** Options the line may take, in chip order. */
  available(): LineOption[] {
    const options: [LineOption, boolean][] = [
      ['REP_DISTANCE', this.advancing()],
      ['DISTANCE_SCHEME', this.distanceRounds()],
      ['INCREMENT', this.increments()],
      ['BODYWEIGHT', this.allowsBodyweight()],
      ['CUTOFF', this.allowsCutoff()],
      ['TEAM', this.team()],
      ['STANDARD', true]
    ];
    return options.filter(([, ok]) => ok).map(([option]) => option);
  }

  /** Whether an option's field shows: already set, or opened while the line takes it. */
  shown(option: LineOption): boolean {
    this.revision();
    return this.isSet(option) || (this.opened().has(option) && this.available().includes(option));
  }

  private isSet(option: LineOption): boolean {
    const c = this.group().controls;
    switch (option) {
      case 'REP_DISTANCE': return c.repDistance.value != null;
      case 'DISTANCE_SCHEME': return !!c.distanceScheme.value.trim();
      case 'INCREMENT': return c.repsIncrement.value != null || c.repsIncrementEveryRounds.value != null;
      case 'BODYWEIGHT': return c.bodyweightRatio.value != null || c.bodyweightRatioFemale.value != null;
      case 'CUTOFF': return c.cutoffSeconds.value != null || c.cutoffSecondsFemale.value != null;
      case 'TEAM': return c.workersAtOnce.value != null || c.performedBy.value != null
        || c.athletesOnImplement.value != null || c.partnerHoldLine.value != null;
      case 'STANDARD': return !!(c.standardEn.value?.trim() || c.standardFr.value?.trim());
    }
  }
}
