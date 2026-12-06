import {ChangeDetectionStrategy, Component, inject} from '@angular/core';
import {RouterLink} from '@angular/router';
import {TranslatePipe} from '@ngx-translate/core';
import {NgIcon} from '@ng-icons/core';
import {SpacesService} from '../spaces.service';

/** Mobile tab bar (D40): one thumb-sized tab per space, above the iOS home indicator. */
@Component({
  selector: 'app-bottom-nav',
  standalone: true,
  imports: [RouterLink, TranslatePipe, NgIcon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <nav class="md:hidden fixed inset-x-0 bottom-0 z-40 border-t border-foreground/5 bg-card/90 backdrop-blur pb-[env(safe-area-inset-bottom)]"
         [attr.aria-label]="'NAVBAR.SPACES.LABEL' | translate">
      <ul class="flex">
        @for (space of spacesService.spaces(); track space.key) {
          <li class="flex-1">
            <a [routerLink]="space.link"
               class="group flex flex-col items-center justify-center gap-0.5 h-16 text-[11px] font-semibold text-muted-foreground aria-[current=page]:text-foreground aria-[current=page]:font-bold"
               [attr.aria-current]="spacesService.current()?.key === space.key ? 'page' : null">
              <span class="grid place-items-center h-7 w-13 rounded-full group-aria-[current=page]:bg-nav-pill group-aria-[current=page]:text-nav-pill-content">
                <ng-icon [name]="space.icon" size="1.35rem" aria-hidden="true"/>
              </span>
              <span class="truncate max-w-full px-1">{{ space.label | translate }}</span>
            </a>
          </li>
        }
      </ul>
    </nav>
  `
})
export class BottomNavComponent {
  // --- INJECTIONS ---
  protected readonly spacesService = inject(SpacesService);
}
