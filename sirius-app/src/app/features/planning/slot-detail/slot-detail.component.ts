import {ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked} from '@angular/core';
import {HttpContext} from '@angular/common/http';
import {Router, RouterLink} from '@angular/router';
import {FormBuilder, ReactiveFormsModule, Validators} from '@angular/forms';
import {Observable} from 'rxjs';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {NgIcon, provideIcons} from '@ng-icons/core';
import {HlmButton} from '@spartan-ng/helm/button';
import {HlmBadge} from '@spartan-ng/helm/badge';
import {HlmInput} from '@spartan-ng/helm/input';
import {HlmLabel} from '@spartan-ng/helm/label';
import {HlmSpinner} from '@spartan-ng/helm/spinner';
import {HlmTextarea} from '@spartan-ng/helm/textarea';
import {SlotService} from '../../../api/rigel/services/slot.service';
import {Attendance, BookingResponse, SlotDetailResponse, SlotResponse} from '../../../api/rigel/models/planning.model';
import {GymService} from '../../../api/antares/services/gym.service';
import {GymAthlete} from '../../../api/antares/models/user.model';
import {SessionService} from '../../../api/aldebaran/services/session.service';
import {SessionSummaryResponse} from '../../../api/aldebaran/models/session.model';
import {AccessService} from '../../../core/services/access.service';
import {NotificationService} from '../../../core/services/notification.service';
import {BYPASS_LOADER} from '../../../core/interceptors/loading.interceptor';
import {problemDetailOf} from '../../../core/models/problem-detail.model';
import {PageComponent} from '../../../shared/component/page/page.component';
import {ConfirmDialogComponent} from '../../../shared/component/confirm-dialog/confirm-dialog.component';
import {NativeSelectDirective} from '../../../shared/component/native-select/native-select.directive';
import {MemberNames} from '../member-names';
import {deadlineTime, endTime, hhmm, planRefusal, trackDotClass} from '../planning.utils';
import {heroArrowLeft, heroPencilSquare, heroPlus, heroXMark} from '@ng-icons/heroicons/outline';

type Dialog = 'cancel-class' | 'delete-class' | 'late-cancel' | null;

/**
 * A class of the planning (lot F, D277): time, coach, places and the linked session for members;
 * who is booked, attendance, adding a member, changes and the session link for staff. Every
 * action follows the class's `capabilities`; Rigel decides.
 */
