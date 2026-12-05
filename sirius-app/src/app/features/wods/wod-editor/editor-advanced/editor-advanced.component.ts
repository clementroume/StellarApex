import {ChangeDetectionStrategy, Component, computed, DestroyRef, inject, input, signal} from '@angular/core';
import {HttpContext} from '@angular/common/http';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {FormGroup, ReactiveFormsModule} from '@angular/forms';
import {catchError, debounceTime, distinctUntilChanged, map, of, Subject, switchMap} from 'rxjs';
import {TranslatePipe} from '@ngx-translate/core';
import {NgIcon, provideIcons} from '@ng-icons/core';
import {heroDocumentDuplicate, heroPlus, heroTrash} from '@ng-icons/heroicons/outline';
import {HlmButton} from '@spartan-ng/helm/button';
import {HlmInput} from '@spartan-ng/helm/input';
import {NativeSelectDirective} from '../../../../shared/component/native-select/native-select.directive';
import {CarriedLoadType, FormatProfile, ScoreMode, WodSummaryResponse} from '../../../../api/aldebaran/models/wod.model';
import {WodService} from '../../../../api/aldebaran/services/wod.service';
import {BYPASS_LOADER} from '../../../../core/interceptors/loading.interceptor';
import {AdvancedForm, blockForm} from '../wod-editor.form';
import {ScoreOptions} from '../format-profile';

/** The advanced functions of the editor, rare on purpose: each one a switch that opens its fields. */
type AdvancedSwitch = 'blocksOn' | 'carriedOn' | 'partitioned' | 'timeGainOn' | 'followsOn' | 'scoreOn';

/**
 * Advanced tab of the WOD editor (lot E): blocks (each line then picks its block), carried load (vest or
 * backpack, men / women, all lines or some, optional), partition, time gained, linked WOD (searched by title)
 * and the particular score modes. The carried load values live in the editor's main form.
 */
@Component({
  selector: 'app-editor-advanced',
  standalone: true,
  viewProviders: [provideIcons({heroDocumentDuplicate, heroPlus, heroTrash})],
  imports: [ReactiveFormsModule, TranslatePipe, NgIcon, HlmButton, HlmInput, NativeSelectDirective],
  templateUrl: './editor-advanced.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class EditorAdvancedComponent {
  // --- INJECTIONS ---
  private readonly wodService = inject(WodService);
  private readonly destroyRef = inject(DestroyRef);

  // --- STATE (SIGNALS & VARIABLES) ---
  readonly group = input.required<AdvancedForm>();
  /** The editor's main form: carried load values (men / women) live there. */
  readonly mainForm = input.required<FormGroup>();
  readonly massLabel = input('kg');
  readonly revision = input(0);
  /** The format's profile: functions it does not take are not offered (null while it loads: all). */
  readonly profile = input<FormatProfile | null>(null);

  /** The score options of the WOD (null while unknown: all offered), lot E 7.1-7.5. */
  readonly options = input<ScoreOptions | null>(null);
  /** The WOD's box (null: personal): the search offers only the WODs it may follow (audit 7.7). */
  readonly linkGymId = input<number | null>(null);

  private readonly allSwitches: AdvancedSwitch[] = ['blocksOn', 'carriedOn', 'partitioned', 'timeGainOn', 'followsOn', 'scoreOn'];
  protected readonly switches = computed(() => {
    const profile = this.profile();
    const options = this.options();
    // The special score: something to choose for this WOD (sum of round times, attempts, the longer wins)
    const special = !options || options.roundTimes || options.attempts || options.longerWins;
    return this.allSwitches.filter(name =>
      (name !== 'blocksOn' && name !== 'timeGainOn' || !profile || profile.blocks)
      && (name !== 'timeGainOn' || !options || options.timeGain)
      && (name !== 'carriedOn' || !profile || profile.carriedLoad)
      && (name !== 'partitioned' || !profile || profile.wodType === 'FOR_TIME')
      && (name !== 'scoreOn' || special));
  });
  protected readonly loadTypes: CarriedLoadType[] = ['VEST', 'BACKPACK'];
  /** The sum of round times ranks a For Time's time only (lot E 7.1). */
  protected readonly scoreModes = computed<ScoreMode[]>(() =>
    this.options()?.roundTimes === false ? ['NORMAL'] : ['NORMAL', 'SUM_OF_ROUND_TIMES']);
  protected readonly results = signal<WodSummaryResponse[]>([]);
  private readonly search$ = new Subject<string>();

  // --- LIFECYCLE ---
  constructor() {
    this.search$.pipe(
      map(query => query.trim()),
      debounceTime(300),
      distinctUntilChanged(),
      switchMap(query => query.length < 2 ? of([]) : this.wodService
        .getWods({search: query, scope: 'LINKABLE', gymId: this.linkGymId() ?? undefined}, 0, 8,
          new HttpContext().set(BYPASS_LOADER, true))
        .pipe(map(slice => slice.content), catchError(() => of([])))),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(list => this.results.set(list));
  }

  // --- ACTIONS & EVENTS ---
  /** Turns a function on or off; blocks start with two, the usual "Bloc 1 / Bloc 2". */
  toggle(name: AdvancedSwitch, on: boolean): void {
    const g = this.group();
    g.controls[name].setValue(on);
    if (name === 'blocksOn' && on && g.controls.blocks.length === 0) {
      g.controls.blocks.push(blockForm());
      g.controls.blocks.push(blockForm());
    }
  }

  addBlock(duplicate = false): void {
    const blocks = this.group().controls.blocks;
    const last = blocks.length ? blocks.at(blocks.length - 1).getRawValue() : null;
    blocks.push(blockForm(duplicate && last ? {
      rounds: last.rounds, restAfterSeconds: last.restAfterSeconds,
      timeCapSeconds: last.timeCapMinutes != null ? last.timeCapMinutes * 60 : null
    } : undefined));
  }

  removeBlock(index: number): void {
    this.group().controls.blocks.removeAt(index);
  }

  search(query: string): void {
    this.search$.next(query);
  }

  pickFollowed(wod: WodSummaryResponse): void {
    this.group().patchValue({followsWodId: wod.id, followsTitle: wod.title});
    this.results.set([]);
  }

  clearFollowed(): void {
    this.group().patchValue({followsWodId: null, followsTitle: ''});
  }

  isOn(name: AdvancedSwitch): boolean {
    return this.group().controls[name].value;
  }
}
