import {ChangeDetectionStrategy, Component, computed, inject, OnInit, signal} from '@angular/core';
import {HttpErrorResponse} from '@angular/common/http';
import {toSignal} from '@angular/core/rxjs-interop';
import {FormControl, FormGroup, ReactiveFormsModule} from '@angular/forms';
import {ActivatedRoute, Router, RouterModule} from '@angular/router';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {NgIconComponent, provideIcons} from '@ng-icons/core';
import {heroBuildingOffice, heroChevronLeft, heroGlobeAlt, heroLockClosed, heroTrophy} from '@ng-icons/heroicons/outline';
import {HlmBadge} from '@spartan-ng/helm/badge';
import {HlmButton} from '@spartan-ng/helm/button';
import {HlmSpinner} from '@spartan-ng/helm/spinner';
import {NativeSelectDirective} from '../../../shared/component/native-select/native-select.directive';
import {WodService} from '../../../api/aldebaran/services/wod.service';
import {WodRequest, WodResponse} from '../../../api/aldebaran/models/wod.model';
import {AccessService} from '../../../core/services/access.service';
import {NotificationService} from '../../../core/services/notification.service';
import {ProblemDetail} from '../../../core/models/problem-detail.model';
import {WodEditorComponent} from '../wod-editor/wod-editor.component';
import {PageComponent} from '../../../shared/component/page/page.component';

export type WodFormVisibility = 'PRIVATE' | 'GYM';

/**
 * WOD page editor (`/wods/new`, `/wods/:id/edit`): the shared WOD editor plus who the WOD belongs to
 * (personal or a box / program the user may program, public, competition of a physical box), shown in the
 * editor's WOD tab. Ownership is set on creation only (Aldebaran ignores it on update); rights are Aldebaran's.
 */
