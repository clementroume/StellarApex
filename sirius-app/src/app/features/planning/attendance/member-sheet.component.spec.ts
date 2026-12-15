import {ComponentFixture, TestBed} from '@angular/core/testing';
import {provideRouter} from '@angular/router';
import {provideTranslateService} from '@ngx-translate/core';
import {provideIcons} from '@ng-icons/core';
import {of} from 'rxjs';
import {beforeEach, describe, expect, it, vi} from 'vitest';
import {MemberSheetComponent} from './member-sheet.component';
import {APP_ICONS} from '../../../app.config';
import {AttendanceService} from '../../../api/rigel/services/attendance.service';
import {PlanService} from '../../../api/rigel/services/plan.service';
import {UserService} from '../../../api/antares/services/user.service';
import {MemberClassResponse} from '../../../api/rigel/models/planning.model';
import {addDays, localDate} from '../../sessions/session.utils';

const row = (over: Partial<MemberClassResponse>): MemberClassResponse => ({
  slotId: 1, date: localDate(), startTime: '07:00:00', trackName: 'WOD', status: 'BOOKED', attendance: null,
  cancelReason: null, lateCancel: false, excused: false, started: true, leftWaitlist: false, ...over
});

describe('MemberSheetComponent', () => {
  let fixture: ComponentFixture<MemberSheetComponent>;
  const today = localDate();
  const attendance = {getMemberSheet: vi.fn().mockName('AttendanceService.getMemberSheet')};
  const plans = {getMemberPlans: vi.fn().mockName('PlanService.getMemberPlans')};

  const init = (gym: unknown = '4') => {
    fixture = TestBed.createComponent(MemberSheetComponent);
    fixture.componentRef.setInput('userId', '9');
    fixture.componentRef.setInput('gym', gym);
    fixture.detectChanges();
  };

  beforeEach(async () => {
    vi.clearAllMocks();
    attendance.getMemberSheet.mockReturnValue(of({
      userId: 9,
      classes: [
        row({slotId: 3, date: addDays(today, 2), started: false}),
        row({slotId: 2, attendance: 'ABSENT'}),
        row({slotId: 1, status: 'CANCELLED', lateCancel: true, started: false})
      ],
      missed: {gymId: 4, noShowLimit: 2, noShowPeriodDays: 30, counted: 2, blockedUntil: addDays(today, 3), missed: []}
    }));
    plans.getMemberPlans.mockReturnValue(of([
      {id: 1, gymId: 4, userId: 9, plan: {name: 'Illimité'}, validFrom: addDays(today, -10), validUntil: null,
        capabilities: {canModify: false}}
    ]));
    await TestBed.configureTestingModule({
      imports: [MemberSheetComponent],
      providers: [provideRouter([]), provideTranslateService(), provideIcons(APP_ICONS),
        {provide: AttendanceService, useValue: attendance},
        {provide: PlanService, useValue: plans},
        {provide: UserService, useValue: {getDisplayNames: vi.fn().mockReturnValue(of([{id: 9, displayName: 'Max D.'}]))}}]
    }).compileComponents();
  });

  it("reads the member's sheet in the box of the link", () => {
    init();
    expect(attendance.getMemberSheet).toHaveBeenCalledWith(4, 9);
    const text: string = fixture.nativeElement.textContent;
    expect(text).toContain('Max D.');
    expect(text).toContain('Illimité');
    expect(text).toContain('PLANNING.SHEET.BLOCKED');
    expect(fixture.nativeElement.querySelector('[data-slot="sheet-coming"]').textContent).toContain('PLANNING.BOOKED');
    const past = fixture.nativeElement.querySelector('[data-slot="sheet-past"]').textContent;
    expect(past).toContain('PLANNING.MISSED.ABSENT');
    expect(past).toContain('PLANNING.MISSED.LATE_CANCEL');
  });

  it('tells a waitlist entry left or removed apart from a cancelled place (D312)', () => {
    attendance.getMemberSheet.mockReturnValue(of({
      userId: 9,
      classes: [
        row({slotId: 4, date: addDays(today, 2), status: 'CANCELLED', cancelReason: 'STAFF', leftWaitlist: true, started: false}),
        row({slotId: 5, date: addDays(today, 3), status: 'CANCELLED', cancelReason: 'ATHLETE', leftWaitlist: true, started: false}),
        row({slotId: 6, date: addDays(today, 4), status: 'CANCELLED', cancelReason: 'STAFF', started: false}),
        row({slotId: 7, date: addDays(today, 5), status: 'CANCELLED', cancelReason: 'PROMOTED_ELSEWHERE', leftWaitlist: true, started: false})
      ],
      missed: {gymId: 4, noShowLimit: null, noShowPeriodDays: 30, counted: 0, blockedUntil: null, missed: []}
    }));
    init();
    const past: string = fixture.nativeElement.querySelector('[data-slot="sheet-past"]').textContent;
    expect(past).toContain('PLANNING.WAITLIST.REMOVED_BY_BOX');
    expect(past).toContain('PLANNING.WAITLIST.LEFT');
    expect(past).toContain('PLANNING.CANCELLED_BY_BOX');
    const states = Array.from(fixture.nativeElement.querySelectorAll('[data-slot="sheet-past"] li') as NodeListOf<HTMLElement>)
      .map(li => li.textContent ?? '');
    expect(states.filter(t => t.includes('PLANNING.WAITLIST.REMOVED_BY_BOX')).length).toBe(1);
    expect(states.filter(t => t.includes('PLANNING.WAITLIST.LEFT')).length).toBe(2);
  });

  it('says an error without a box', () => {
    init(null);
    expect(attendance.getMemberSheet).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('PLANNING.MESSAGES.LOAD_ERROR');
  });
});
