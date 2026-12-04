import {ChangeDetectionStrategy, Component, computed, input} from '@angular/core';
import {ReactiveFormsModule} from '@angular/forms';
import {TranslatePipe} from '@ngx-translate/core';
import {NgIcon, provideIcons} from '@ng-icons/core';
import {heroPlus, heroTrash} from '@ng-icons/heroicons/outline';
import {HlmButton} from '@spartan-ng/helm/button';
import {HlmInput} from '@spartan-ng/helm/input';
import {NativeSelectDirective} from '../../../../shared/component/native-select/native-select.directive';
import {RelayHandover, TeamMode, TeamScoreMode} from '../../../../api/aldebaran/models/wod.model';
import {TeamForm, teamGroupForm} from '../wod-editor.form';
import {ScoreOptions} from '../format-profile';

/**
 * Team tab of the WOD editor (lot E): size, mode, team score, an imposed men / women composition (free by
 * default) and relay groups (sizes adding up to the team, sexes within the composition; checked by Aldebaran).
 */
@Component({
  selector: 'app-editor-team',
  standalone: true,
  viewProviders: [provideIcons({heroPlus, heroTrash})],
  imports: [ReactiveFormsModule, TranslatePipe, NgIcon, HlmButton, HlmInput, NativeSelectDirective],
  templateUrl: './editor-team.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class EditorTeamComponent {
  // --- STATE (SIGNALS & VARIABLES) ---
  readonly group = input.required<TeamForm>();
  /** Bumped by the editor on every form change (OnPush: the form changes outside the inputs). */
  readonly revision = input(0);

  protected readonly sizes = [2, 3, 4, 5, 6];
  protected readonly modes: TeamMode[] = ['YOU_GO_I_GO', 'SPLIT', 'SYNCHRO', 'PARALLEL', 'STAGGERED'];
  /** The score options of the WOD (null while unknown: all offered). */
  readonly options = input<ScoreOptions | null>(null);
  /** Team scores computed from the members, offered for the score type only (lot E 6.1). */
  protected readonly scoreModes = computed<TeamScoreMode[]>(() =>
    this.options()?.teamScoreModes ?? ['SUM_OF_MEMBER_BESTS', 'TOTAL_LOAD_LIFTED', 'SUM_OF_GROUP_TIMES']);
  /** Handing over every round needs rounds (lot E 6.2). */
  protected readonly handovers = computed<RelayHandover[]>(() => {
    const all: RelayHandover[] = ['WHOLE_WOD', 'EVERY_SET', 'EVERY_ROUND'];
    return this.options()?.everyRound === false ? all.filter(h => h !== 'EVERY_ROUND') : all;
  });

  // --- ACTIONS & EVENTS ---
  /** Turns relay groups on with one group per athlete, or adds a group. */
  addGroup(): void {
    this.group().controls.groups.push(teamGroupForm());
  }

  removeGroup(index: number): void {
    this.group().controls.groups.removeAt(index);
  }

  toggleRelay(on: boolean): void {
    const g = this.group();
    g.controls.relayGroups.setValue(on);
    if (on && g.controls.groups.length === 0) {
      for (let i = 0; i < g.controls.size.value; i++) g.controls.groups.push(teamGroupForm());
    }
  }
}
