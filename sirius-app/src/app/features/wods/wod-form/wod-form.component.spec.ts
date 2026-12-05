import {vi} from 'vitest';
import {Component, input, output, signal, WritableSignal} from '@angular/core';
import {ComponentFixture, TestBed} from '@angular/core/testing';
import {ActivatedRoute, provideRouter, Router} from '@angular/router';
import {provideTranslateService} from '@ngx-translate/core';
import {provideIcons} from '@ng-icons/core';
import {of, throwError} from 'rxjs';
import {WodFormComponent} from './wod-form.component';
import {WodEditorComponent} from '../wod-editor/wod-editor.component';
import {WodService} from '../../../api/aldebaran/services/wod.service';
import {NotificationService} from '../../../core/services/notification.service';
import {AccessService} from '../../../core/services/access.service';
import {APP_ICONS} from '../../../app.config';
import {WodRequest, WodResponse} from '../../../api/aldebaran/models/wod.model';

/** The WOD editor is tested apart: the page only adds ownership and saves. */
@Component({selector: 'app-wod-editor', standalone: true, template: '<ng-content select="[publication]"/>'})
class FakeWodEditorComponent {
  readonly initial = input<WodResponse | null>(null);
  readonly gymId = input<number | null | undefined>(undefined);
  readonly submitLabel = input('');
  readonly busy = input(false);
  readonly submitted = output<WodRequest>();
  readonly cancelled = output<void>();
}

