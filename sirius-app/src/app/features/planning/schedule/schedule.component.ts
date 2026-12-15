import {ChangeDetectionStrategy, Component, computed, effect, inject, signal} from '@angular/core';
import {HttpContext} from '@angular/common/http';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {RouterLink} from '@angular/router';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {NgIcon, provideIcons} from '@ng-icons/core';
import {HlmButton} from '@spartan-ng/helm/button';
import {HlmBadge} from '@spartan-ng/helm/badge';
import {HlmSpinner} from '@spartan-ng/helm/spinner';
import {SlotService} from '../../../api/rigel/services/slot.service';
import {PlanService} from '../../../api/rigel/services/plan.service';
import {MissedClassesResponse, MyPlanResponse, SlotResponse} from '../../../api/rigel/models/planning.model';
import {AccessService} from '../../../core/services/access.service';
import {NotificationService} from '../../../core/services/notification.service';
import {BYPASS_LOADER} from '../../../core/interceptors/loading.interceptor';
import {problemDetailOf} from '../../../core/models/problem-detail.model';
import {PageComponent} from '../../../shared/component/page/page.component';
import {ConfirmDialogComponent} from '../../../shared/component/confirm-dialog/confirm-dialog.component';
import {StaffGymPickerComponent} from '../../box/staff-gym';
import {addDays, localDate, mondayOf, weekRange} from '../../sessions/session.utils';
import {planningGymSelection} from '../planning-gym';
import {MemberNames} from '../member-names';
import {endTime, hhmm, planRefusal, sortSlots, trackDotClass} from '../planning.utils';
import {planLimit} from '../plans/plan.utils';
import {heroChartBar, heroChevronLeft, heroChevronRight, heroCog6Tooth} from '@ng-icons/heroicons/outline';
import {MyAttendanceComponent} from '../attendance/my-attendance.component';

type Tab = 'planning' | 'mine';

/**
 * My box › Planning (lot F, D277): the classes of a physical box, one day at a time, and the
 * caller's bookings. Booking, cancelling and the waitlist (lot G, D291-D293) follow each class's
 * `capabilities` and `bookingRefusal`; Rigel decides.
 */
