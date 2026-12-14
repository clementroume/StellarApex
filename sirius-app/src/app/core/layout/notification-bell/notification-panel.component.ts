import {ChangeDetectionStrategy, Component, computed, ElementRef, inject, OnInit, output, signal, viewChild} from '@angular/core';
import {Router} from '@angular/router';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {HlmButton} from '@spartan-ng/helm/button';
import {AuthService} from '../../../api/antares/services/auth.service';
import {NotificationFeedService} from '../../../api/antares/services/notification-feed.service';
import {NotificationResponse} from '../../../api/antares/models/notification.model';
import {UnreadNotificationsService} from '../../services/unread-notifications.service';
import {notificationText, NotificationText, timeAgo} from './notification.utils';

const PAGE = 20;

/** One row of the panel: the notification and its text in the language shown. */
interface Row {
  notification: NotificationResponse;
  text: NotificationText;
  ago: string;
}

/**
 * The notifications panel (lazy chunk of the bell): newest first, a click marks it read and opens
 * the class, "Mark all as read", more by pages. During a support session nothing is marked read
 * (the marks belong to the user, Antares refuses them).
 */
@Component({
  selector: 'app-notification-panel',
  standalone: true,
  imports: [TranslatePipe, HlmButton],
  template: `
    <section #panel role="dialog" tabindex="-1" aria-labelledby="notifications-title"
             class="fixed inset-x-3 top-16 z-50 flex max-h-[70vh] flex-col rounded-3xl bg-card shadow-lift outline-none md:absolute md:inset-x-auto md:right-0 md:top-12 md:w-96">
      <header class="flex items-center justify-between gap-2 px-4 pt-4 pb-2">
        <h2 id="notifications-title" class="text-lg font-bold">{{ 'NOTIFICATIONS.TITLE' | translate }}</h2>
        @if (canMarkRead() && hasUnread()) {
          <button hlmBtn variant="link" size="sm" type="button" (click)="markAll()">
            {{ 'NOTIFICATIONS.MARK_ALL' | translate }}
          </button>
        }
      </header>
      <div class="overflow-y-auto px-2 pb-3">
        @if (error()) {
          <p class="px-2 py-4 text-sm text-destructive">{{ 'NOTIFICATIONS.ERROR' | translate }}</p>
        } @else if (rows().length === 0 && !loading()) {
          <p class="px-2 py-4 text-sm text-muted-foreground">{{ 'NOTIFICATIONS.EMPTY' | translate }}</p>
        }
        <ul class="flex flex-col">
          @for (row of rows(); track row.notification.id) {
            <li>
              <button type="button" (click)="openRow(row.notification)"
                      class="flex w-full gap-3 rounded-2xl px-2 py-3 text-left hover:bg-sunken"
                      [class.font-semibold]="!row.notification.read">
                <span class="mt-1.5 size-2 shrink-0 rounded-full"
                      [class.bg-primary]="!row.notification.read" aria-hidden="true"></span>
                <span class="flex min-w-0 flex-col gap-0.5">
                  <span class="text-sm">{{ row.text.main }}</span>
                  @for (detail of row.text.details; track $index) {
                    <span class="text-sm font-normal text-muted-foreground">{{ detail }}</span>
                  }
                  <span class="text-xs font-normal text-muted-foreground">
                    {{ row.notification.gymName ?? '' }}@if (row.notification.gymName) { · }{{ row.ago }}
                  </span>
                </span>
              </button>
            </li>
          }
        </ul>
        @if (hasMore()) {
          <div class="flex justify-center pt-1">
            <button hlmBtn variant="ghost" size="sm" type="button" [disabled]="loading()" (click)="loadMore()">
              {{ 'NOTIFICATIONS.LOAD_MORE' | translate }}
            </button>
          </div>
        }
      </div>
    </section>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NotificationPanelComponent implements OnInit {
  // --- INJECTIONS ---
  private readonly feed = inject(NotificationFeedService);
  private readonly unread = inject(UnreadNotificationsService);
  private readonly authService = inject(AuthService);
  private readonly translate = inject(TranslateService);
  private readonly router = inject(Router);

  // --- STATE (SIGNALS & VARIABLES) ---
  readonly closed = output<void>();
  readonly notifications = signal<NotificationResponse[]>([]);
  readonly loading = signal(false);
  readonly error = signal(false);
  readonly hasMore = signal(false);
  private readonly panel = viewChild.required<ElementRef<HTMLElement>>('panel');

  // --- COMPUTED STATE ---
  readonly canMarkRead = computed(() => !this.authService.currentUser()?.supportSession);
  readonly hasUnread = computed(() => this.notifications().some(n => !n.read));
  readonly rows = computed<Row[]>(() => {
    const lang = this.translate.currentLang() ?? this.translate.fallbackLang() ?? 'en';
    const t = (key: string, params?: Record<string, unknown>) => this.translate.instant(key, params);
    const now = Date.now();
    return this.notifications().map(notification => ({
      notification,
      text: notificationText(notification, t, lang),
      ago: timeAgo(notification.createdAt, now, t)
    }));
  });

  // --- LIFECYCLE ---
  ngOnInit(): void {
    this.load();
    queueMicrotask(() => this.panel().nativeElement.focus());
  }

  // --- DATA FETCHING ---
  private load(before?: number): void {
    this.loading.set(true);
    this.error.set(false);
    this.feed.list(before, PAGE).subscribe({
      next: page => {
        this.notifications.update(current => (before == null ? page : [...current, ...page]));
        this.hasMore.set(page.length === PAGE);
        this.loading.set(false);
      },
      error: () => {
        this.error.set(true);
        this.loading.set(false);
      }
    });
  }

  // --- ACTIONS & EVENTS ---
  loadMore(): void {
    const last = this.notifications().at(-1);
    if (last) this.load(last.id);
  }

  /** Marks the notification read and opens its class. */
  openRow(notification: NotificationResponse): void {
    if (!notification.read && this.canMarkRead()) {
      this.feed.markRead({ids: [notification.id]}).subscribe({
        next: response => this.unread.set(response.unread),
        error: () => undefined
      });
    }
    this.closed.emit();
    if (notification.link) {
      void this.router.navigateByUrl(notification.link);
    }
  }

  markAll(): void {
    this.feed.markRead({all: true}).subscribe({
      next: response => {
        this.unread.set(response.unread);
        this.notifications.update(list => list.map(n => ({...n, read: true})));
      },
      error: () => undefined
    });
  }
}
