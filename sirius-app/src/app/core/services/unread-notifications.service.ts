import {DestroyRef, DOCUMENT, inject, Injectable, signal} from '@angular/core';
import {NavigationEnd, Router} from '@angular/router';
import {filter} from 'rxjs';
import {AuthService} from '../../api/antares/services/auth.service';
import {NotificationFeedService} from '../../api/antares/services/notification-feed.service';

/** Least time between two counts asked by navigation. */
const NAVIGATION_GAP_MS = 10_000;
/** Count asked every minute while the tab is visible (no WebSocket in v2, D296). */
const POLL_MS = 60_000;

/**
 * The unread count of the bell: asked at start, after a navigation, every minute while the tab is
 * visible and when it becomes visible again. Only for a signed-in user.
 */
@Injectable({providedIn: 'root'})
export class UnreadNotificationsService {
  // --- INJECTIONS ---
  private readonly feed = inject(NotificationFeedService);
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);
  private readonly document = inject(DOCUMENT);
  private readonly destroyRef = inject(DestroyRef);

  // --- STATE (SIGNALS & VARIABLES) ---
  private readonly _unread = signal(0);
  readonly unread = this._unread.asReadonly();
  private started = false;
  private lastAsked = 0;

  // --- ACTIONS & EVENTS ---
  /** Starts the counting (idempotent). */
  start(): void {
    if (this.started) return;
    this.started = true;
    this.refresh();
    const navigations = this.router.events
      .pipe(filter(event => event instanceof NavigationEnd))
      .subscribe(() => {
        if (Date.now() - this.lastAsked >= NAVIGATION_GAP_MS) this.refresh();
      });
    const timer = setInterval(() => {
      if (this.document.visibilityState === 'visible') this.refresh();
    }, POLL_MS);
    const onVisible = () => {
      if (this.document.visibilityState === 'visible') this.refresh();
    };
    this.document.addEventListener('visibilitychange', onVisible);
    this.destroyRef.onDestroy(() => {
      navigations.unsubscribe();
      clearInterval(timer);
      this.document.removeEventListener('visibilitychange', onVisible);
    });
  }

  /** Asks the count now. */
  refresh(): void {
    if (!this.authService.isAuthenticated()) {
      this._unread.set(0);
      return;
    }
    this.lastAsked = Date.now();
    this.feed.unreadCount().subscribe({
      next: response => this._unread.set(response.unread),
      error: () => undefined
    });
  }

  /** The count answered by a read mark. */
  set(unread: number): void {
    this._unread.set(Math.max(0, unread));
  }
}
