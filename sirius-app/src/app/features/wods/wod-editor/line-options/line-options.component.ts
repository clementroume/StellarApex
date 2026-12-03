import {ChangeDetectionStrategy, Component, computed, inject, input, signal} from '@angular/core';
import {ReactiveFormsModule} from '@angular/forms';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {HlmInput} from '@spartan-ng/helm/input';
import {HlmTextarea} from '@spartan-ng/helm/textarea';
import {NativeSelectDirective} from '../../../../shared/component/native-select/native-select.directive';
import {PerformedBy} from '../../../../api/aldebaran/models/wod.model';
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
  readonly revision = input(0);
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
