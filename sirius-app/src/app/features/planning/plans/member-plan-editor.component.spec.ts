import {ComponentFixture, TestBed} from '@angular/core/testing';
import {provideTranslateService} from '@ngx-translate/core';
import {of} from 'rxjs';
import {beforeEach, describe, expect, it, vi} from 'vitest';
import {MemberPlanEditorComponent} from './member-plan-editor.component';
import {PlanService} from '../../../api/rigel/services/plan.service';
import {NotificationService} from '../../../core/services/notification.service';
import {MemberPlanResponse, PlanResponse} from '../../../api/rigel/models/planning.model';
import {localDate} from '../../sessions/session.utils';

describe('MemberPlanEditorComponent', () => {
  let fixture: ComponentFixture<MemberPlanEditorComponent>;
  const weekly: PlanResponse = {id: 5, gymId: 4, name: '3 / semaine', kind: 'WEEKLY', maxBookings: 3, trackIds: [], sortOrder: 0,
    archived: false, capabilities: {canModify: true}};
  const pack: PlanResponse = {...weekly, id: 6, name: 'Carte 10', kind: 'PACK', maxBookings: 10};
  const given: MemberPlanResponse = {id: 9, gymId: 4, userId: 42, plan: weekly, validFrom: '2026-01-01', validUntil: null,
    capabilities: {canModify: true}};
  const planService = {
    getMemberPlans: vi.fn().mockReturnValue(of([given])),
    give: vi.fn().mockReturnValue(of(given)),
    changeDays: vi.fn().mockReturnValue(of(given)),
    deleteMemberPlan: vi.fn().mockReturnValue(of(undefined))
  };
  const notifications = {showSuccess: vi.fn(), showError: vi.fn()};

  beforeEach(async () => {
    vi.clearAllMocks();
    await TestBed.configureTestingModule({
      imports: [MemberPlanEditorComponent],
      providers: [provideTranslateService(),
        {provide: PlanService, useValue: planService},
        {provide: NotificationService, useValue: notifications}]
    }).compileComponents();
    fixture = TestBed.createComponent(MemberPlanEditorComponent);
    fixture.componentRef.setInput('gymId', 4);
    fixture.componentRef.setInput('userId', 42);
    fixture.componentRef.setInput('plans', [weekly, pack]);
    fixture.detectChanges();
  });

  const el = () => fixture.nativeElement as HTMLElement;

  it('shows the member\'s plans and gives the first plan from today', () => {
    expect(planService.getMemberPlans).toHaveBeenCalledWith(4, 42);
    expect(el().querySelectorAll('[data-slot="member-plan"]').length).toBe(1);
    const changed = vi.fn();
    fixture.componentInstance.changed.subscribe(changed);
    (el().querySelector('[data-slot="give-plan"]') as HTMLFormElement).dispatchEvent(new Event('submit'));
    expect(planService.give).toHaveBeenCalledWith(4, 42, {planId: 5, validFrom: localDate(new Date()), validUntil: null});
    expect(changed).toHaveBeenCalled();
  });

  it('asks a pack for its last day', () => {
    fixture.componentInstance.form.controls.planId.setValue(6);
    fixture.detectChanges();
    const submit = el().querySelector('[data-slot="give-plan"] button[type="submit"]') as HTMLButtonElement;
    expect(submit.disabled).toBe(true);
    fixture.componentInstance.form.controls.validUntil.setValue('2027-06-30');
    fixture.detectChanges();
    expect(submit.disabled).toBe(false);
  });

  it('ends an open plan today', () => {
    const end = Array.from(el().querySelectorAll('button')).find(b => b.textContent?.includes('PLANNING.PLANS.END_TODAY'))!;
    end.click();
    expect(planService.changeDays).toHaveBeenCalledWith(9, {validFrom: '2026-01-01', validUntil: localDate(new Date())});
  });
});
