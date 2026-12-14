import {ChangeDetectionStrategy, Component, computed, effect, inject, input, numberAttribute, signal} from '@angular/core';
import {RouterLink} from '@angular/router';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {NgIcon, provideIcons} from '@ng-icons/core';
import {heroArrowLeft} from '@ng-icons/heroicons/outline';
import {HlmButton} from '@spartan-ng/helm/button';
import {HlmBadge} from '@spartan-ng/helm/badge';
import {HlmSpinner} from '@spartan-ng/helm/spinner';
import {forkJoin} from 'rxjs';
import {AttendanceService} from '../../../api/rigel/services/attendance.service';
import {AttendanceStatsResponse, MemberAttendanceResponse} from '../../../api/rigel/models/planning.model';
import {PageComponent} from '../../../shared/component/page/page.component';
import {StaffGymPickerComponent} from '../../box/staff-gym';
import {addDays, localDate, shortDay} from '../../sessions/session.utils';
import {planningGymSelection} from '../planning-gym';
import {MemberNames} from '../member-names';
import {hhmm, trackDotClass} from '../planning.utils';
import {barWidth, daysBetween, hasClasses, percent, weekdayName} from './attendance.utils';

/** Periods offered, in weeks back from today. */
const PERIODS = [4, 12] as const;

/**
 * Attendance of a box (staff of any role, D298): planned (booked) against done (present), per
 * track, per class time and per week, then the members, the longest without a class first.
 */
@Component({
  selector: 'app-attendance-stats',
  imports: [RouterLink, TranslatePipe, NgIcon, HlmButton, HlmBadge, HlmSpinner, PageComponent, StaffGymPickerComponent],
  providers: [MemberNames],
  viewProviders: [provideIcons({heroArrowLeft})],
  templateUrl: './attendance-stats.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class AttendanceStatsComponent {
  // --- INJECTIONS ---
  private readonly attendanceService = inject(AttendanceService);
  private readonly translate = inject(TranslateService);
  protected readonly names = inject(MemberNames);

  // --- STATE (SIGNALS & VARIABLES) ---
  /** Query parameter: the box to show first (back from a member's sheet). */
  readonly gymParam = input<number | undefined, unknown>(undefined, {
    alias: 'gym',
    transform: (v: unknown) => (v === undefined || v === null || v === '' ? undefined : numberAttribute(v))
  });
  protected readonly gym = planningGymSelection('STAFF');
  protected readonly periods = PERIODS;
  protected readonly weeks = signal<number>(4);
  protected readonly stats = signal<AttendanceStatsResponse | null>(null);
  protected readonly members = signal<MemberAttendanceResponse[]>([]);
  protected readonly isLoading = signal(true);
  protected readonly hasError = signal(false);
  protected readonly today = localDate();
  protected readonly percent = percent;
  protected readonly barWidth = barWidth;
  protected readonly hhmm = hhmm;
  protected readonly trackDotClass = trackDotClass;

  // --- COMPUTED STATE ---
  private readonly lang = computed(() => this.translate.currentLang() ?? this.translate.fallbackLang() ?? 'en');
  protected readonly held = computed(() => hasClasses(this.stats()?.totals));
  /** Class times, the least filled first: where the box has room. */
  protected readonly slotTimes = computed(() => [...(this.stats()?.slotTimes ?? [])]
    .sort((a, b) => (a.figures.fillRate ?? 0) - (b.figures.fillRate ?? 0)));
  /** Bars scale on the busiest week's bookings (places would flatten them on a large box). */
  protected readonly maxWeekBooked = computed(() =>
    Math.max(1, ...(this.stats()?.weeks ?? []).map(w => w.figures.booked)));

  // --- LIFECYCLE ---
  constructor() {
    effect(() => {
      const asked = this.gymParam();
      if (asked !== undefined && !Number.isNaN(asked)) this.gym.select(asked);
    });
    effect(() => {
      const gymId = this.gym.gymId();
      if (gymId !== null) this.load(gymId, this.weeks());
    });
  }

  // --- DATA FETCHING ---
  private load(gymId: number, weeks: number): void {
    this.isLoading.set(true);
    this.hasError.set(false);
    const from = addDays(this.today, -7 * weeks + 1);
    forkJoin([
      this.attendanceService.getStats(gymId, from, this.today),
      this.attendanceService.getMembers(gymId, from, this.today)
    ]).subscribe({
      next: ([stats, members]) => {
        this.stats.set(stats);
        this.members.set(members);
        this.names.ensure(members.map(m => m.userId));
        this.isLoading.set(false);
      },
      error: () => {
        this.stats.set(null);
        this.members.set([]);
        this.hasError.set(true);
        this.isLoading.set(false);
      }
    });
  }

  // --- HELPERS ---
  protected shortDate(day: string): string {
    return shortDay(day, this.lang());
  }

  protected weekday(day: string): string {
    return weekdayName(day, this.lang());
  }

  /** "12 days" since the last class, or null when never. */
  protected daysAway(last: string | null | undefined): number | null {
    return last ? daysBetween(last, this.today) : null;
  }

  protected weekHeight(value: number): string {
    return `${Math.round((value / this.maxWeekBooked()) * 100)}%`;
  }
}
