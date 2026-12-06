import {ChangeDetectionStrategy, Component, input, output} from '@angular/core';
import {NgIcon, provideIcons} from '@ng-icons/core';

import {HlmButton} from '@spartan-ng/helm/button';
import {HlmBadge} from '@spartan-ng/helm/badge';
import {TranslatePipe} from '@ngx-translate/core';
import {heroChevronLeft} from '@ng-icons/heroicons/outline';
@Component({
  viewProviders: [provideIcons({heroChevronLeft})],
  selector: 'app-detail-header',
  standalone: true,
  imports: [NgIcon, HlmButton, HlmBadge, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mb-6 flex flex-col gap-4 md:flex-row md:items-end md:justify-between">
      <div class="flex items-center gap-2.5 min-w-0">
        <button hlmBtn variant="outline" size="icon" class="shrink-0" (click)="back.emit()"
                [attr.aria-label]="'GLOBAL.BACK' | translate">
          <ng-icon name="heroChevronLeft" size="1.25rem" aria-hidden="true"/>
        </button>
        <h1 class="text-[1.625rem] md:text-3xl font-extrabold tracking-tight leading-tight min-w-0">
          {{ title() }}
          @if (subtitle()) {
            <span class="text-lg text-muted-foreground font-semibold ml-1">{{ plainSubtitle() ? subtitle() : '(' + subtitle() + ')' }}</span>
          }
        </h1>
      </div>
      <div class="flex flex-wrap items-center gap-2 empty:hidden">
        @if (badgeText()) {
          <span hlmBadge>{{ badgeText() }}</span>
        }
        <!-- Optional right-hand content (e.g. a link to related content) -->
        <ng-content></ng-content>
      </div>
    </div>
  `
})
export class DetailHeaderComponent {
  title = input.required<string>();
  subtitle = input<string>();
  /** Shows the subtitle without its parentheses. */
  plainSubtitle = input<boolean>(false);
  badgeText = input<string>();
  back = output<void>();
}
