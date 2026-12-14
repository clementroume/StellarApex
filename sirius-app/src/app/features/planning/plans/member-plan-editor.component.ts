import {ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked} from '@angular/core';
import {HttpErrorResponse} from '@angular/common/http';
import {FormBuilder, ReactiveFormsModule, Validators} from '@angular/forms';
import {Observable} from 'rxjs';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {HlmButton} from '@spartan-ng/helm/button';
import {HlmInput} from '@spartan-ng/helm/input';
import {HlmLabel} from '@spartan-ng/helm/label';
import {PlanService} from '../../../api/rigel/services/plan.service';
import {MemberPlanResponse, PlanResponse} from '../../../api/rigel/models/planning.model';
import {NotificationService} from '../../../core/services/notification.service';
import {problemDetailOf} from '../../../core/models/problem-detail.model';
import {NativeSelectDirective} from '../../../shared/component/native-select/native-select.directive';
import {localDate} from '../../sessions/session.utils';
import {planLimit} from './plan.utils';

/**
 * The plans given to one member of a physical box (My box › Members, MANAGE_MEMBERSHIPS, lot G D294-D295):
 * their history, giving a new one, ending or deleting one. One plan at a time: Rigel refuses overlapping days.
 * Days are the box's local days (yyyy-MM-dd); "today" is the device's day, as elsewhere in the planning.
 */