@Component({
  viewProviders: [provideIcons({heroChartBar, heroChevronLeft, heroChevronRight, heroCog6Tooth})],
  providers: [MemberNames],
  selector: 'app-schedule',
  standalone: true,
  imports: [RouterLink, TranslatePipe, NgIcon, HlmButton, HlmBadge, HlmSpinner, PageComponent, StaffGymPickerComponent,
    ConfirmDialogComponent, MyAttendanceComponent],
  templateUrl: './schedule.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class ScheduleComponent {
  // --- INJECTIONS ---
  private readonly slotService = inject(SlotService);
  private readonly planService = inject(PlanService);
  private readonly accessService = inject(AccessService);
  private readonly notificationService = inject(NotificationService);
  private readonly translate = inject(TranslateService);
  protected readonly names = inject(MemberNames);

  // --- STATE (SIGNALS & VARIABLES) ---
  protected readonly gym = planningGymSelection();
  protected readonly today = localDate();
  protected readonly tab = signal<Tab>('planning');
  protected readonly monday = signal(mondayOf(this.today));
  protected readonly day = signal(this.today);
  private readonly slots = signal<SlotResponse[]>([]);
  private readonly mine = signal<SlotResponse[]>([]);
  /** The caller's missed classes per box (D293), shown under their bookings. */
  protected readonly missed = signal<MissedClassesResponse[]>([]);
  /** The caller's plan per box and what they used of its period (lot G, D294); boxes without plan nor rule left out. */
  protected readonly myPlans = signal<MyPlanResponse[]>([]);
  /** Class whose late cancellation waits for a confirmation (D291). */
  protected readonly lateCancelSlot = signal<SlotResponse | null>(null);
  protected readonly isLoading = signal(false);
  protected readonly hasError = signal(false);
  /** Class whose booking is being sent (its buttons wait). */
  protected readonly busyId = signal<number | null>(null);

  // --- COMPUTED STATE ---
  private readonly lang = computed(() => this.translate.currentLang() ?? this.translate.fallbackLang() ?? 'en');
  protected readonly days = computed(() => Array.from({length: 7}, (_, i) => {
    const day = addDays(this.monday(), i);
    const date = new Date(`${day}T12:00:00`);
    return {
      day,
      weekday: date.toLocaleDateString(this.lang(), {weekday: 'short'}),
      number: date.getDate(),
      isToday: day === this.today
    };
  }));
  protected readonly weekLabel = computed(() => this.translate.instant('SESSION.WEEK_OF',
    weekRange(this.monday(), addDays(this.monday(), 6), this.lang())));
  protected readonly isCurrentWeek = computed(() => this.monday() === mondayOf(this.today));
  protected readonly daySlots = computed(() => sortSlots(this.slots().filter(s => s.date === this.day())));
  /** Bookings still to come, then the past ones (with attendance), newest first. */
  protected readonly upcoming = computed(() =>
    sortSlots(this.mine().filter(s => this.shownInMine(s) && !s.started)));
  protected readonly past = computed(() =>
    sortSlots(this.mine().filter(s => this.shownInMine(s) && s.started)).reverse());
  protected readonly canManage = computed(() => {
    const id = this.gym.gymId();
    return id !== null && this.accessService.hasGymPermission(id, 'MANAGE_SCHEDULE');
  });
  /** Staff of any role see the attendance of the box (D298). */
  protected readonly isStaff = computed(() => {
    const id = this.gym.gymId();
    return id !== null && this.accessService.staffGyms().some(m => m.gymId === id);
  });
  /** Box name of a summary, only when the user belongs to several boxes. */
  protected readonly boxName = (gymId: number): string | null => this.severalBoxes() ? this.gymName(gymId) : null;
  /** Box name of a booking, shown when the user belongs to several boxes. */
  protected readonly severalBoxes = computed(() => this.gym.candidates().length > 1);

  // --- LIFECYCLE ---
  constructor() {
    effect(() => {
      const gymId = this.gym.gymId();
      if (this.tab() === 'planning' && gymId !== null) this.loadWeek(gymId, this.monday());
    });
    effect(() => {
      if (this.tab() === 'mine') this.loadMine();
    });
    this.slotService.refreshNeeded$.pipe(takeUntilDestroyed()).subscribe(() => this.reload());
  }

  // --- DATA FETCHING ---
  private loadWeek(gymId: number, monday: string): void {
    this.isLoading.set(true);
    this.hasError.set(false);
    this.slotService.getSlots(gymId, monday, addDays(monday, 6), new HttpContext().set(BYPASS_LOADER, true)).subscribe({
      next: slots => {
        this.slots.set(slots);
        this.names.ensure(slots.map(s => s.coachId));
        this.isLoading.set(false);
      },
      error: () => {
        this.slots.set([]);
        this.hasError.set(true);
        this.isLoading.set(false);
      }
    });
  }

  /** The caller's classes from two weeks back to two weeks ahead (Rigel lists 31 days at most). */
  private loadMine(): void {
    this.isLoading.set(true);
    this.hasError.set(false);
    this.slotService.getMyBookings(addDays(this.today, -14), addDays(this.today, 16),
      new HttpContext().set(BYPASS_LOADER, true)).subscribe({
      next: slots => {
        this.mine.set(slots);
        this.names.ensure(slots.map(s => s.coachId));
        this.isLoading.set(false);
      },
      error: () => {
        this.mine.set([]);
        this.hasError.set(true);
        this.isLoading.set(false);
      }
    });
    this.slotService.getMissed(new HttpContext().set(BYPASS_LOADER, true)).subscribe({
      next: missed => this.missed.set(missed),
      error: () => this.missed.set([])
    });
    this.planService.getMyPlans(new HttpContext().set(BYPASS_LOADER, true)).subscribe({
      next: plans => this.myPlans.set(plans.filter(p => p.current || p.next || p.plansRequired)),
      error: () => this.myPlans.set([])
    });
  }

  private reload(): void {
    const gymId = this.gym.gymId();
    if (this.tab() === 'mine') this.loadMine();
    else if (gymId !== null) this.loadWeek(gymId, this.monday());
  }

  // --- ACTIONS & EVENTS ---
  protected openTab(tab: Tab): void {
    this.tab.set(tab);
  }

  protected shiftWeek(weeks: number): void {
    const monday = addDays(this.monday(), weeks * 7);
    this.monday.set(monday);
    this.day.set(monday <= this.today && this.today <= addDays(monday, 6) ? this.today : monday);
  }

  protected thisWeek(): void {
    this.monday.set(mondayOf(this.today));
    this.day.set(this.today);
  }

  protected book(slot: SlotResponse): void {
    this.busyId.set(slot.id);
    this.slotService.book(slot.id).subscribe({
      next: () => this.done('PLANNING.MESSAGES.BOOKED'),
      error: err => this.failed(err, 'PLANNING.MESSAGES.BOOK_ERROR')
    });
  }

  /** Cancels, after a confirmation when it is late (it then counts as a missed class). */
  protected requestCancel(slot: SlotResponse): void {
    if (slot.capabilities.cancelIsLate) this.lateCancelSlot.set(slot);
    else this.cancel(slot);
  }

  protected confirmLateCancel(): void {
    const slot = this.lateCancelSlot();
    this.lateCancelSlot.set(null);
    if (slot) this.cancel(slot);
  }

  protected joinWaitlist(slot: SlotResponse): void {
    this.busyId.set(slot.id);
    this.slotService.joinWaitlist(slot.id).subscribe({
      next: () => this.done('PLANNING.MESSAGES.WAITLIST_JOINED'),
      error: err => this.failed(err, 'PLANNING.MESSAGES.WAITLIST_ERROR')
    });
  }

  protected leaveWaitlist(slot: SlotResponse): void {
    const userId = this.accessService.userId();
    if (userId === null) return;
    this.busyId.set(slot.id);
    this.slotService.leaveWaitlist(slot.id, userId).subscribe({
      next: () => this.done('PLANNING.MESSAGES.WAITLIST_LEFT'),
      error: err => this.failed(err, 'PLANNING.MESSAGES.WAITLIST_ERROR')
    });
  }

  private cancel(slot: SlotResponse): void {
    const userId = this.accessService.userId();
    if (userId === null) return;
    this.busyId.set(slot.id);
    this.slotService.cancelBooking(slot.id, userId).subscribe({
      next: () => this.done('PLANNING.MESSAGES.CANCELLED'),
      error: err => this.failed(err, 'PLANNING.MESSAGES.CANCEL_ERROR')
    });
  }

  // --- HELPERS ---
  protected readonly hhmm = hhmm;
  protected readonly planRefusal = planRefusal;
  protected readonly endTime = endTime;
  protected readonly dotClass = trackDotClass;

  protected isBooked(slot: SlotResponse): boolean {
    return slot.myBooking?.status === 'BOOKED';
  }

  protected isWaiting(slot: SlotResponse): boolean {
    return slot.myBooking?.status === 'WAITLISTED';
  }

  protected isFull(slot: SlotResponse): boolean {
    return slot.booked >= slot.capacity;
  }

  /**
   * Booking not open yet: the day it opens (local day of the box), else null. Compares the instant
   * Rigel computed in the box's zone, never the device's day (D301).
   */
  protected opensOn(slot: SlotResponse): string | null {
    return slot.status === 'SCHEDULED' && !slot.started && Date.parse(slot.bookingOpensAt) > Date.now()
      ? this.shortDate(slot.bookingOpensOn)
      : null;
  }

  /** Short local date of a yyyy-MM-dd day. */
  protected shortDate(day: string): string {
    return new Date(`${day}T12:00:00`).toLocaleDateString(this.lang(), {weekday: 'short', day: 'numeric', month: 'short'});
  }

  protected dateLabel(slot: SlotResponse): string {
    return new Date(`${slot.date}T12:00:00`).toLocaleDateString(this.lang(), {weekday: 'long', day: 'numeric', month: 'long'});
  }

  protected gymName(gymId: number): string {
    return this.accessService.memberships().find(m => m.gymId === gymId)?.gymName ?? '';
  }

  /**
   * A booking kept or waited for, a wait that got no place, one the box cancelled (the member should
   * know) or a late cancellation (a missed class); own cancellations in time are left out.
   */
  private shownInMine(slot: SlotResponse): boolean {
    const booking = slot.myBooking;
    if (!booking) return false;
    if (booking.status !== 'CANCELLED') return true;
    return booking.lateCancel || (booking.cancelReason !== 'ATHLETE' && booking.cancelReason !== 'PROMOTED_ELSEWHERE');
  }

  /** A waitlist entry the box removed from a class still held (D312): not a booked place lost. */
  protected removedFromWaitlist(slot: SlotResponse): boolean {
    return slot.status !== 'CANCELLED' && !!slot.myBooking?.leftWaitlist && this.cancelledByBox(slot);
  }

  /** Cancelled by the box (class cancelled, removed by staff, membership ended), not by the member. */
  protected cancelledByBox(slot: SlotResponse): boolean {
    const booking = slot.myBooking;
    return slot.status === 'CANCELLED'
      || (booking?.status === 'CANCELLED' && booking.cancelReason !== 'ATHLETE' && booking.cancelReason !== 'PROMOTED_ELSEWHERE');
  }

  protected readonly limit = planLimit;

  protected missedOf(gymId: number): MissedClassesResponse | undefined {
    return this.missed().find(m => m.gymId === gymId);
  }

  private done(key: string): void {
    this.busyId.set(null);
    this.notificationService.showSuccess(this.translate.instant(key));
    this.slotService.notifyRefresh();
  }

  private failed(err: unknown, key: string): void {
    this.busyId.set(null);
    this.notificationService.showError(problemDetailOf(err) ?? this.translate.instant(key));
    this.slotService.notifyRefresh();
  }
}
