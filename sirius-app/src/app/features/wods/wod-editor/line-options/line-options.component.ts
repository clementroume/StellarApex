import {ChangeDetectionStrategy, Component, computed, inject, input, signal} from '@angular/core';
import {ReactiveFormsModule} from '@angular/forms';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {HlmInput} from '@spartan-ng/helm/input';
import {HlmTextarea} from '@spartan-ng/helm/textarea';
import {NativeSelectDirective} from '../../../../shared/component/native-select/native-select.directive';
import {FormatProfile, PerformedBy} from '../../../../api/aldebaran/models/wod.model';
import {hasLineOptions, LineRulesForm} from '../wod-editor.form';

/**
 * "More options" of a WOD line (lot E), folded: men / women reps, distance per rep, reps added every N
 * rounds, bodyweight multiple, cut-off, Unbroken, Max reps, team options, the carried load on this line and
 * the movement standard. Each option shows the pastille it writes on the whiteboard.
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
  /** The carried load is on some lines only: each line says whether it carries it. */
  readonly carriedSome = input(false);
  /** The format's profile: options it does not take are not offered (null while it loads: all). */
  readonly profile = input<FormatProfile | null>(null);
  protected readonly allowsBodyweight = computed(() => (this.profile()?.loads.includes('BODYWEIGHT') ?? true) && this.loadable());
  protected readonly allowsCutoff = computed(() => this.profile()?.cutoff ?? true);
  protected readonly allowsMax = computed(() => (this.profile()?.quantities.includes('MAX') ?? true) && this.maxShown());
  readonly revision = input(0);
  // What the line's movement and measure take (lot E, 5 ter); a value already set stays shown
  /** Reps written on the line (not the WOD's, not a distance or a time): women's reps. */
  readonly repsShown = input(true);
  /** The movement covers ground: distance per rep. */
  readonly advancing = input(true);
  /** The format repeats rounds: reps added every N rounds. */
  readonly increments = input(true);
  /** A set to keep unbroken: not a strength set, not a distance or a time. */
  readonly unbrokenShown = input(true);
  /** A max of calories or distance (max reps is the measure itself). */
  readonly maxShown = input(true);
  /** The movement takes a load: bodyweight multiple. */
  readonly loadable = input(true);
  readonly open = signal(false);
  protected readonly performers: PerformedBy[] = ['MEN', 'WOMEN'];

  // --- COMPUTED STATE ---
  /** The user's language first for the standard; the other one folded. */
  protected readonly primary = computed(() => (this.translate.currentLang() ?? this.translate.fallbackLang()) === 'fr' ? 'Fr' : 'En');
  protected readonly secondary = computed(() => this.primary() === 'Fr' ? 'En' : 'Fr');

  // --- HELPERS ---
  isSet(): boolean {
    this.revision();
    return hasLineOptions(this.group());
  }
}