@Component({
  viewProviders: [provideIcons({heroArrowLeft, heroPencilSquare, heroPlus, heroXMark})],
  providers: [MemberNames],
  selector: 'app-slot-detail',
  standalone: true,
  imports: [RouterLink, ReactiveFormsModule, TranslatePipe, NgIcon, HlmButton, HlmBadge, HlmInput, HlmLabel, HlmSpinner,
    HlmTextarea, PageComponent, ConfirmDialogComponent, NativeSelectDirective],
  templateUrl: './slot-detail.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class SlotDetailComponent {
  // --- INJECTIONS ---
  private readonly slotService = inject(SlotService);
  private readonly gymService = inject(GymService);
  private readonly sessionService = inject(SessionService);
  private readonly accessService = inject(AccessService);
  private readonly notificationService = inject(NotificationService);
  private readonly translate = inject(TranslateService);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder);
  protected readonly names = inject(MemberNames);

  // --- STATE (SIGNALS & VARIABLES) ---
  /** Route parameter `id`. */
  readonly id = input.required<string>();
  protected readonly detail = signal<SlotDetailResponse | null>(null);
  protected readonly hasError = signal(false);
  protected readonly isBusy = signal(false);
  protected readonly members = signal<GymAthlete[]>([]);
  protected readonly sessions = signal<SessionSummaryResponse[]>([]);
  protected readonly editing = signal(false);
  protected readonly adding = signal(false);
  protected readonly linking = signal(false);
  protected readonly dialog = signal<Dialog>(null);
  protected readonly addForm = this.fb.nonNullable.group({userId: ['', Validators.required]});
  protected readonly linkForm = this.fb.nonNullable.group({sessionId: ['']});
  protected readonly cancelForm = this.fb.nonNullable.group({note: ['', Validators.maxLength(200)]});
  protected readonly editForm = this.fb.nonNullable.group({
    startTime: ['', Validators.required],
    durationMinutes: [60, [Validators.required, Validators.min(15), Validators.max(240)]],
    capacity: [12, [Validators.required, Validators.min(1), Validators.max(200)]],
    coachId: ['']
  });

  // --- COMPUTED STATE ---
  private readonly lang = computed(() => this.translate.currentLang() ?? this.translate.fallbackLang() ?? 'en');
  protected readonly slot = computed(() => this.detail()?.slot ?? null);
  /** Booked members by name (a stable order while attendance is taken); cancelled bookings are left out. */
  protected readonly booked = computed(() => (this.detail()?.bookings ?? [])
    .filter(b => b.status === 'BOOKED')
    .sort((a, b) => (this.names.nameOf(a.userId) ?? '').localeCompare(this.names.nameOf(b.userId) ?? '') || a.userId - b.userId));
  protected readonly dateLabel = computed(() => {
    const slot = this.slot();
    return slot ? new Date(`${slot.date}T12:00:00`).toLocaleDateString(this.lang(),
      {weekday: 'long', day: 'numeric', month: 'long'}) : '';
  });
  protected readonly isStaff = computed(() => this.slot()?.capabilities.canTakeAttendance ?? false);
  protected readonly isBooked = computed(() => this.slot()?.myBooking?.status === 'BOOKED');
  protected readonly isWaiting = computed(() => this.slot()?.myBooking?.status === 'WAITLISTED');
  /** Members waiting, in the order places go to them (staff, D292). */
  protected readonly waitlist = computed(() => (this.detail()?.bookings ?? [])
    .filter(b => b.status === 'WAITLISTED')
    .sort((a, b) => (a.waitlistPosition ?? 0) - (b.waitlistPosition ?? 0)));
  /** Late cancellations of the class: missed classes staff may excuse (D293). */
  protected readonly lateCancels = computed(() => (this.detail()?.bookings ?? [])
    .filter(b => b.status === 'CANCELLED' && b.lateCancel));
  /** Until when cancelling is free, in the box's local time (D291). */
  protected readonly deadline = computed(() => {
    const slot = this.slot();
    return slot && slot.status === 'SCHEDULED' && !slot.started ? deadlineTime(slot) : null;
  });
  /** Members not booked yet, for "add a member". */
  protected readonly addable = computed(() => {
    const taken = new Set(this.booked().map(b => b.userId));
    return this.members().filter(m => !taken.has(m.id));
  });
  /** Staff of the box: the coach of a class (Rigel refuses an athlete). */
  protected readonly coaches = computed(() => this.members().filter(m => m.role !== 'ATHLETE'));
  /** A one-off class without booking may be deleted; any other is cancelled. */
  protected readonly canDelete = computed(() => {
    const slot = this.slot();
    return !!slot && slot.capabilities.canManage && slot.recurringSlotId == null && slot.booked === 0 && !slot.started;
  });

  // --- LIFECYCLE ---
  constructor() {
    effect(() => {
      const id = Number(this.id());
      untracked(() => {
        // Another class in the same view: its members and sessions of the day are read again
        this.detail.set(null);
        this.members.set([]);
        this.sessions.set([]);
        this.load(id);
      });
    });
  }

  // --- DATA FETCHING ---
  private load(id: number): void {
    this.hasError.set(false);
    this.slotService.getSlot(id, new HttpContext().set(BYPASS_LOADER, true)).subscribe({
      next: detail => this.show(detail),
      error: () => this.hasError.set(true)
    });
  }

  private show(detail: SlotDetailResponse): void {
    const first = this.detail() === null;
    this.detail.set(detail);
    this.names.ensure([detail.slot.coachId, ...(detail.bookings ?? []).map(b => b.userId)]);
    if (first) this.loadStaffData(detail.slot);
  }

  /** Members (adding, coach) and the sessions of the day (link) for staff only. */
  private loadStaffData(slot: SlotResponse): void {
    const caps = slot.capabilities;
    if (caps.canTakeAttendance || caps.canManage) {
      this.gymService.getAthletes(slot.gymId).subscribe({
        next: members => {
          this.members.set(members);
          this.names.remember(members);
        },
        error: () => this.members.set([])
      });
    }
    if (caps.canLink) {
      this.sessionService.getSessions({scope: 'GYM', gymId: slot.gymId, from: slot.date, to: slot.date}, 0, 50,
        new HttpContext().set(BYPASS_LOADER, true)).subscribe({
        next: slice => this.sessions.set(slice.content.filter(s => s.gymId === slot.gymId)),
        error: () => this.sessions.set([])
      });
    }
  }

  // --- ACTIONS & EVENTS ---
  protected book(): void {
    const slot = this.slot();
    if (slot) this.run(this.slotService.book(slot.id), 'PLANNING.MESSAGES.BOOKED', 'PLANNING.MESSAGES.BOOK_ERROR');
  }

  /** Cancels one's own booking, after a confirmation when it is late (a missed class, D291). */
  protected cancelMine(): void {
    if (this.slot()?.capabilities.cancelIsLate) this.dialog.set('late-cancel');
    else this.confirmCancelMine();
  }

  protected confirmCancelMine(): void {
    this.dialog.set(null);
    const slot = this.slot();
    const userId = this.accessService.userId();
    if (slot && userId !== null) {
      this.run(this.slotService.cancelBooking(slot.id, userId), 'PLANNING.MESSAGES.CANCELLED', 'PLANNING.MESSAGES.CANCEL_ERROR');
    }
  }

  protected joinWaitlist(): void {
    const slot = this.slot();
    if (slot) this.run(this.slotService.joinWaitlist(slot.id), 'PLANNING.MESSAGES.WAITLIST_JOINED', 'PLANNING.MESSAGES.WAITLIST_ERROR');
  }

  /** Leaves the waitlist: oneself without `booking`, a member for staff. */
  protected leaveWaitlist(booking?: BookingResponse): void {
    const slot = this.slot();
    const userId = booking?.userId ?? this.accessService.userId();
    if (slot && userId !== null) {
      this.run(this.slotService.leaveWaitlist(slot.id, userId), 'PLANNING.MESSAGES.WAITLIST_LEFT', 'PLANNING.MESSAGES.WAITLIST_ERROR');
    }
  }

  /** Excuses a missed class, or counts it again (staff, D293). */
  protected excuse(booking: BookingResponse, excused: boolean): void {
    const slot = this.slot();
    if (slot) {
      this.run(this.slotService.excuse(slot.id, booking.userId, excused),
        excused ? 'PLANNING.MESSAGES.EXCUSED' : 'PLANNING.MESSAGES.UNEXCUSED', 'PLANNING.MESSAGES.SAVE_ERROR');
    }
  }

  protected setAttendance(booking: BookingResponse, attendance: Attendance): void {
    const slot = this.slot();
    if (slot && booking.attendance !== attendance) {
      this.run(this.slotService.setAttendance(slot.id, booking.userId, attendance), null, 'PLANNING.MESSAGES.ATTENDANCE_ERROR');
    }
  }

  protected removeMember(booking: BookingResponse): void {
    const slot = this.slot();
    if (slot) {
      this.run(this.slotService.cancelBooking(slot.id, booking.userId), 'PLANNING.MESSAGES.MEMBER_REMOVED',
        'PLANNING.MESSAGES.CANCEL_ERROR');
    }
  }

  protected addMember(): void {
    const slot = this.slot();
    const userId = Number(this.addForm.controls.userId.value);
    if (!slot || !userId) return;
    this.run(this.slotService.book(slot.id, userId), 'PLANNING.MESSAGES.MEMBER_ADDED', 'PLANNING.MESSAGES.BOOK_ERROR', () => {
      this.adding.set(false);
      this.addForm.reset();
    });
  }

  protected startEdit(): void {
    const slot = this.slot();
    if (!slot) return;
    this.editForm.reset({
      startTime: hhmm(slot.startTime), durationMinutes: slot.durationMinutes, capacity: slot.capacity,
      coachId: slot.coachId != null ? String(slot.coachId) : ''
    });
    this.editing.set(true);
  }

  protected saveEdit(): void {
    const slot = this.slot();
    if (!slot || this.editForm.invalid) {
      this.editForm.markAllAsTouched();
      return;
    }
    const v = this.editForm.getRawValue();
    const timing = slot.started ? {} : {startTime: v.startTime, durationMinutes: v.durationMinutes, capacity: v.capacity};
    const coachId = v.coachId ? Number(v.coachId) : null;
    this.run(this.slotService.updateSlot(slot.id, {...timing, coachId, removeCoach: coachId === null}),
      'PLANNING.MESSAGES.CLASS_SAVED', 'PLANNING.MESSAGES.SAVE_ERROR', () => this.editing.set(false));
  }

  protected startLink(): void {
    const slot = this.slot();
    this.linkForm.reset({sessionId: slot?.sessionId != null ? String(slot.sessionId) : ''});
    this.linking.set(true);
  }

  /** Links the chosen session by hand, or gives the class back to the automatic link (empty choice). */
  protected saveLink(): void {
    const slot = this.slot();
    if (!slot) return;
    const sessionId = this.linkForm.controls.sessionId.value ? Number(this.linkForm.controls.sessionId.value) : null;
    this.run(this.slotService.linkSession(slot.id, {sessionId, automatic: sessionId === null}),
      'PLANNING.MESSAGES.LINK_SAVED', 'PLANNING.MESSAGES.SAVE_ERROR', () => this.linking.set(false));
  }

  protected openDialog(dialog: Dialog): void {
    this.cancelForm.reset();
    this.dialog.set(dialog);
  }

  protected closeDialog(): void {
    this.dialog.set(null);
  }

  protected cancelClass(): void {
    const slot = this.slot();
    if (!slot || this.cancelForm.invalid) return;
    const note = this.cancelForm.controls.note.value.trim() || null;
    this.dialog.set(null);
    this.run(this.slotService.cancelSlot(slot.id, note), 'PLANNING.MESSAGES.CLASS_CANCELLED', 'PLANNING.MESSAGES.SAVE_ERROR');
  }

  protected deleteClass(): void {
    const slot = this.slot();
    if (!slot) return;
    this.dialog.set(null);
    this.isBusy.set(true);
    this.slotService.deleteSlot(slot.id).subscribe({
      next: () => {
        this.isBusy.set(false);
        this.notificationService.showSuccess(this.translate.instant('PLANNING.MESSAGES.CLASS_DELETED'));
        this.slotService.notifyRefresh();
        void this.router.navigate(['/box/schedule']);
      },
      error: err => {
        this.isBusy.set(false);
        this.notificationService.showError(problemDetailOf(err) ?? this.translate.instant('PLANNING.MESSAGES.SAVE_ERROR'));
      }
    });
  }

  // --- HELPERS ---
  protected readonly hhmm = hhmm;
  protected readonly planRefusal = planRefusal;
  protected readonly endTime = endTime;
  protected readonly dotClass = trackDotClass;

  protected sessionLabel(session: SessionSummaryResponse): string {
    return session.title || this.translate.instant('SESSION.TYPES.' + session.type) + ' · '
      + this.translate.instant('SESSION.DISCIPLINES.' + session.discipline);
  }

  /**
   * Sends a change; the answer replaces the class (a booking call answers the whole class, other
   * calls the class alone, so it is read again).
   */
  private run(call: Observable<unknown>, successKey: string | null, errorKey: string, after?: () => void): void {
    this.isBusy.set(true);
    call.subscribe({
      next: answer => {
        this.isBusy.set(false);
        if (successKey) this.notificationService.showSuccess(this.translate.instant(successKey));
        after?.();
        const detail = answer as Partial<SlotDetailResponse> | null;
        if (detail?.slot) this.show(detail as SlotDetailResponse);
        else this.load(Number(this.id()));
        this.slotService.notifyRefresh();
      },
      error: err => {
        this.isBusy.set(false);
        this.notificationService.showError(problemDetailOf(err) ?? this.translate.instant(errorKey));
        this.load(Number(this.id()));
      }
    });
  }
}
