import {ChangeDetectionStrategy, Component, ElementRef, HostListener, inject, OnInit, signal, viewChild} from '@angular/core';
import {NgIcon, provideIcons} from '@ng-icons/core';
import {heroBell} from '@ng-icons/heroicons/outline';
import {TranslatePipe} from '@ngx-translate/core';
import {HlmButton} from '@spartan-ng/helm/button';
import {UnreadNotificationsService} from '../../services/unread-notifications.service';
import {NotificationPanelComponent} from './notification-panel.component';

/**
 * The bell of the top bar (lot G, D296): unread count, and the notifications panel. The navbar
 * defers the bell until idle and the bell defers its panel until the first opening, so neither
 * weighs on the initial bundle.
 */
@Component({
  selector: 'app-notification-bell',
  standalone: true,
  imports: [NgIcon, TranslatePipe, HlmButton, NotificationPanelComponent],
  template: `
    <button #bell hlmBtn variant="ghost" size="icon" type="button" class="relative" data-slot="notification-bell"
            (click)="toggle()"
            aria-haspopup="dialog" [attr.aria-expanded]="open()"
            [attr.aria-label]="(unread.unread() > 0 ? 'NOTIFICATIONS.BELL_UNREAD' : 'NOTIFICATIONS.BELL')
              | translate: {count: unread.unread()}">
      <ng-icon name="heroBell" size="1.25rem" aria-hidden="true"/>
      @if (unread.unread() > 0) {
        <span class="absolute top-0.5 right-0.5 min-w-4 h-4 px-1 rounded-full bg-primary text-primary-content text-xs font-bold leading-4 text-center tabular-nums"
              aria-hidden="true">{{ unread.unread() > 9 ? '9+' : unread.unread() }}</span>
      }
    </button>
    @defer (when open()) {
      @if (open()) {
        <app-notification-panel (closed)="close(true)"/>
      }
    }
  `,
  host: {class: 'relative'},
  viewProviders: [provideIcons({heroBell})],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NotificationBellComponent implements OnInit {
  // --- INJECTIONS ---
  protected readonly unread = inject(UnreadNotificationsService);
  private readonly host = inject(ElementRef<HTMLElement>);

  // --- STATE (SIGNALS & VARIABLES) ---
  readonly open = signal(false);
  private readonly bell = viewChild.required<ElementRef<HTMLButtonElement>>('bell');

  // --- LIFECYCLE ---
  ngOnInit(): void {
    this.unread.start();
  }

  // --- ACTIONS & EVENTS ---
  toggle(): void {
    if (this.open()) {
      this.close(false);
    } else {
      this.open.set(true);
      this.unread.refresh();
    }
  }

  /** Closes the panel; gives the focus back to the bell after a key or a button. */
  close(refocus: boolean): void {
    if (!this.open()) return;
    this.open.set(false);
    if (refocus) this.bell().nativeElement.focus();
  }

  @HostListener('document:keydown.escape')
  onEscape(): void {
    this.close(true);
  }

  @HostListener('document:click', ['$event'])
  onDocumentClick(event: MouseEvent): void {
    if (this.open() && !this.host.nativeElement.contains(event.target as Node)) {
      this.close(false);
    }
  }
}
