import {ChangeDetectionStrategy, Component, computed, effect, inject, signal, untracked} from '@angular/core';
import {HttpContext} from '@angular/common/http';
import {RouterLink} from '@angular/router';
import {FormBuilder, ReactiveFormsModule, Validators} from '@angular/forms';
import {forkJoin, Observable} from 'rxjs';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {NgIcon, provideIcons} from '@ng-icons/core';
import {HlmButton} from '@spartan-ng/helm/button';
import {HlmInput} from '@spartan-ng/helm/input';
import {HlmLabel} from '@spartan-ng/helm/label';
import {HlmSpinner} from '@spartan-ng/helm/spinner';
import {ScheduleService} from '../../../api/rigel/services/schedule.service';
import {SlotService} from '../../../api/rigel/services/slot.service';
import {
  PlanningSettingsResponse, RecurringSlotResponse, TRACK_COLORS, TrackColor, TrackResponse
} from '../../../api/rigel/models/planning.model';
import {Discipline, SessionType} from '../../../api/aldebaran/models/session.model';
import {GymService} from '../../../api/antares/services/gym.service';
import {GymAthlete} from '../../../api/antares/models/user.model';
import {NotificationService} from '../../../core/services/notification.service';
import {BYPASS_LOADER} from '../../../core/interceptors/loading.interceptor';
import {problemDetailOf} from '../../../core/models/problem-detail.model';
import {PageComponent} from '../../../shared/component/page/page.component';
import {ConfirmDialogComponent} from '../../../shared/component/confirm-dialog/confirm-dialog.component';
import {NativeSelectDirective} from '../../../shared/component/native-select/native-select.directive';
import {StaffGymPickerComponent} from '../../box/staff-gym';
import {addDays, localDate} from '../../sessions/session.utils';
import {planningGymSelection} from '../planning-gym';
import {DISCIPLINES, endTime, hhmm, isoDayOfWeek, trackDotClass} from '../planning.utils';
import {heroArrowLeft, heroPencilSquare, heroPlus, heroTrash} from '@ng-icons/heroicons/outline';

type Editor = {kind: 'track'; track: TrackResponse | null}
  | {kind: 'recurring'; slot: RecurringSlotResponse | null}
  | {kind: 'one-off'}
  | null;
type Dialog = {kind: 'archive-track'; track: TrackResponse} | {kind: 'delete-recurring'; slot: RecurringSlotResponse} | null;

/**
 * My box › Planning › Recurring week (lot F, D277; MANAGE_SCHEDULE): tracks, the recurring week
 * changed "from a day" (booked classes keep their members), one-off classes and the booking window.
 * Rigel checks the permission on the box of every request.
 */
