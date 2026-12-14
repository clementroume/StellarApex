import {ChangeDetectionStrategy, Component, effect, inject, input, signal, untracked} from '@angular/core';
import {HttpContext, HttpErrorResponse} from '@angular/common/http';
import {FormBuilder, ReactiveFormsModule, Validators} from '@angular/forms';
import {forkJoin} from 'rxjs';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {NgIcon, provideIcons} from '@ng-icons/core';
import {heroPencilSquare, heroPlus, heroTrash} from '@ng-icons/heroicons/outline';
import {HlmButton} from '@spartan-ng/helm/button';
import {HlmCardImports} from '@spartan-ng/helm/card';
import {HlmInput} from '@spartan-ng/helm/input';
import {HlmLabel} from '@spartan-ng/helm/label';
import {PlanService} from '../../../api/rigel/services/plan.service';
import {ScheduleService} from '../../../api/rigel/services/schedule.service';
import {PLAN_KINDS, PlanKind, PlanRequest, PlanResponse, TrackResponse} from '../../../api/rigel/models/planning.model';
import {NotificationService} from '../../../core/services/notification.service';
import {BYPASS_LOADER} from '../../../core/interceptors/loading.interceptor';
import {problemDetailOf} from '../../../core/models/problem-detail.model';
import {ConfirmDialogComponent} from '../../../shared/component/confirm-dialog/confirm-dialog.component';
import {planLimit, planTrackNames} from './plan.utils';

/**
 * The plans of a physical box (My box › Settings, MANAGE_SETTINGS, lot G D294-D295): unlimited, N classes a
 * week or a month, or a pack, and the tracks each opens. A plan already given is archived, never deleted
 * (Rigel decides).
 */
@Component({
  selector: 'app-plans-card',
  standalone: true,
  viewProviders: [provideIcons({heroPencilSquare, heroPlus, heroTrash})],
  imports: [ReactiveFormsModule, TranslatePipe, NgIcon, HlmButton, HlmCardImports, HlmInput, HlmLabel, ConfirmDialogComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './plans-card.component.html'
})
export class PlansCardComponent {
  // --- INJECTIONS ---
  private readonly planService = inject(PlanService);
  private readonly scheduleService = inject(ScheduleService);
  private readonly notificationService = inject(NotificationService);
  private readonly translate = inject(TranslateService);
  private readonly fb = inject(FormBuilder);

  // --- STATE (SIGNALS & VARIABLES) ---
  readonly gymId = input.required<number>();
  protected readonly plans = signal<PlanResponse[]>([]);
  protected readonly tracks = signal<TrackResponse[]>([]);
  protected readonly hasError = signal(false);
  protected readonly isSaving = signal(false);
  /** The plan edited (null = new one), undefined while the form is closed. */
  protected readonly editing = signal<PlanResponse | null | undefined>(undefined);
  protected readonly selectedTracks = signal<number[]>([]);
  protected readonly toDelete = signal<PlanResponse | null>(null);
  protected readonly kinds = PLAN_KINDS;
  readonly form = this.fb.nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(40)]],
    kind: ['WEEKLY' as PlanKind, Validators.required],
    maxBookings: [3, [Validators.min(1), Validators.max(500)]]
  });

  // --- LIFECYCLE ---
  constructor() {
    effect(() => {
      const gymId = this.gymId();
      untracked(() => this.load(gymId));
    });
  }

  // --- DATA FETCHING ---
  private load(gymId: number): void {
    const context = new HttpContext().set(BYPASS_LOADER, true);
    forkJoin([this.planService.getPlans(gymId, context), this.scheduleService.getTracks(gymId, context)]).subscribe({
      next: ([plans, tracks]) => {
        this.plans.set(plans);
        this.tracks.set(tracks);
        this.hasError.set(false);
      },
      error: () => this.hasError.set(true)
    });
  }

  // --- ACTIONS & EVENTS ---
  protected startNew(): void {
    this.form.reset({name: '', kind: 'WEEKLY', maxBookings: 3});
    this.selectedTracks.set([]);
    this.editing.set(null);
  }

  protected startEdit(plan: PlanResponse): void {
    this.form.reset({name: plan.name, kind: plan.kind, maxBookings: plan.maxBookings ?? 3});
    this.selectedTracks.set([...plan.trackIds]);
    this.editing.set(plan);
  }

  protected setKind(kind: PlanKind): void {
    this.form.controls.kind.setValue(kind);
    this.form.markAsDirty();
  }

  protected toggleTrack(id: number): void {
    this.selectedTracks.update(ids => ids.includes(id) ? ids.filter(t => t !== id) : [...ids, id]);
  }

  protected save(): void {
    if (this.form.invalid || this.isSaving()) return;
    const value = this.form.getRawValue();
    const edited = this.editing();
    const request: PlanRequest = {
      name: value.name.trim(),
      kind: value.kind,
      maxBookings: value.kind === 'UNLIMITED' ? null : value.maxBookings,
      trackIds: this.selectedTracks(),
      sortOrder: edited?.sortOrder ?? this.plans().length
    };
    this.isSaving.set(true);
    const call = edited ? this.planService.updatePlan(edited.id, request) : this.planService.createPlan(this.gymId(), request);
    call.subscribe({
      next: () => {
        this.isSaving.set(false);
        this.editing.set(undefined);
        this.notificationService.showSuccess(this.translate.instant('PLANNING.PLANS.SAVED'));
        this.load(this.gymId());
      },
      error: (err: HttpErrorResponse) => {
        this.isSaving.set(false);
        this.notificationService.showError(problemDetailOf(err) ?? this.translate.instant('PLANNING.MESSAGES.SAVE_ERROR'));
      }
    });
  }

  protected confirmDelete(): void {
    const plan = this.toDelete();
    this.toDelete.set(null);
    if (!plan) return;
    this.planService.deletePlan(plan.id).subscribe({
      next: () => {
        this.notificationService.showSuccess(this.translate.instant('PLANNING.PLANS.DELETED'));
        this.load(this.gymId());
      },
      error: (err: HttpErrorResponse) =>
        this.notificationService.showError(problemDetailOf(err) ?? this.translate.instant('PLANNING.MESSAGES.SAVE_ERROR'))
    });
  }

  // --- HELPERS ---
  protected readonly limit = planLimit;

  protected trackNames(plan: PlanResponse): string {
    return planTrackNames(plan, this.tracks()) ?? this.translate.instant('PLANNING.PLANS.ALL_TRACKS');
  }
}
