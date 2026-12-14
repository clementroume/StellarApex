import {ComponentFixture, TestBed} from '@angular/core/testing';
import {provideTranslateService} from '@ngx-translate/core';
import {of} from 'rxjs';
import {beforeEach, describe, expect, it, vi} from 'vitest';
import {PlansCardComponent} from './plans-card.component';
import {PlanService} from '../../../api/rigel/services/plan.service';
import {ScheduleService} from '../../../api/rigel/services/schedule.service';
import {NotificationService} from '../../../core/services/notification.service';
import {PlanResponse} from '../../../api/rigel/models/planning.model';

describe('PlansCardComponent', () => {
  let fixture: ComponentFixture<PlansCardComponent>;
  const plan: PlanResponse = {id: 5, gymId: 4, name: '3 / semaine', kind: 'WEEKLY', maxBookings: 3, trackIds: [], sortOrder: 0,
    archived: false, capabilities: {canModify: true}};
  const planService = {
    getPlans: vi.fn().mockReturnValue(of([plan])),
    createPlan: vi.fn().mockReturnValue(of(plan)),
    updatePlan: vi.fn().mockReturnValue(of(plan)),
    deletePlan: vi.fn().mockReturnValue(of(undefined))
  };
  const scheduleService = {getTracks: vi.fn().mockReturnValue(of([{id: 8, name: 'Haltéro'}]))};
  const notifications = {showSuccess: vi.fn(), showError: vi.fn()};

  beforeEach(async () => {
    vi.clearAllMocks();
    await TestBed.configureTestingModule({
      imports: [PlansCardComponent],
      providers: [provideTranslateService(),
        {provide: PlanService, useValue: planService},
        {provide: ScheduleService, useValue: scheduleService},
        {provide: NotificationService, useValue: notifications}]
    }).compileComponents();
    fixture = TestBed.createComponent(PlansCardComponent);
    fixture.componentRef.setInput('gymId', 4);
    fixture.detectChanges();
  });

  const el = () => fixture.nativeElement as HTMLElement;

  it('lists the plans of the box with their limit', () => {
    expect(planService.getPlans).toHaveBeenCalledWith(4, expect.anything());
    expect(el().querySelectorAll('[data-slot="plan"]').length).toBe(1);
    expect(el().textContent).toContain('3 / semaine');
  });

  it('creates a pack limited to a track', () => {
    (el().querySelector('[data-slot="new-plan"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    const component = fixture.componentInstance;
    component.form.patchValue({name: 'Carte 10', kind: 'PACK', maxBookings: 10});
    const trackButton = Array.from(el().querySelectorAll('button')).find(b => b.textContent?.includes('Haltéro'))!;
    trackButton.click();
    fixture.detectChanges();
    (el().querySelector('[data-slot="plan-form"]') as HTMLFormElement).dispatchEvent(new Event('submit'));
    expect(planService.createPlan).toHaveBeenCalledWith(4,
      {name: 'Carte 10', kind: 'PACK', maxBookings: 10, trackIds: [8], sortOrder: 1});
    expect(notifications.showSuccess).toHaveBeenCalledWith('PLANNING.PLANS.SAVED');
  });

  it('sends no limit for an unlimited plan', () => {
    const component = fixture.componentInstance;
    (el().querySelector('[data-slot="new-plan"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    component.form.patchValue({name: 'Illimité', kind: 'UNLIMITED'});
    (el().querySelector('[data-slot="plan-form"]') as HTMLFormElement).dispatchEvent(new Event('submit'));
    expect(planService.createPlan).toHaveBeenCalledWith(4, expect.objectContaining({kind: 'UNLIMITED', maxBookings: null}));
  });
});