@Component({
  viewProviders: [provideIcons({heroArrowLeft, heroPencilSquare, heroPlus, heroTrash})],
  selector: 'app-schedule-manage',
  standalone: true,
  imports: [RouterLink, ReactiveFormsModule, TranslatePipe, NgIcon, HlmButton, HlmInput, HlmLabel, HlmSpinner,
    PageComponent, ConfirmDialogComponent, NativeSelectDirective, StaffGymPickerComponent],
  templateUrl: './schedule-manage.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class ScheduleManageComponent {
  // --- INJECTIONS ---
  private readonly scheduleService = inject(ScheduleService);
  private readonly slotService = inject(SlotService);
  private readonly gymService = inject(GymService);
  private readonly notificationService = inject(NotificationService);
  private readonly translate = inject(TranslateService);
  private readonly fb = inject(FormBuilder);

  // --- STATE (SIGNALS & VARIABLES) ---
  protected readonly gym = planningGymSelection('MANAGE_SCHEDULE');
  protected readonly today = localDate();
  protected readonly tracks = signal<TrackResponse[]>([]);
  protected readonly recurring = signal<RecurringSlotResponse[]>([]);
  protected readonly settings = signal<PlanningSettingsResponse | null>(null);
  protected readonly members = signal<GymAthlete[]>([]);
  protected readonly isLoading = signal(false);
  protected readonly hasError = signal(false);
  protected readonly isBusy = signal(false);
  /** Day shown on small screens (ISO, 1 = Monday); larger screens show the whole week. */
  protected readonly day = signal(isoDayOfWeek(localDate()));
  protected readonly editor = signal<Editor>(null);
  protected readonly dialog = signal<Dialog>(null);
  protected readonly dialogFrom = signal(addDays(localDate(), 1));
  protected readonly sessionTypes: SessionType[] = ['WOD', 'SPECIALTY'];
  protected readonly disciplines = DISCIPLINES;
  protected readonly colors = TRACK_COLORS;
  protected readonly weekDays = [1, 2, 3, 4, 5, 6, 7];

  protected readonly settingsForm = this.fb.nonNullable.group({
    bookingWindowDays: [7, [Validators.required, Validators.min(1), Validators.max(60)]],
    cancellationDeadlineMinutes: [0, [Validators.required, Validators.min(0), Validators.max(1440)]],
    promotionMarginMinutes: [30, [Validators.required, Validators.min(0), Validators.max(240)]],
    noShowLimit: [0, [Validators.required, Validators.min(0), Validators.max(10)]],
    noShowPeriodDays: [30, [Validators.required, Validators.min(7), Validators.max(90)]],
    plansRequired: [false]
  });
  protected readonly trackForm = this.fb.nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(40)]],
    sessionType: ['WOD' as SessionType, Validators.required],
    discipline: ['CROSSFIT' as Discipline, Validators.required],
    color: ['BLUE' as TrackColor, Validators.required],
    sortOrder: [0, [Validators.min(0), Validators.max(99)]]
  });
  protected readonly slotForm = this.fb.nonNullable.group({
    trackId: ['', Validators.required],
    dayOfWeek: [1, Validators.required],
    date: [addDays(localDate(), 1)],
    startTime: ['', Validators.required],
    durationMinutes: [60, [Validators.required, Validators.min(15), Validators.max(240)]],
    capacity: [12, [Validators.required, Validators.min(1), Validators.max(200)]],
    coachId: [''],
    from: [addDays(localDate(), 1), Validators.required]
  });

  // --- COMPUTED STATE ---
  private readonly lang = computed(() => this.translate.currentLang() ?? this.translate.fallbackLang() ?? 'en');
  /** Week day names from a known Monday (2026-11-02). */
  protected readonly dayNames = computed(() => this.weekDays.map(d =>
    new Date(`2026-11-0${d + 1}T12:00:00`).toLocaleDateString(this.lang(), {weekday: 'long'})));
  protected readonly shortDayNames = computed(() => this.weekDays.map(d =>
    new Date(`2026-11-0${d + 1}T12:00:00`).toLocaleDateString(this.lang(), {weekday: 'short'})));
  private readonly trackById = computed(() => new Map(this.tracks().map(t => [t.id, t])));
  /** Classes of the recurring week per day, in time order (rows still valid or starting later). */
  protected readonly week = computed(() => this.weekDays.map(day => this.recurring()
    .filter(s => s.dayOfWeek === day)
    .sort((a, b) => a.startTime.localeCompare(b.startTime) || a.validFrom.localeCompare(b.validFrom))));
  protected readonly coaches = computed(() => this.members().filter(m => m.role !== 'ATHLETE'));
  private readonly coachNames = computed(() => new Map(this.members().map(m => [m.id, m.displayName])));

  // --- LIFECYCLE ---
  constructor() {
    effect(() => {
      const gymId = this.gym.gymId();
      if (gymId !== null) untracked(() => this.load(gymId));
    });
  }

  // --- DATA FETCHING ---
  private load(gymId: number): void {
    this.isLoading.set(true);
    this.hasError.set(false);
    this.editor.set(null);
    const context = new HttpContext().set(BYPASS_LOADER, true);
    forkJoin({
      tracks: this.scheduleService.getTracks(gymId, context),
      recurring: this.scheduleService.getRecurringSlots(gymId, context),
      settings: this.scheduleService.getSettings(gymId)
    }).subscribe({
      next: ({tracks, recurring, settings}) => {
        this.tracks.set(tracks);
        this.recurring.set(recurring);
        this.settings.set(settings);
        this.settingsForm.reset({
          bookingWindowDays: settings.bookingWindowDays,
          cancellationDeadlineMinutes: settings.cancellationDeadlineMinutes,
          promotionMarginMinutes: settings.promotionMarginMinutes,
          noShowLimit: settings.noShowLimit ?? 0,
          noShowPeriodDays: settings.noShowPeriodDays,
          plansRequired: settings.plansRequired
        });
        this.isLoading.set(false);
      },
      error: () => {
        this.hasError.set(true);
        this.isLoading.set(false);
      }
    });
    this.gymService.getAthletes(gymId).subscribe({next: m => this.members.set(m), error: () => this.members.set([])});
  }

  private reload(): void {
    const gymId = this.gym.gymId();
    if (gymId !== null) this.load(gymId);
    this.slotService.notifyRefresh();
  }

  // --- ACTIONS & EVENTS ---
  protected saveSettings(): void {
    const gymId = this.gym.gymId();
    if (gymId === null || this.settingsForm.invalid) return;
    this.send(this.scheduleService.updateSettings(gymId, this.settingsForm.getRawValue()),
      'PLANNING.MESSAGES.SETTINGS_SAVED');
  }

  protected editTrack(track: TrackResponse | null): void {
    this.trackForm.reset(track
      ? {name: track.name, sessionType: track.sessionType, discipline: track.discipline, color: track.color, sortOrder: track.sortOrder}
      : {name: '', sessionType: 'WOD', discipline: 'CROSSFIT', color: 'BLUE', sortOrder: this.tracks().length});
    this.editor.set({kind: 'track', track});
  }

  protected saveTrack(): void {
    const gymId = this.gym.gymId();
    const editor = this.editor();
    if (gymId === null || editor?.kind !== 'track') return;
    if (this.trackForm.invalid) {
      this.trackForm.markAllAsTouched();
      return;
    }
    const request = {...this.trackForm.getRawValue(), name: this.trackForm.getRawValue().name.trim()};
    this.send(editor.track ? this.scheduleService.updateTrack(editor.track.id, request)
      : this.scheduleService.createTrack(gymId, request), 'PLANNING.MESSAGES.TRACK_SAVED');
  }

  protected editRecurring(slot: RecurringSlotResponse | null, day?: number): void {
    const tomorrow = addDays(this.today, 1);
    this.slotForm.reset({
      trackId: slot ? String(slot.trackId) : String(this.tracks()[0]?.id ?? ''),
      dayOfWeek: slot?.dayOfWeek ?? day ?? this.day(),
      date: tomorrow,
      startTime: slot ? hhmm(slot.startTime) : '',
      durationMinutes: slot?.durationMinutes ?? 60,
      capacity: slot?.capacity ?? 12,
      coachId: slot?.coachId != null ? String(slot.coachId) : '',
      from: slot && slot.validFrom > tomorrow ? slot.validFrom : tomorrow
    });
    this.editor.set({kind: 'recurring', slot});
  }

  protected editOneOff(): void {
    this.slotForm.reset({
      trackId: String(this.tracks()[0]?.id ?? ''), dayOfWeek: 1, date: addDays(this.today, 1), startTime: '',
      durationMinutes: 60, capacity: 12, coachId: '', from: addDays(this.today, 1)
    });
    this.editor.set({kind: 'one-off'});
  }

  protected saveSlot(): void {
    const gymId = this.gym.gymId();
    const editor = this.editor();
    if (gymId === null || (editor?.kind !== 'recurring' && editor?.kind !== 'one-off')) return;
    if (this.slotForm.invalid) {
      this.slotForm.markAllAsTouched();
      return;
    }
    const v = this.slotForm.getRawValue();
    const common = {
      trackId: Number(v.trackId), startTime: v.startTime, durationMinutes: v.durationMinutes, capacity: v.capacity,
      coachId: v.coachId ? Number(v.coachId) : null
    };
    if (editor.kind === 'one-off') {
      this.send(this.slotService.createSlot(gymId, {...common, date: v.date}), 'PLANNING.MESSAGES.CLASS_CREATED');
    } else if (editor.slot) {
      this.send(this.scheduleService.updateRecurringSlot(editor.slot.id, {...common, dayOfWeek: v.dayOfWeek}, v.from),
        'PLANNING.MESSAGES.RECURRING_SAVED');
    } else {
      this.send(this.scheduleService.createRecurringSlot(gymId, {...common, dayOfWeek: v.dayOfWeek, validFrom: v.from}),
        'PLANNING.MESSAGES.RECURRING_SAVED');
    }
  }

  protected closeEditor(): void {
    this.editor.set(null);
  }

  protected askArchive(track: TrackResponse): void {
    this.dialog.set({kind: 'archive-track', track});
  }

  protected askDeleteRecurring(slot: RecurringSlotResponse): void {
    this.dialogFrom.set(this.slotForm.controls.from.value || addDays(this.today, 1));
    this.dialog.set({kind: 'delete-recurring', slot});
  }

  protected confirmDialog(): void {
    const dialog = this.dialog();
    this.dialog.set(null);
    if (dialog?.kind === 'archive-track') {
      this.send(this.scheduleService.archiveTrack(dialog.track.id), 'PLANNING.MESSAGES.TRACK_ARCHIVED');
    } else if (dialog?.kind === 'delete-recurring') {
      this.send(this.scheduleService.deleteRecurringSlot(dialog.slot.id, this.dialogFrom()), 'PLANNING.MESSAGES.RECURRING_DELETED');
    }
  }

  // --- HELPERS ---
  protected readonly hhmm = hhmm;
  protected readonly dotClass = trackDotClass;

  protected trackOf(id: number): TrackResponse | undefined {
    return this.trackById().get(id);
  }

  protected coachName(id: number | null | undefined): string | null {
    return id == null ? null : this.coachNames().get(id) ?? null;
  }

  protected end(slot: RecurringSlotResponse): string {
    return endTime(slot);
  }

  protected dateLabel(day: string): string {
    return new Date(`${day}T12:00:00`).toLocaleDateString(this.lang(), {day: 'numeric', month: 'short'});
  }

  /** Sends a write, then reloads the page's data (a write of the week may change many classes). */
  private send(call: Observable<unknown>, successKey: string): void {
    this.isBusy.set(true);
    call.subscribe({
      next: () => {
        this.isBusy.set(false);
        this.editor.set(null);
        this.notificationService.showSuccess(this.translate.instant(successKey));
        this.reload();
      },
      error: err => {
        this.isBusy.set(false);
        this.notificationService.showError(problemDetailOf(err) ?? this.translate.instant('PLANNING.MESSAGES.SAVE_ERROR'));
      }
    });
  }
}
