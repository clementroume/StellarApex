import {ComponentFixture, TestBed} from '@angular/core/testing';
import {signal} from '@angular/core';
import {provideRouter} from '@angular/router';
import {provideTranslateService} from '@ngx-translate/core';
import {provideIcons} from '@ng-icons/core';
import {of} from 'rxjs';
import {beforeEach, describe, expect, it, vi} from 'vitest';
import {ScheduleManageComponent} from './schedule-manage.component';
import {APP_ICONS} from '../../../app.config';
import {ScheduleService} from '../../../api/rigel/services/schedule.service';
import {SlotService} from '../../../api/rigel/services/slot.service';
import {GymService} from '../../../api/antares/services/gym.service';
import {AccessService} from '../../../core/services/access.service';
import {DisplayGymService} from '../../../core/services/display-gym.service';
import {NotificationService} from '../../../core/services/notification.service';
import {RecurringSlotResponse} from '../../../api/rigel/models/planning.model';
import {addDays, localDate} from '../../sessions/session.utils';
import {box, track} from '../planning.testing';

describe('ScheduleManageComponent', () => {
  let fixture: ComponentFixture<ScheduleManageComponent>;
  const tomorrow = addDays(localDate(), 1);
  const scheduleService = {
    getTracks: vi.fn().mockName('ScheduleService.getTracks'),
    getRecurringSlots: vi.fn().mockName('ScheduleService.getRecurringSlots'),
    getSettings: vi.fn().mockName('ScheduleService.getSettings'),
    createTrack: vi.fn().mockName('ScheduleService.createTrack'),
    createRecurringSlot: vi.fn().mockName('ScheduleService.createRecurringSlot'),
    updateRecurringSlot: vi.fn().mockName('ScheduleService.updateRecurringSlot'),
    updateSettings: vi.fn().mockName('ScheduleService.updateSettings')
  };
  const slotService = {createSlot: vi.fn().mockName('SlotService.createSlot'), notifyRefresh: vi.fn()};
  const recurring = (over: Partial<RecurringSlotResponse> = {}): RecurringSlotResponse => ({
    id: 20, gymId: 4, trackId: 1, dayOfWeek: 1, startTime: '07:00:00', durationMinutes: 60, capacity: 14, coachId: 8,
    validFrom: '2026-11-01', validUntil: null, capabilities: {canModify: true}, ...over
  });

  const init = () => {
    fixture = TestBed.createComponent(ScheduleManageComponent);
    fixture.detectChanges();
  };
  const el = (slot: string) => fixture.nativeElement.querySelector(`[data-slot="${slot}"]`);
  const set = (input: HTMLInputElement | HTMLSelectElement, value: string) => {
    input.value = value;
    input.dispatchEvent(new Event(input instanceof HTMLSelectElement ? 'change' : 'input'));
  };

  beforeEach(async () => {
    vi.clearAllMocks();
    scheduleService.getTracks.mockReturnValue(of([track({capabilities: {canModify: true}})]));
    scheduleService.getRecurringSlots.mockReturnValue(of([recurring(), recurring({id: 21, dayOfWeek: 2, startTime: '19:00:00'})]));
    scheduleService.getSettings.mockReturnValue(of({gymId: 4, bookingWindowDays: 7, timeZone: 'Europe/Paris', capabilities: {canModify: true}}));
    for (const m of [scheduleService.createTrack, scheduleService.createRecurringSlot, scheduleService.updateRecurringSlot,
      scheduleService.updateSettings, slotService.createSlot]) {
      m.mockReturnValue(of({}));
    }
    await TestBed.configureTestingModule({
      imports: [ScheduleManageComponent],
      providers: [provideRouter([]), provideTranslateService(), provideIcons(APP_ICONS),
        {provide: ScheduleService, useValue: scheduleService},
        {provide: SlotService, useValue: slotService},
        {provide: GymService, useValue: {getAthletes: vi.fn().mockReturnValue(of([
          {id: 8, displayName: 'Léa C.', role: 'COACH'}, {id: 11, displayName: 'Anne L.', role: 'ATHLETE'}]))}},
        {provide: NotificationService, useValue: {showSuccess: vi.fn(), showError: vi.fn()}},
        {provide: DisplayGymService, useValue: {gymId: signal(null)}},
        {provide: AccessService, useValue: {gymsWithPermission: () => [box({gymRole: 'OWNER'})]}}]
    }).compileComponents();
  });

  it('loads the tracks, the recurring week and the booking window of the managed box', () => {
    init();
    expect(scheduleService.getTracks).toHaveBeenCalledWith(4, expect.anything());
    expect(fixture.nativeElement.querySelectorAll('[data-slot="recurring"]').length).toBe(2);
    expect(fixture.nativeElement.textContent).toContain('Léa C.');
    expect((fixture.nativeElement.querySelector('input[formcontrolname="bookingWindowDays"]') as HTMLInputElement).value).toBe('7');
  });

  it('creates a track', () => {
    init();
    (el('new-track') as HTMLButtonElement).click();
    fixture.detectChanges();
    set(el('track-name'), ' Haltéro ');
    (el('track-form').querySelector('button[type="submit"]') as HTMLButtonElement).click();
    expect(scheduleService.createTrack).toHaveBeenCalledWith(4,
      {name: 'Haltéro', sessionType: 'WOD', discipline: 'CROSSFIT', color: 'BLUE', sortOrder: 1});
  });

  it('changes a class of the recurring week from tomorrow by default', () => {
    init();
    (fixture.nativeElement.querySelector('[data-slot="recurring"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    set(el('slot-start'), '07:30');
    const coach = el('slot-form').querySelectorAll('select')[2] as HTMLSelectElement;
    expect(Array.from(coach.options).map(o => o.textContent?.trim())).toEqual(['PLANNING.NO_COACH', 'Léa C.']);
    (el('slot-save') as HTMLButtonElement).click();
    expect(scheduleService.updateRecurringSlot).toHaveBeenCalledWith(20,
      {trackId: 1, startTime: '07:30', durationMinutes: 60, capacity: 14, coachId: 8, dayOfWeek: 1}, tomorrow);
  });

  it('adds a one-off class on a date', () => {
    init();
    (el('one-off') as HTMLButtonElement).click();
    fixture.detectChanges();
    set(el('slot-start'), '10:00');
    (el('slot-save') as HTMLButtonElement).click();
    expect(slotService.createSlot).toHaveBeenCalledWith(4,
      {trackId: 1, startTime: '10:00', durationMinutes: 60, capacity: 12, coachId: null, date: tomorrow});
    expect(slotService.notifyRefresh).toHaveBeenCalled();
  });
});
