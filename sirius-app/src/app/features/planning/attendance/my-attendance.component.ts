import {ChangeDetectionStrategy, Component, computed, inject, input, OnInit, signal} from '@angular/core';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {SlotService} from '../../../api/rigel/services/slot.service';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {AttendanceService} from '../../../api/rigel/services/attendance.service';
import {MyAttendanceResponse} from '../../../api/rigel/models/planning.model';
import {shortDay} from '../../sessions/session.utils';

/**
 * The caller's attendance over the last 8 weeks, per box (D299): booked against done, week by week.
 * Facts only, never a judgement. Shown in "My bookings"; nothing when the caller booked nothing.
 */
@Component({
  selector: 'app-my-attendance',
  imports: [TranslatePipe],
  template: `
    @for (box of summaries(); track box.gymId) {
      <section class="mt-6 flex flex-col gap-2" [attr.aria-labelledby]="'attendance-title-' + box.gymId" data-slot="my-attendance">
        <h2 [id]="'attendance-title-' + box.gymId" class="text-lg font-bold">
          {{ 'PLANNING.SUMMARY.TITLE' | translate }}@if (boxName()(box.gymId); as name) { · {{ name }} }
        </h2>
        <p class="text-sm text-muted-foreground">
          {{ 'PLANNING.SUMMARY.TOTAL' | translate: {present: total(box).present, booked: total(box).booked} }}
        </p>
        <div class="rounded-3xl bg-card p-4 shadow-card">
          <ul class="flex h-24 items-end gap-1.5">
            @for (w of box.weeks; track w.monday) {
              <li class="flex h-full flex-1 flex-col items-center justify-end gap-1"
                  [attr.aria-label]="('PLANNING.STATS.WEEK_OF' | translate: {date: shortDate(w.monday)}) + ' · ' + ('PLANNING.STATS.PRESENT_OF' | translate: {present: w.present, booked: w.booked})">
                <div class="flex w-full flex-1 items-end justify-center gap-0.5" aria-hidden="true">
                  <span class="w-1/2 max-w-3 rounded-t bg-primary" [style.height]="height(w.booked)"></span>
                  <span class="w-1/2 max-w-3 rounded-t bg-secondary" [style.height]="height(w.present)"></span>
                </div>
                <span class="text-[10px] text-muted-foreground tabular-nums" aria-hidden="true">{{ shortDate(w.monday) }}</span>
              </li>
            }
          </ul>
          <div class="mt-3 flex gap-4 text-xs text-muted-foreground" aria-hidden="true">
            <span class="flex items-center gap-1.5"><span class="size-2.5 rounded-[3px] bg-primary"></span>{{ 'PLANNING.STATS.BOOKED' | translate }}</span>
            <span class="flex items-center gap-1.5"><span class="size-2.5 rounded-[3px] bg-secondary"></span>{{ 'PLANNING.STATS.PRESENT' | translate }}</span>
          </div>
        </div>
      </section>
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class MyAttendanceComponent implements OnInit {
  // --- INJECTIONS ---
  private readonly attendanceService = inject(AttendanceService);
  private readonly translate = inject(TranslateService);
  private readonly slotService = inject(SlotService);

  // --- STATE (SIGNALS & VARIABLES) ---
  /** Name of a box, shown when the caller has several; null to leave it out. */
  readonly boxName = input<(gymId: number) => string | null>(() => null);
  protected readonly summaries = signal<MyAttendanceResponse[]>([]);

  // --- COMPUTED STATE ---
  private readonly lang = computed(() => this.translate.currentLang() ?? this.translate.fallbackLang() ?? 'en');
  private readonly max = computed(() =>
    Math.max(1, ...this.summaries().flatMap(s => s.weeks.map(w => w.booked))));

  // --- LIFECYCLE ---
  constructor() {
    // A booking changed from "My bookings": the weeks follow
    this.slotService.refreshNeeded$.pipe(takeUntilDestroyed()).subscribe(() => this.load());
  }

  ngOnInit(): void {
    this.load();
  }

  // --- DATA FETCHING ---
  private load(): void {
    this.attendanceService.getMySummary(8).subscribe({
      // A box where nothing was booked over the weeks shows nothing
      next: list => this.summaries.set(list.filter(s => s.weeks.some(w => w.booked + w.lateCancels > 0))),
      error: () => this.summaries.set([])
    });
  }

  // --- HELPERS ---
  protected total(box: MyAttendanceResponse): {booked: number; present: number} {
    return box.weeks.reduce((t, w) => ({booked: t.booked + w.booked, present: t.present + w.present}),
      {booked: 0, present: 0});
  }

  protected height(value: number): string {
    return `${Math.round((value / this.max()) * 100)}%`;
  }

  protected shortDate(day: string): string {
    return shortDay(day, this.lang());
  }
}
