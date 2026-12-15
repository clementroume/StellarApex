import {ChangeDetectionStrategy, Component, computed, effect, inject, input, numberAttribute, signal} from '@angular/core';
import {RouterLink} from '@angular/router';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {NgIcon, provideIcons} from '@ng-icons/core';
import {heroArrowLeft} from '@ng-icons/heroicons/outline';
import {HlmButton} from '@spartan-ng/helm/button';
import {HlmBadge} from '@spartan-ng/helm/badge';
import {HlmSpinner} from '@spartan-ng/helm/spinner';
import {AttendanceService} from '../../../api/rigel/services/attendance.service';
import {PlanService} from '../../../api/rigel/services/plan.service';
import {
  MemberClassResponse, MemberPlanResponse, MemberPlanningResponse
} from '../../../api/rigel/models/planning.model';
import {PageComponent} from '../../../shared/component/page/page.component';
import {localDate, shortDay} from '../../sessions/session.utils';
import {MemberNames} from '../member-names';
import {hhmm} from '../planning.utils';

/** Badge of a class on the sheet: a translation key and a badge variant. */
interface ClassState {
  key: string;
  variant: 'default' | 'highlight' | 'warning' | 'destructive';
}

/**
 * A member's planning sheet (staff of any role, D298): their plan, missed classes and classes of
 * the last weeks and the next days. Excusing a missed class happens on the class page.
 */
@Component({
  selector: 'app-member-sheet',
  imports: [RouterLink, TranslatePipe, NgIcon, HlmButton, HlmBadge, HlmSpinner, PageComponent],
  providers: [MemberNames],
  viewProviders: [provideIcons({heroArrowLeft})],
  templateUrl: './member-sheet.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class MemberSheetComponent {
  // --- INJECTIONS ---
  private readonly attendanceService = inject(AttendanceService);
  private readonly planService = inject(PlanService);
  private readonly translate = inject(TranslateService);
  protected readonly names = inject(MemberNames);

  // --- STATE (SIGNALS & VARIABLES) ---
  /** Route parameter. */
  readonly userId = input.required({transform: numberAttribute});
  /** Query parameter: the box the sheet belongs to. */
  readonly gym = input<number | undefined, unknown>(undefined,
    {transform: (v: unknown) => (v === undefined || v === null || v === '' ? undefined : numberAttribute(v))});
  protected readonly sheet = signal<MemberPlanningResponse | null>(null);
  protected readonly plan = signal<MemberPlanResponse | null>(null);
  protected readonly isLoading = signal(true);
  protected readonly hasError = signal(false);
  private readonly today = localDate();
  protected readonly hhmm = hhmm;

  // --- COMPUTED STATE ---
  private readonly lang = computed(() => this.translate.currentLang() ?? this.translate.fallbackLang() ?? 'en');
  protected readonly coming = computed(() =>
    (this.sheet()?.classes ?? []).filter(c => !c.started && c.status !== 'CANCELLED').reverse());
  protected readonly past = computed(() =>
    (this.sheet()?.classes ?? []).filter(c => c.started || c.status === 'CANCELLED'));

  // --- LIFECYCLE ---
  constructor() {
    effect(() => {
      const gymId = this.gym();
      const userId = this.userId();
      if (gymId === undefined || Number.isNaN(gymId)) {
        this.isLoading.set(false);
        this.hasError.set(true);
        return;
      }
      this.load(gymId, userId);
    });
  }

  // --- DATA FETCHING ---
  private load(gymId: number, userId: number): void {
    this.isLoading.set(true);
    this.hasError.set(false);
    this.names.ensure([userId]);
    this.attendanceService.getMemberSheet(gymId, userId).subscribe({
      next: sheet => {
        this.sheet.set(sheet);
        this.isLoading.set(false);
      },
      error: () => {
        this.sheet.set(null);
        this.hasError.set(true);
        this.isLoading.set(false);
      }
    });
    this.planService.getMemberPlans(gymId, userId).subscribe({
      next: plans => this.plan.set(plans.find(p => p.validFrom <= this.today
        && (!p.validUntil || p.validUntil >= this.today)) ?? null),
      error: () => this.plan.set(null)
    });
  }

  // --- HELPERS ---
  protected shortDate(day: string): string {
    return shortDay(day, this.lang());
  }

  /** What happened to a booking, as the member's coach reads it. */
  protected stateOf(c: MemberClassResponse): ClassState {
    if (c.status === 'WAITLISTED') return {key: 'PLANNING.SHEET.WAITING', variant: 'default'};
    if (c.status === 'EXPIRED') return {key: 'PLANNING.SHEET.EXPIRED', variant: 'default'};
    if (c.status === 'CANCELLED') {
      if (c.lateCancel) return {key: c.excused ? 'PLANNING.MISSED.EXCUSED' : 'PLANNING.MISSED.LATE_CANCEL',
        variant: c.excused ? 'default' : 'warning'};
      // Left by the member, or withdrawn because they got a place in an overlapping class
      if (c.leftWaitlist) return {key: c.cancelReason === 'ATHLETE' || c.cancelReason === 'PROMOTED_ELSEWHERE'
        ? 'PLANNING.WAITLIST.LEFT' : 'PLANNING.WAITLIST.REMOVED_BY_BOX', variant: 'default'};
      return {key: c.cancelReason === 'ATHLETE' ? 'PLANNING.SHEET.CANCELLED' : 'PLANNING.CANCELLED_BY_BOX',
        variant: 'default'};
    }
    if (!c.started) return {key: 'PLANNING.BOOKED', variant: 'highlight'};
    if (c.attendance === 'ABSENT') return {key: c.excused ? 'PLANNING.MISSED.EXCUSED' : 'PLANNING.MISSED.ABSENT',
      variant: c.excused ? 'default' : 'warning'};
    return {key: c.attendance === 'PRESENT' ? 'PLANNING.ATTENDANCE.PRESENT' : 'PLANNING.PRESUMED', variant: 'default'};
  }
}
