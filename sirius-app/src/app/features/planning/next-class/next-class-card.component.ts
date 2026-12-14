import {ChangeDetectionStrategy, Component, computed, inject, signal, effect, untracked} from '@angular/core';
import {HttpContext} from '@angular/common/http';
import {RouterLink} from '@angular/router';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {NgIcon, provideIcons} from '@ng-icons/core';
import {heroClock} from '@ng-icons/heroicons/outline';
import {HlmButton} from '@spartan-ng/helm/button';
import {HlmBadge} from '@spartan-ng/helm/badge';
import {HlmSkeleton} from '@spartan-ng/helm/skeleton';
import {SlotService} from '../../../api/rigel/services/slot.service';
import {SlotResponse} from '../../../api/rigel/models/planning.model';
import {AccessService} from '../../../core/services/access.service';
import {BYPASS_LOADER} from '../../../core/interceptors/loading.interceptor';
import {MemberNames} from '../member-names';
import {deadlineTime, endTime, hhmm, planningBoxes, trackDotClass} from '../planning.utils';

/**
 * "Prochain cours" on Today (lot G, D300): the caller's next class booked (or waited for), every
 * box. Loaded on its own: a Rigel failure leaves the rest of Today untouched. Nothing for a member
 * of programs only.
 */
@Component({
  viewProviders: [provideIcons({heroClock})],
  providers: [MemberNames],
  selector: 'app-next-class-card',
  standalone: true,
  imports: [RouterLink, TranslatePipe, NgIcon, HlmButton, HlmBadge, HlmSkeleton],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (hasBox()) {
      <section class="flex flex-col gap-3" aria-labelledby="next-class-title" data-slot="next-class">
        <h2 id="next-class-title" class="text-lg font-bold flex items-center gap-2">
          <ng-icon name="heroClock" class="text-primary" aria-hidden="true"/>
          {{ 'TODAY.NEXT_CLASS.TITLE' | translate }}
        </h2>
        @if (isLoading()) {
          <div hlmSkeleton class="h-20 w-full" aria-hidden="true"></div>
        } @else if (next(); as slot) {
          <a [routerLink]="['/box/schedule/classes', slot.id]"
             class="flex items-center gap-3 rounded-3xl bg-card p-4 shadow-card hover:text-primary">
            <span class="flex min-w-0 flex-1 flex-col gap-0.5">
              <span class="font-bold first-letter:uppercase">{{ dayLabel(slot) }} · <span class="tabular-nums">{{ hhmm(slot.startTime) }} – {{ endTime(slot) }}</span></span>
              <span class="flex items-center gap-2 text-sm">
                <span class="size-2.5 shrink-0 rounded-full" [class]="dotClass(slot.track.color)" aria-hidden="true"></span>
                <span class="truncate">{{ slot.track.name }}</span>
                <span class="truncate text-muted-foreground">· {{ gymName(slot.gymId) }}</span>
                @if (names.nameOf(slot.coachId); as coach) {
                  <span class="truncate text-muted-foreground">· {{ coach }}</span>
                }
              </span>
              @if (deadline(slot); as d) {
                <span class="text-xs text-muted-foreground">
                  {{ (d.dayBefore ? 'TODAY.NEXT_CLASS.FREE_UNTIL_DAY_BEFORE' : 'TODAY.NEXT_CLASS.FREE_UNTIL') | translate: {time: d.time} }}
                </span>
              }
            </span>
            @if (slot.myBooking?.status === 'WAITLISTED') {
              <span hlmBadge>{{ 'PLANNING.WAITLIST.POSITION' | translate: {position: slot.myBooking?.waitlistPosition} }}</span>
            } @else {
              <span hlmBadge variant="highlight">{{ 'PLANNING.BOOKED' | translate }}</span>
            }
          </a>
        } @else {
          <div class="flex flex-col items-center gap-3 rounded-3xl bg-card p-6 text-center shadow-card">
            <p class="text-sm text-muted-foreground">{{ 'TODAY.NEXT_CLASS.EMPTY' | translate }}</p>
            <a hlmBtn variant="outline" routerLink="/box/schedule">{{ 'TODAY.NEXT_CLASS.BOOK' | translate }}</a>
          </div>
        }
      </section>
    }
  `
})
export class NextClassCardComponent {
  // --- INJECTIONS ---
  private readonly slotService = inject(SlotService);
  private readonly accessService = inject(AccessService);
  private readonly translate = inject(TranslateService);
  protected readonly names = inject(MemberNames);

  // --- STATE (SIGNALS & VARIABLES) ---
  protected readonly next = signal<SlotResponse | null>(null);
  protected readonly isLoading = signal(true);

  // --- COMPUTED STATE ---
  /** Member of a physical box: the planning exists for them (D261). */
  protected readonly hasBox = computed(() => planningBoxes(this.accessService.memberships()).length > 0);

  // --- LIFECYCLE ---
  constructor() {
    // Memberships may arrive after the card is built (user refreshed, box joined): load once a box shows
    let loaded = false;
    effect(() => {
      if (this.hasBox() && !loaded) {
        loaded = true;
        untracked(() => this.load());
      }
    });
  }

  // --- DATA FETCHING ---
  private load(): void {
    this.slotService.getNext(new HttpContext().set(BYPASS_LOADER, true)).subscribe({
      next: slot => {
        this.next.set(slot ?? null);
        if (slot) this.names.ensure([slot.coachId]);
        this.isLoading.set(false);
      },
      error: () => {
        this.next.set(null);
        this.isLoading.set(false);
      }
    });
  }

  // --- HELPERS ---
  protected readonly hhmm = hhmm;
  protected readonly endTime = endTime;
  protected readonly dotClass = trackDotClass;
  protected readonly deadline = (slot: SlotResponse) => slot.myBooking?.status === 'BOOKED' && !slot.started ? deadlineTime(slot) : null;

  protected dayLabel(slot: SlotResponse): string {
    const lang = this.translate.currentLang() ?? this.translate.fallbackLang() ?? 'en';
    return new Date(`${slot.date}T12:00:00`).toLocaleDateString(lang, {weekday: 'long', day: 'numeric', month: 'short'});
  }

  protected gymName(gymId: number): string {
    return this.accessService.memberships().find(m => m.gymId === gymId)?.gymName ?? '';
  }
}
