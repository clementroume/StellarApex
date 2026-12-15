import {ComponentFixture, TestBed} from '@angular/core/testing';
import {signal} from '@angular/core';
import {provideRouter} from '@angular/router';
import {provideTranslateService} from '@ngx-translate/core';
import {provideIcons} from '@ng-icons/core';
import {EMPTY, of} from 'rxjs';
import {beforeEach, describe, expect, it, vi} from 'vitest';
import {SlotDetailComponent} from './slot-detail.component';
import {APP_ICONS} from '../../../app.config';
import {SlotService} from '../../../api/rigel/services/slot.service';
import {SlotDetailResponse} from '../../../api/rigel/models/planning.model';
import {UserService} from '../../../api/antares/services/user.service';
import {GymService} from '../../../api/antares/services/gym.service';
import {SessionService} from '../../../api/aldebaran/services/session.service';
import {AccessService} from '../../../core/services/access.service';
import {NotificationService} from '../../../core/services/notification.service';
import {slot} from '../planning.testing';

describe('SlotDetailComponent', () => {
  let fixture: ComponentFixture<SlotDetailComponent>;
  const slotService = {
    getSlot: vi.fn().mockName('SlotService.getSlot'),
    book: vi.fn().mockName('SlotService.book'),
    cancelBooking: vi.fn().mockName('SlotService.cancelBooking'),
    setAttendance: vi.fn().mockName('SlotService.setAttendance'),
    updateSlot: vi.fn().mockName('SlotService.updateSlot'),
    cancelSlot: vi.fn().mockName('SlotService.cancelSlot'),
    linkSession: vi.fn().mockName('SlotService.linkSession'),
    deleteSlot: vi.fn().mockName('SlotService.deleteSlot'),
    joinWaitlist: vi.fn().mockName('SlotService.joinWaitlist'),
    leaveWaitlist: vi.fn().mockName('SlotService.leaveWaitlist'),
    excuse: vi.fn().mockName('SlotService.excuse'),
    notifyRefresh: vi.fn(),
    refreshNeeded$: EMPTY
  };
  const gymService = {getAthletes: vi.fn().mockName('GymService.getAthletes')};
  const sessionService = {getSessions: vi.fn().mockName('SessionService.getSessions')};

  // Rigel leaves `bookings` out for a member who is not staff
  const member: SlotDetailResponse = {
    slot: slot({caps: {canBook: true}})
  };
  const staff: SlotDetailResponse = {
    slot: slot({started: true, booked: 2, sessionId: 30, sessionTitle: 'Fran day', caps: {canTakeAttendance: true, canManage: true, canLink: true}}),
    bookings: [
      {userId: 11, status: 'BOOKED', source: 'ATHLETE', presumedPresent: true, lateCancel: false, excused: false, leftWaitlist: false},
      {userId: 12, status: 'BOOKED', source: 'WALK_IN', attendance: 'ABSENT', presumedPresent: false, lateCancel: false, excused: false, leftWaitlist: false},
      {userId: 13, status: 'CANCELLED', cancelReason: 'ATHLETE', source: 'ATHLETE', presumedPresent: false, lateCancel: false, excused: false, leftWaitlist: false}
    ]
  };

  const init = (detail: SlotDetailResponse) => {
    slotService.getSlot.mockReturnValue(of(detail));
    fixture = TestBed.createComponent(SlotDetailComponent);
    fixture.componentRef.setInput('id', '10');
    fixture.detectChanges();
  };
  const text = (): string => fixture.nativeElement.textContent;
  const button = (label: string) => (Array.from(fixture.nativeElement.querySelectorAll('button')) as HTMLButtonElement[])
    .find(b => b.textContent?.includes(label))!;

  beforeEach(async () => {
    vi.clearAllMocks();
    gymService.getAthletes.mockReturnValue(of([
      {id: 8, displayName: 'Léa C.', role: 'COACH'}, {id: 11, displayName: 'Anne L.', role: 'ATHLETE'},
      {id: 12, displayName: 'Paul D.', role: 'ATHLETE'}, {id: 14, displayName: 'Zoé M.', role: 'ATHLETE'}
    ]));
    sessionService.getSessions.mockReturnValue(of({content: []}));
    await TestBed.configureTestingModule({
      imports: [SlotDetailComponent],
      providers: [provideRouter([]), provideTranslateService(), provideIcons(APP_ICONS),
        {provide: SlotService, useValue: slotService},
        {provide: GymService, useValue: gymService},
        {provide: SessionService, useValue: sessionService},
        {provide: UserService, useValue: {getDisplayNames: vi.fn().mockReturnValue(of([{id: 8, displayName: 'Léa C.'}]))}},
        {provide: NotificationService, useValue: {showSuccess: vi.fn(), showError: vi.fn()}},
        {provide: AccessService, useValue: {userId: signal(3)}}]
    }).compileComponents();
  });

  it('shows a member the class and lets them book, without the booked list', () => {
    slotService.book.mockReturnValue(of({...member, slot: slot({myBooking: {userId: 3, status: 'BOOKED', source: 'ATHLETE', presumedPresent: false, lateCancel: false, excused: false, leftWaitlist: false}})}));
    init(member);
    expect(slotService.getSlot).toHaveBeenCalledWith(10, expect.anything());
    expect(text()).toContain('Léa C.');
    expect(text()).not.toContain('PLANNING.BOOKED_LIST');
    expect(gymService.getAthletes).not.toHaveBeenCalled();
    (fixture.nativeElement.querySelector('[data-slot="book"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(slotService.book).toHaveBeenCalledWith(10);
    expect(text()).toContain('PLANNING.BOOKED');
  });

  it('lets staff take attendance of a started class, booked members only', () => {
    slotService.setAttendance.mockReturnValue(of(staff));
    init(staff);
    const rows = fixture.nativeElement.querySelectorAll('[data-slot="booking"]');
    expect(rows.length).toBe(2);
    expect(rows[0].textContent).toContain('Anne L.');
    expect(rows[0].textContent).toContain('PLANNING.PRESUMED');
    expect(rows[1].textContent).toContain('PLANNING.WALK_IN');
    const absent = rows[1].querySelector('[aria-pressed="true"]') as HTMLButtonElement;
    expect(absent.textContent).toContain('PLANNING.ATTENDANCE.ABSENT');
    (rows[0].querySelectorAll('button')[1] as HTMLButtonElement).click();
    expect(slotService.setAttendance).toHaveBeenCalledWith(10, 11, 'ABSENT');
    expect(fixture.nativeElement.querySelector('[data-slot="session-link"]').textContent).toContain('Fran day');
  });

  it('adds a member who is not booked yet', () => {
    slotService.book.mockReturnValue(of(staff));
    init(staff);
    (fixture.nativeElement.querySelector('[data-slot="add-member"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    const select = fixture.nativeElement.querySelector('[data-slot="add-form"] select') as HTMLSelectElement;
    const options = Array.from(select.options).map(o => o.textContent?.trim());
    expect(options).toContain('Zoé M.');
    expect(options).not.toContain('Anne L.');
    select.value = '14';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    (fixture.nativeElement.querySelector('[data-slot="add-form"] button[type="submit"]') as HTMLButtonElement).click();
    expect(slotService.book).toHaveBeenCalledWith(10, 14);
  });

  it('offers only staff as coach and keeps timing of a started class', () => {
    slotService.updateSlot.mockReturnValue(of(staff.slot));
    init(staff);
    button('GLOBAL.EDIT').click();
    fixture.detectChanges();
    const form = fixture.nativeElement.querySelector('[data-slot="edit-form"]') as HTMLFormElement;
    expect(form.querySelector('input[type="time"]')).toBeNull();
    const coachOptions = Array.from(form.querySelectorAll('option')).map(o => o.textContent?.trim());
    expect(coachOptions).toEqual(['PLANNING.NO_COACH', 'Léa C.']);
    (form.querySelector('button[type="submit"]') as HTMLButtonElement).click();
    expect(slotService.updateSlot).toHaveBeenCalledWith(10, {coachId: 8, removeCoach: false});
  });

  it('gives a class back to the automatic link', () => {
    slotService.linkSession.mockReturnValue(of(staff.slot));
    init(staff);
    expect(sessionService.getSessions).toHaveBeenCalledWith({scope: 'GYM', gymId: 4, from: '2026-12-14', to: '2026-12-14'},
      0, 50, expect.anything());
    button('PLANNING.ACTIONS.CHANGE').click();
    fixture.detectChanges();
    const select = fixture.nativeElement.querySelector('[data-slot="link-form"] select') as HTMLSelectElement;
    select.value = '';
    select.dispatchEvent(new Event('change'));
    (fixture.nativeElement.querySelector('[data-slot="link-form"] button[type="submit"]') as HTMLButtonElement).click();
    expect(slotService.linkSession).toHaveBeenCalledWith(10, {sessionId: null, automatic: true});
  });

  it('lets a member join the waitlist of a full class and shows the free cancellation time', () => {
    slotService.joinWaitlist.mockReturnValue(of(member));
    init({slot: slot({booked: 14, waitlisted: 1, startsAt: '2026-12-14T06:00:00Z', cancellationDeadline: '2026-12-14T04:00:00Z',
      caps: {canJoinWaitlist: true}}), bookings: []});
    expect(fixture.nativeElement.querySelector('[data-slot="deadline"]').textContent).toContain('PLANNING.FREE_UNTIL');
    (fixture.nativeElement.querySelector('[data-slot="join-waitlist"]') as HTMLButtonElement).click();
    expect(slotService.joinWaitlist).toHaveBeenCalledWith(10);
  });

  it('explains that a freed place goes to the waitlist first (D311)', () => {
    init({slot: slot({booked: 13, waitlisted: 1, bookingRefusal: 'WAITLIST_PRIORITY', caps: {canJoinWaitlist: true}}), bookings: []});
    const mine: string = fixture.nativeElement.querySelector('[data-slot="my-booking"]').textContent;
    expect(mine).toContain('PLANNING.WAITLIST.PRIORITY_HINT');
    expect(fixture.nativeElement.querySelector('[data-slot="join-waitlist"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[data-slot="book"]')).toBeNull();
  });

  it('shows staff the waitlist in order and lets them excuse an absence (D292, D293)', () => {
    slotService.excuse.mockReturnValue(of(staff));
    slotService.leaveWaitlist.mockReturnValue(of(staff));
    init({...staff, bookings: [...(staff.bookings ?? []),
      {userId: 14, status: 'WAITLISTED', source: 'ATHLETE', presumedPresent: false, waitlistPosition: 2, lateCancel: false, excused: false, leftWaitlist: false},
      {userId: 8, status: 'WAITLISTED', source: 'ATHLETE', presumedPresent: false, waitlistPosition: 1, lateCancel: false, excused: false, leftWaitlist: false}]});
    const waiting = fixture.nativeElement.querySelectorAll('[data-slot="waitlist"] li');
    expect(waiting.length).toBe(2);
    expect(waiting[0].textContent).toContain('Léa C.');
    (fixture.nativeElement.querySelector('[data-slot="excuse"]') as HTMLButtonElement).click();
    expect(slotService.excuse).toHaveBeenCalledWith(10, 12, true);
  });
});