@Component({
  selector: 'app-member-plan-editor',
  standalone: true,
  imports: [ReactiveFormsModule, TranslatePipe, HlmButton, HlmInput, HlmLabel, NativeSelectDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="flex flex-col gap-3 rounded-2xl bg-sunken p-3" data-slot="member-plans">
      <span class="text-sm font-bold">{{ 'PLANNING.PLANS.MEMBER_TITLE' | translate }}</span>
      @if (history() === null) {
        <p class="text-sm text-muted-foreground">{{ 'GLOBAL.LOADING' | translate }}</p>
      } @else if (history()!.length > 0) {
        <ul class="flex flex-col gap-2">
          @for (given of history()!; track given.id) {
            <li class="flex flex-wrap items-center gap-2 text-sm" data-slot="member-plan">
              <span class="min-w-0 flex-1">
                <span class="font-bold">{{ given.plan.name }}</span>
                <span class="text-muted-foreground"> · {{ limit(given.plan).key | translate: limit(given.plan).params }}</span>
                <span class="block text-xs text-muted-foreground">{{ days(given) }}</span>
              </span>
              @if (given.capabilities.canModify) {
                @if (canEnd(given)) {
                  <button type="button" hlmBtn variant="ghost" size="sm" [disabled]="isBusy()" (click)="end(given)">
                    {{ 'PLANNING.PLANS.END_TODAY' | translate }}
                  </button>
                }
                <button type="button" hlmBtn variant="ghost" size="sm" class="text-destructive" [disabled]="isBusy()"
                        (click)="remove(given)">{{ 'GLOBAL.DELETE' | translate }}</button>
              }
            </li>
          }
        </ul>
      } @else {
        <p class="text-sm text-muted-foreground">{{ 'PLANNING.PLANS.MEMBER_NONE' | translate }}</p>
      }
      @if (plans().length > 0) {
        <form class="grid gap-3 md:grid-cols-3" [formGroup]="form" (ngSubmit)="give()" data-slot="give-plan">
          <label class="flex flex-col gap-1.5">
            <span hlmLabel>{{ 'PLANNING.PLANS.PLAN' | translate }}</span>
            <select appNativeSelect formControlName="planId">
              @for (plan of plans(); track plan.id) {
                <option [ngValue]="plan.id">{{ plan.name }}</option>
              }
            </select>
          </label>
          <label class="flex flex-col gap-1.5">
            <span hlmLabel>{{ 'PLANNING.PLANS.FROM' | translate }}</span>
            <input hlmInput type="date" formControlName="validFrom"/>
          </label>
          <label class="flex flex-col gap-1.5">
            <span hlmLabel>{{ (isPack() ? 'PLANNING.PLANS.UNTIL_REQUIRED' : 'PLANNING.PLANS.UNTIL') | translate }}</span>
            <input hlmInput type="date" formControlName="validUntil" [required]="isPack()"/>
          </label>
          <button type="submit" hlmBtn class="md:col-span-3 md:justify-self-end"
                  [disabled]="isBusy() || form.invalid || (isPack() && !form.controls.validUntil.value)">
            {{ 'PLANNING.PLANS.GIVE' | translate }}
          </button>
        </form>
      }
    </div>
  `
})
export class MemberPlanEditorComponent {
  // --- INJECTIONS ---
  private readonly planService = inject(PlanService);
  private readonly notificationService = inject(NotificationService);
  private readonly translate = inject(TranslateService);
  private readonly fb = inject(FormBuilder);

  // --- STATE (SIGNALS & VARIABLES) ---
  readonly gymId = input.required<number>();
  readonly userId = input.required<number>();
  /** The box's plans that can be given (not archived). */
  readonly plans = input<PlanResponse[]>([]);
  /** A plan was given, changed or deleted. */
  readonly changed = output<void>();
  /** The member's plans, null while loading. */
  protected readonly history = signal<MemberPlanResponse[] | null>(null);
  protected readonly isBusy = signal(false);
  private readonly selectedPlanId = signal<number | null>(null);
  readonly form = this.fb.group({
    planId: this.fb.control<number | null>(null, Validators.required),
    validFrom: this.fb.nonNullable.control(localDate(new Date()), Validators.required),
    validUntil: this.fb.control<string | null>(null)
  });

  // --- COMPUTED STATE ---
  protected readonly isPack = computed(() => this.plans().find(p => p.id === this.selectedPlanId())?.kind === 'PACK');

  // --- LIFECYCLE ---
  constructor() {
    this.form.controls.planId.valueChanges.subscribe(id => this.selectedPlanId.set(id));
    effect(() => {
      const gymId = this.gymId();
      const userId = this.userId();
      untracked(() => this.load(gymId, userId));
    });
    effect(() => {
      const first = this.plans()[0]?.id ?? null;
      untracked(() => {
        if (this.form.controls.planId.value === null) this.form.controls.planId.setValue(first);
      });
    });
  }

  // --- DATA FETCHING ---
  private load(gymId: number, userId: number): void {
    this.planService.getMemberPlans(gymId, userId).subscribe({
      next: history => this.history.set(history),
      error: () => this.history.set([])
    });
  }

  // --- ACTIONS & EVENTS ---
  protected give(): void {
    const value = this.form.getRawValue();
    if (this.form.invalid || value.planId === null) return;
    this.run(this.planService.give(this.gymId(), this.userId(), {
      planId: value.planId, validFrom: value.validFrom, validUntil: value.validUntil || null
    }), 'PLANNING.PLANS.GIVEN');
  }

  /** Ends a plan today (or, if it starts later, on its first day). */
  protected end(given: MemberPlanResponse): void {
    const today = localDate(new Date());
    const until = today < given.validFrom ? given.validFrom : today;
    this.run(this.planService.changeDays(given.id, {validFrom: given.validFrom, validUntil: until}), 'PLANNING.PLANS.ENDED');
  }

  protected remove(given: MemberPlanResponse): void {
    this.run(this.planService.deleteMemberPlan(given.id), 'PLANNING.PLANS.REMOVED');
  }

  // --- HELPERS ---
  protected readonly limit = planLimit;

  protected canEnd(given: MemberPlanResponse): boolean {
    const today = localDate(new Date());
    return !given.validUntil || given.validUntil > today;
  }

  protected days(given: MemberPlanResponse): string {
    const from = this.dayLabel(given.validFrom);
    return given.validUntil
      ? this.translate.instant('PLANNING.PLANS.DAYS', {from, until: this.dayLabel(given.validUntil)})
      : this.translate.instant('PLANNING.PLANS.DAYS_OPEN', {from});
  }

  private dayLabel(day: string): string {
    const lang = this.translate.currentLang() ?? this.translate.fallbackLang() ?? 'en';
    return new Date(`${day}T12:00:00`).toLocaleDateString(lang, {day: 'numeric', month: 'short', year: 'numeric'});
  }

  private run(call: Observable<unknown>, successKey: string): void {
    this.isBusy.set(true);
    call.subscribe({
      next: () => {
        this.isBusy.set(false);
        this.notificationService.showSuccess(this.translate.instant(successKey));
        this.form.patchValue({validFrom: localDate(new Date()), validUntil: null});
        this.load(this.gymId(), this.userId());
        this.changed.emit();
      },
      error: (err: HttpErrorResponse) => {
        this.isBusy.set(false);
        this.notificationService.showError(problemDetailOf(err) ?? this.translate.instant('PLANNING.MESSAGES.SAVE_ERROR'));
      }
    });
  }
}
