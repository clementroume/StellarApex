import {ComponentFixture, TestBed} from '@angular/core/testing';
import {signal} from '@angular/core';
import {provideRouter} from '@angular/router';
import {provideTranslateService} from '@ngx-translate/core';
import {provideIcons} from '@ng-icons/core';
import {of, throwError} from 'rxjs';
import {beforeEach, describe, expect, it, vi} from 'vitest';
import {AttendanceStatsComponent} from './attendance-stats.component';
import {APP_ICONS} from '../../../app.config';
import {AttendanceService} from '../../../api/rigel/services/attendance.service';
import {UserService} from '../../../api/antares/services/user.service';
import {AccessService} from '../../../core/services/access.service';
import {DisplayGymService} from '../../../core/services/display-gym.service';
import {AttendanceFigures, AttendanceStatsResponse} from '../../../api/rigel/models/planning.model';
import {addDays, localDate} from '../../sessions/session.utils';
import {box} from '../planning.testing';

const figures = (over: Partial<AttendanceFigures> = {}): AttendanceFigures => ({
  classes: 4, places: 40, booked: 20, present: 18, absent: 2, lateCancels: 1, unserved: 0, fillRate: 0.5,
  presenceRate: 0.9, ...over
});

describe('AttendanceStatsComponent', () => {
  let fixture: ComponentFixture<AttendanceStatsComponent>;
  const today = localDate();
  const service = {
    getStats: vi.fn().mockName('AttendanceService.getStats'),
    getMembers: vi.fn().mockName('AttendanceService.getMembers')
  };
  const stats = (over: Partial<AttendanceStatsResponse> = {}): AttendanceStatsResponse => ({
    from: addDays(today, -27), to: today, totals: figures({unserved: 3}),
    tracks: [{trackId: 1, trackName: 'WOD', color: 'BLUE', figures: figures()}],
    slotTimes: [
      {day: 'MONDAY', startTime: '07:00:00', trackId: 1, trackName: 'WOD', figures: figures({fillRate: 0.8})},
      {day: 'TUESDAY', startTime: '12:15:00', trackId: 1, trackName: 'WOD', figures: figures({fillRate: 0.2})}
    ],
    weeks: [{monday: addDays(today, -7), figures: figures()}], ...over
  });
  const text = (): string => fixture.nativeElement.textContent;

  beforeEach(async () => {
    vi.clearAllMocks();
    service.getStats.mockReturnValue(of(stats()));
    service.getMembers.mockReturnValue(of([
      {userId: 9, present: 0, absent: 0, lateCancels: 0, lastClass: null, planName: null},
      {userId: 8, present: 5, absent: 1, lateCancels: 0, lastClass: addDays(today, -3), planName: 'Carte 10'}
    ]));
    await TestBed.configureTestingModule({
      imports: [AttendanceStatsComponent],
      providers: [provideRouter([]), provideTranslateService(), provideIcons(APP_ICONS),
        {provide: AttendanceService, useValue: service},
        {provide: UserService, useValue: {getDisplayNames: vi.fn().mockReturnValue(of([{id: 8, displayName: 'Léa C.'}]))}},
        {provide: DisplayGymService, useValue: {gymId: signal(null)}},
        {provide: AccessService, useValue: {staffGyms: () => [box({gymRole: 'COACH'}), box({gymId: 6, gymName: 'Olympe', gymRole: 'COACH'})],
          memberships: signal([])}}]
    }).compileComponents();
    fixture = TestBed.createComponent(AttendanceStatsComponent);
    fixture.detectChanges();
  });

  it('loads the last 4 weeks, then 12 on demand', () => {
    expect(service.getStats).toHaveBeenCalledWith(4, addDays(today, -27), today);
    expect(service.getMembers).toHaveBeenCalledWith(4, addDays(today, -27), today);
    const buttons = fixture.nativeElement.querySelectorAll('[aria-pressed]');
    (buttons[1] as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(service.getStats).toHaveBeenLastCalledWith(4, addDays(today, -83), today);
  });

  it('shows totals, the least filled class time first and the members', () => {
    expect(fixture.nativeElement.querySelector('[data-slot="totals"]').textContent).toContain('50 %');
    expect(fixture.nativeElement.querySelector('[data-slot="unserved"]')).not.toBeNull();
    const times = fixture.nativeElement.querySelectorAll('[data-slot="slot-times"] li');
    expect(times[0].textContent).toContain('20 %');
    const members = fixture.nativeElement.querySelectorAll('[data-slot="members"] li');
    expect(members[0].textContent).toContain('PLANNING.STATS.NEVER');
    expect(members[1].textContent).toContain('Léa C.');
    expect(members[1].textContent).toContain('Carte 10');
    expect(members[1].textContent).toContain('PLANNING.STATS.DAYS_AWAY');
  });

  it('says when no class was held, and when loading failed', () => {
    service.getStats.mockReturnValue(of(stats({totals: figures({classes: 0})})));
    (fixture.nativeElement.querySelectorAll('[aria-pressed]')[1] as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(text()).toContain('PLANNING.STATS.EMPTY');
    service.getStats.mockReturnValue(throwError(() => new Error('down')));
    (fixture.nativeElement.querySelectorAll('[aria-pressed]')[0] as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(text()).toContain('PLANNING.MESSAGES.LOAD_ERROR');
  });

  it('shows the box of the link back from a sheet', () => {
    fixture.componentRef.setInput('gym', '6');
    fixture.detectChanges();
    expect(service.getStats).toHaveBeenLastCalledWith(6, addDays(today, -27), today);
  });
});