describe('WodFormComponent', () => {
  let component: WodFormComponent;
  let fixture: ComponentFixture<WodFormComponent>;
  let router: Router;
  let writableGyms: WritableSignal<any[]>;
  const wodService = {
    getWod: vi.fn().mockName('WodService.getWod'),
    createWod: vi.fn().mockName('WodService.createWod'),
    updateWod: vi.fn().mockName('WodService.updateWod'),
    getReferenceData: vi.fn().mockName('WodService.getReferenceData'),
    notifyRefresh: vi.fn().mockName('WodService.notifyRefresh')
  };
  const notifications = {showSuccess: vi.fn().mockName('showSuccess'), showError: vi.fn().mockName('showError')};

  const existingWod: WodResponse = {
    id: 8, title: 'Gym Fran', wodType: 'FOR_TIME', scoreType: 'TIME', authorId: 3, gymId: 5, isPublic: false,
    competition: false, modalities: [], movements: [], createdAt: '', updatedAt: '',
    capabilities: {canModify: true, locked: false, canJudge: false, canPublish: false}
  };
  const request: WodRequest = {title: 'Cindy', wodType: 'AMRAP', scoreType: 'REPS', isPublic: false, competition: false, movements: []};

  const setup = async (id: string | null, query: Record<string, string> = {}) => {
    await TestBed.configureTestingModule({
      imports: [WodFormComponent],
      providers: [
        provideRouter([]),
        provideIcons(APP_ICONS),
        provideTranslateService(),
        {provide: WodService, useValue: wodService},
        {provide: NotificationService, useValue: notifications},
        {
          provide: AccessService,
          useValue: {
            userId: signal(3),
            memberships: signal([{gymId: 5, gymName: 'Box'}, {gymId: 7, gymName: 'Zeus', gymProgramming: true}]),
            gymsWithPermission: () => writableGyms()
          }
        },
        {provide: ActivatedRoute, useValue: {snapshot: {paramMap: {get: () => id}, queryParamMap: {get: (k: string) => query[k] ?? null}}}}
      ]
    }).overrideComponent(WodFormComponent, {
      remove: {imports: [WodEditorComponent]}, add: {imports: [FakeWodEditorComponent]}
    }).compileComponents();
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigate').mockResolvedValue(true);
    fixture = TestBed.createComponent(WodFormComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  };

  beforeEach(() => {
    vi.clearAllMocks();
    writableGyms = signal<any[]>([]);
    wodService.createWod.mockReturnValue(of({...existingWod, id: 42}));
    wodService.updateWod.mockReturnValue(of(existingWod));
    wodService.getWod.mockReturnValue(of(existingWod));
    wodService.getReferenceData.mockReturnValue(of({canPublish: false}));
  });

  describe('create mode', () => {
    it('should create a personal WOD authored by the current user without the gym option', async () => {
      await setup(null);
      expect(fixture.nativeElement.querySelector('input[value="GYM"]')).toBeNull();
      component.save(request);
      expect(wodService.createWod).toHaveBeenCalledWith(expect.objectContaining({authorId: 3, gymId: undefined, isPublic: false}));
      expect(router.navigate).toHaveBeenCalledWith(['/wods', 42]);
      expect(wodService.notifyRefresh).toHaveBeenCalled();
    });

    it('should offer the public switch only when Aldebaran allows publishing', async () => {
      await setup(null);
      expect(fixture.nativeElement.querySelector('#wod-public')).toBeNull();
      TestBed.resetTestingModule();
      wodService.getReferenceData.mockReturnValue(of({canPublish: true}));
      await setup(null);
      expect(fixture.nativeElement.querySelector('#wod-public')).not.toBeNull();
      component.publication.controls.isPublic.setValue(true);
      expect(component.withPublication(request).isPublic).toBe(true);
    });

    it('should default to the first box the user may program, and send a competition never public', async () => {
      writableGyms.set([{gymId: 5, gymName: 'Box'}, {gymId: 7, gymName: 'Zeus'}]);
      await setup(null);
      expect(component.publication.getRawValue()).toMatchObject({visibility: 'GYM', gymId: 5});
      component.publication.patchValue({competition: true, isPublic: true});
      expect(component.withPublication(request)).toMatchObject({gymId: 5, authorId: undefined, competition: true, isPublic: false});
      // A program has no competition
      component.publication.patchValue({gymId: 7});
      expect(component.canBeCompetition()).toBe(false);
    });

    it('should follow the list button preset: the requested box, else the first, or a personal WOD', async () => {
      writableGyms.set([{gymId: 5, gymName: 'Box'}, {gymId: 7, gymName: 'Zeus'}]);
      await setup(null, {gymId: '7'});
      expect(component.publication.getRawValue()).toMatchObject({visibility: 'GYM', gymId: 7});
      TestBed.resetTestingModule();
      await setup(null, {visibility: 'PRIVATE'});
      expect(component.publication.getRawValue()).toMatchObject({visibility: 'PRIVATE', gymId: null});
    });

    it('should show the backend error, and a dedicated message for a forbidden save', async () => {
      await setup(null);
      wodService.createWod.mockReturnValue(throwError(() => ({status: 400, error: {detail: 'Bad'}})));
      component.save(request);
      expect(notifications.showError).toHaveBeenCalledWith('Bad');
      wodService.createWod.mockReturnValue(throwError(() => ({status: 403, error: {}})));
      component.save(request);
      expect(notifications.showError).toHaveBeenCalledWith('WOD.MESSAGES.FORBIDDEN');
    });
  });

  describe('edit mode', () => {
    it('should load the WOD, lock the ownership and keep the original box on update', async () => {
      await setup('8');
      expect(component.originalWod()).toEqual(existingWod);
      expect(component.publication.controls.visibility.disabled).toBe(true);
      expect(component.publication.controls.gymId.disabled).toBe(true);
      component.save(request);
      expect(wodService.updateWod).toHaveBeenCalledWith(8, expect.objectContaining({gymId: 5, authorId: undefined}));
    });

    it('should hide the public switch but keep a public WOD public without the right', async () => {
      wodService.getWod.mockReturnValue(of({...existingWod, isPublic: true}));
      await setup('8');
      expect(fixture.nativeElement.querySelector('#wod-public')).toBeNull();
      expect(component.withPublication(request).isPublic).toBe(true);
    });

    it('should not offer competition on a public WOD the user cannot unpublish', async () => {
      wodService.getWod.mockReturnValue(of({...existingWod, isPublic: true}));
      await setup('8');
      expect(component.canBeCompetition()).toBe(false);
      expect(component.withPublication(request)).toMatchObject({isPublic: true, competition: false});
    });

    it('should explain that a WOD with scores is locked (409)', async () => {
      await setup('8');
      wodService.updateWod.mockReturnValue(throwError(() => ({status: 409, error: {detail: 'Locked'}})));
      component.save(request);
      expect(notifications.showError).toHaveBeenCalledWith('Locked');
    });

    it('should leave the page when Aldebaran refuses modification or the WOD is locked', async () => {
      wodService.getWod.mockReturnValue(of({...existingWod, capabilities: {canModify: true, locked: true, canJudge: false, canPublish: false}}));
      await setup('8');
      expect(notifications.showError).toHaveBeenCalledWith('WOD.MESSAGES.LOCKED');
      expect(router.navigate).toHaveBeenCalledWith(['/wods', 8]);
    });

    it('should go back to the list when the WOD cannot be loaded', async () => {
      wodService.getWod.mockReturnValue(throwError(() => ({status: 404, error: {}})));
      await setup('8');
      expect(router.navigate).toHaveBeenCalledWith(['/wods']);
    });
  });
});