@Component({
  selector: 'app-wod-form',
  standalone: true,
  viewProviders: [provideIcons({heroBuildingOffice, heroGlobeAlt, heroLockClosed, heroTrophy, heroChevronLeft})],
  imports: [ReactiveFormsModule, RouterModule, TranslatePipe, NgIconComponent, HlmBadge, HlmButton, HlmSpinner, NativeSelectDirective,
    WodEditorComponent, PageComponent],
  templateUrl: './wod-form.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class WodFormComponent implements OnInit {
  // --- INJECTIONS ---
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly wodService = inject(WodService);
  private readonly accessService = inject(AccessService);
  private readonly notificationService = inject(NotificationService);
  private readonly translate = inject(TranslateService);

  // --- STATE (SIGNALS & VARIABLES) ---
  readonly isEditMode = signal(false);
  readonly isLoading = signal(false);
  readonly isSaving = signal(false);
  /** The edited WOD (ownership kept: an edition never moves it to another box or author). */
  readonly originalWod = signal<WodResponse | null>(null);
  /** Aldebaran's right to change `isPublic`: from the edited WOD, else from the reference data. */
  readonly canPublish = signal(false);
  readonly publication = new FormGroup({
    visibility: new FormControl<WodFormVisibility>('PRIVATE', {nonNullable: true}),
    gymId: new FormControl<number | null>(null),
    isPublic: new FormControl<boolean>(false, {nonNullable: true}),
    competition: new FormControl<boolean>(false, {nonNullable: true})
  });
  private readonly publicationValue = toSignal(this.publication.valueChanges, {initialValue: this.publication.getRawValue()});

  // --- COMPUTED STATE ---
  /** Boxes and programs where the user may program WODs (WOD_WRITE), as Aldebaran checks on creation. */
  readonly writableGyms = computed(() => this.accessService.gymsWithPermission('WOD_WRITE'));
  readonly canTargetGym = computed(() => this.writableGyms().length > 0);
  readonly originalGymName = computed(() => {
    const gymId = this.originalWod()?.gymId;
    return this.accessService.memberships().find(m => m.gymId === gymId)?.gymName ?? null;
  });
  /**
   * Competitions exist in physical boxes only: never in a personal WOD nor a program. A public WOD cannot become one
   * without the right to unpublish it.
   */
  readonly canBeCompetition = computed(() => {
    if (this.originalWod()?.isPublic && !this.canPublish()) return false;
    const v = {...this.publication.getRawValue(), ...this.publicationValue()};
    if (v.visibility !== 'GYM') return false;
    const gymId = this.originalWod()?.gymId ?? v.gymId;
    const gym = this.accessService.memberships().find(m => m.gymId === gymId);
    return !gym?.gymProgramming;
  });
  /** A box WOD flagged as competition: the public switch is then hidden (never public). */
  readonly isCompetition = computed(() => this.canBeCompetition() && !!this.publicationValue().competition);
  /** The box the WOD is written for (null: personal), for the WODs it may follow. */
  readonly linkGymId = computed(() => {
    const v = {...this.publication.getRawValue(), ...this.publicationValue()};
    return v.visibility === 'GYM' ? this.originalWod()?.gymId ?? v.gymId ?? null : null;
  });
  readonly visibility = computed(() => this.publicationValue().visibility ?? this.publication.controls.visibility.value);

  // --- LIFECYCLE ---
  ngOnInit(): void {
    const idParam = this.route.snapshot.paramMap.get('id');
    if (idParam && !Number.isNaN(Number(idParam))) {
      this.isEditMode.set(true);
      this.loadWod(Number(idParam));
    } else {
      this.applyCreationPreset();
      this.wodService.getReferenceData().subscribe({
        next: reference => this.canPublish.set(reference.canPublish),
        error: () => {}
      });
    }
  }

  // --- DATA FETCHING ---
  private loadWod(id: number): void {
    this.isLoading.set(true);
    this.wodService.getWod(id).subscribe({
      next: wod => {
        if (wod.capabilities && (!wod.capabilities.canModify || wod.capabilities.locked)) {
          const key = wod.capabilities.locked ? 'WOD.MESSAGES.LOCKED' : 'WOD.MESSAGES.FORBIDDEN';
          this.notificationService.showError(this.translate.instant(key));
          void this.router.navigate(['/wods', id]);
          return;
        }
        this.originalWod.set(wod);
        this.canPublish.set(!!wod.capabilities?.canPublish);
        this.publication.patchValue({
          visibility: wod.gymId == null ? 'PRIVATE' : 'GYM', gymId: wod.gymId ?? null,
          isPublic: wod.isPublic, competition: wod.competition
        });
        // Aldebaran ignores ownership changes on update (WodMapper.updateEntity)
        this.publication.controls.visibility.disable();
        this.publication.controls.gymId.disable();
        this.isLoading.set(false);
      },
      error: (err: HttpErrorResponse) => {
        this.handleError(err);
        void this.router.navigate(['/wods']);
      }
    });
  }

  /**
   * Presets the visibility from the list's create button: `?gymId=` targets that box when the user may program
   * it, `?visibility=PRIVATE` a personal WOD; otherwise the first writable box.
   */
  private applyCreationPreset(): void {
    const query = this.route.snapshot.queryParamMap;
    const requestedGymId = Number(query?.get('gymId'));
    const writable = this.writableGyms();
    if (query?.get('visibility') === 'PRIVATE' || writable.length === 0) {
      this.publication.patchValue({visibility: 'PRIVATE', gymId: null});
    } else if (writable.some(g => g.gymId === requestedGymId)) {
      this.publication.patchValue({visibility: 'GYM', gymId: requestedGymId});
    } else {
      this.publication.patchValue({visibility: 'GYM', gymId: writable[0].gymId});
    }
  }

  // --- ACTIONS & EVENTS ---
  save(request: WodRequest): void {
    const payload = this.withPublication(request);
    const original = this.originalWod();
    this.isSaving.set(true);
    const request$ = original ? this.wodService.updateWod(original.id, payload) : this.wodService.createWod(payload);
    request$.subscribe({
      next: saved => {
        const key = original ? 'WOD.MESSAGES.SUCCESS_UPDATE' : 'WOD.MESSAGES.SUCCESS_CREATE';
        this.notificationService.showSuccess(this.translate.instant(key));
        this.wodService.notifyRefresh();
        void this.router.navigate(['/wods', saved.id]);
      },
      error: (err: HttpErrorResponse) => {
        this.isSaving.set(false);
        this.handleError(err);
      }
    });
  }

  cancel(): void {
    const original = this.originalWod();
    void this.router.navigate(original ? ['/wods', original.id] : ['/wods']);
  }

  // --- HELPERS ---
  /** Who the WOD belongs to: a box WOD has a box and no author, a personal WOD its author. */
  withPublication(request: WodRequest): WodRequest {
    const v = this.publication.getRawValue();
    const original = this.originalWod();
    const isGym = v.visibility === 'GYM';
    const competition = this.isCompetition();
    return {
      ...request,
      authorId: isGym ? undefined : (original?.authorId ?? this.accessService.userId() ?? undefined),
      gymId: isGym ? (original?.gymId ?? v.gymId ?? undefined) : undefined,
      // A competition WOD is reserved to its box: never public (Aldebaran checks it too)
      isPublic: competition ? false : v.isPublic,
      competition
    };
  }

  private handleError(err: HttpErrorResponse): void {
    const problem: ProblemDetail = err.error;
    if (err.status === 403) {
      this.notificationService.showError(problem?.detail || this.translate.instant('WOD.MESSAGES.FORBIDDEN'));
      return;
    }
    if (err.status === 409) {
      this.notificationService.showError(problem?.detail || this.translate.instant('WOD.MESSAGES.LOCKED'));
      return;
    }
    this.notificationService.showError(problem?.detail || problem?.title || this.translate.instant('GLOBAL.ERROR_UNEXPECTED'));
  }
}
