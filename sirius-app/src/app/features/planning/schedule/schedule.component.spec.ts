import {ComponentFixture, TestBed} from '@angular/core/testing';
import {signal} from '@angular/core';
import {provideRouter} from '@angular/router';
import {provideTranslateService} from '@ngx-translate/core';
import {provideIcons} from '@ng-icons/core';
import {EMPTY, of, throwError} from 'rxjs';
import {beforeEach, describe, expect, it, vi} from 'vitest';
import {ScheduleComponent} from './schedule.component';
import {APP_ICONS} from '../../../app.config';
import {SlotService} from '../../../api/rigel/services/slot.service';
import {AttendanceService} from '../../../api/rigel/services/attendance.service';
import {UserService} from '../../../api/antares/services/user.service';
import {AccessService} from '../../../core/services/access.service';
import {DisplayGymService} from '../../../core/services/display-gym.service';
import {NotificationService} from '../../../core/services/notification.service';
import {MembershipSummary} from '../../../api/antares/models/membership.model';
import {addDays, localDate, mondayOf} from '../../sessions/session.utils';
import {box, slot} from '../planning.testing';

describe('ScheduleComponent', () => {
  let fixture: ComponentFixture<ScheduleComponent>;
  const today = localDate();
  const slotService = {
    getSlots: vi.fn().mockName('SlotService.getSlots'),
    getMyBookings: vi.fn().mockName('SlotService.getMyBookings'),
    book: vi.fn().mockName('SlotService.book'),
    cancelBooking: vi.fn().mockName('SlotService.cancelBooking'),
    joinWaitlist: vi.fn().mockName('SlotService.joinWaitlist'),
    leaveWaitlist: vi.fn().mockName('SlotService.leaveWaitlist'),
    getMissed: vi.fn().mockName('SlotService.getMissed'),
    notifyRefresh: vi.fn().mockName('SlotService.notifyRefresh'),
    refreshNeeded$: EMPTY
  };
  const notifications = {showSuccess: vi.fn(), showError: vi.fn()};
  const attendance = {getMySummary: vi.fn().mockName('AttendanceService.getMySummary')};
  const staffGyms = signal<MembershipSummary[]>([]);
  const memberships = signal<MembershipSummary[]>([]);

  const init = () => {
    fixture = TestBed.createComponent(ScheduleComponent);
    fixture.detectChanges();
  };
  const text = (): string => fixture.nativeElement.textContent;

  beforeEach(async () => {
    vi.clearAllMocks();
    memberships.set([box(), box({gymId: 5, gymName: 'Zeus', gymProgramming: true})]);
    slotService.getSlots.mockReturnValue(of([
      slot({id: 1, date: today, caps: {canBook: true}}),
      slot({id: 2, date: today, startTime: '18:00:00', startsAt: `${today}T17:00:00Z`,
        myBooking: {userId: 3, status: 'BOOKED', source: 'ATHLETE', presumedPresent: false, lateCancel: false, excused: false, leftWaitlist: false}, caps: {canCancelBooking: true}}),
      slot({id: 3, date: today, startTime: '19:00:00', startsAt: `${today}T18:00:00Z`, booked: 14, capacity: 14}),
      slot({id: 4, date: today, startTime: '20:00:00', startsAt: `${today}T19:00:00Z`, status: 'CANCELLED', note: 'Coach malade'}),
      slot({id: 5, date: addDays(today, 1)})
    ]));
    slotService.getMyBookings.mockReturnValue(of([]));
    slotService.book.mockReturnValue(of({}));
    slotService.cancelBooking.mockReturnValue(of({}));
    slotService.joinWaitlist.mockReturnValue(of({}));
    slotService.leaveWaitlist.mockReturnValue(of({}));
    slotService.getMissed.mockReturnValue(of([]));
    attendance.getMySummary.mockReturnValue(of([]));
    staffGyms.set([]);
    await TestBed.configureTestingModule({
      imports: [ScheduleComponent],
      providers: [provideRouter([]), provideTranslateService(), provideIcons(APP_ICONS),
        {provide: SlotService, useValue: slotService},
        {provide: AttendanceService, useValue: attendance},
        {provide: UserService, useValue: {getDisplayNames: vi.fn().mockReturnValue(of([{id: 8, displayName: 'Léa C.'}]))}},
        {provide: NotificationService, useValue: notifications},
        {provide: DisplayGymService, useValue: {gymId: signal(null)}},
        {
          provide: AccessService, useValue: {
            memberships, userId: signal(3),
            gymsWithPermission: () => [],
            staffGyms: () => staffGyms(),
            hasGymPermission: () => false
          }
        }]
    }).compileComponents();
  });

  it("loads the week of the physical box and shows today's classes with their state", () => {
    init();
    const monday = mondayOf(today);
    expect(slotService.getSlots).toHaveBeenCalledWith(4, monday, addDays(monday, 6), expect.anything());
    expect(fixture.nativeElement.querySelectorAll('[data-slot="class"]').length).toBe(4);
    expect(text()).toContain('Léa C.');
    expect(text()).toContain('PLANNING.ACTIONS.BOOK');
    expect(text()).toContain('PLANNING.BOOKED');
    expect(text()).toContain('PLANNING.FULL');
    expect(text()).toContain('Coach malade');
    // A program is no box: no picker, no planning management
    expect(text()).not.toContain('PLANNING.MANAGE.TITLE');
  });

  it('books a class and cancels its own booking, then reloads', () => {
    init();
    const buttons = Array.from(fixture.nativeElement.querySelectorAll('[data-slot="class"] button')) as HTMLButtonElement[];
    buttons.find(b => b.textContent?.includes('PLANNING.ACTIONS.BOOK'))!.click();
    expect(slotService.book).toHaveBeenCalledWith(1);
    expect(notifications.showSuccess).toHaveBeenCalledWith('PLANNING.MESSAGES.BOOKED');
    expect(slotService.notifyRefresh).toHaveBeenCalled();
    buttons.find(b => b.textContent?.includes('PLANNING.ACTIONS.CANCEL_BOOKING'))!.click();
    expect(slotService.cancelBooking).toHaveBeenCalledWith(2, 3);
  });

  it("shows Rigel's refusal of a booking", () => {
    slotService.book.mockReturnValue(throwError(() => ({error: {detail: 'Ce cours est complet.', code: 'CLASS_FULL'}})));
    init();
    (fixture.nativeElement.querySelector('[data-slot="class"] button') as HTMLButtonElement).click();
    expect(notifications.showError).toHaveBeenCalledWith('Ce cours est complet.');
  });

  it('lists upcoming bookings and past attendance, leaving out own cancellations', () => {
    slotService.getMyBookings.mockReturnValue(of([
      slot({id: 6, myBooking: {userId: 3, status: 'BOOKED', source: 'ATHLETE', presumedPresent: false, lateCancel: false, excused: false, leftWaitlist: false}, caps: {canCancelBooking: true}}),
      slot({id: 7, started: true, myBooking: {userId: 3, status: 'BOOKED', source: 'ATHLETE', attendance: 'ABSENT', presumedPresent: false, lateCancel: false, excused: false, leftWaitlist: false}}),
      slot({id: 8, myBooking: {userId: 3, status: 'CANCELLED', cancelReason: 'ATHLETE', source: 'ATHLETE', presumedPresent: false, lateCancel: false, excused: false, leftWaitlist: false}})
    ]));
    init();
    (fixture.nativeElement.querySelector('[data-slot="tab-mine"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(slotService.getMyBookings).toHaveBeenCalledWith(addDays(today, -14), addDays(today, 16), expect.anything());
    expect(fixture.nativeElement.querySelectorAll('[data-slot="upcoming"] li').length).toBe(1);
    expect(fixture.nativeElement.querySelector('[data-slot="past"]').textContent).toContain('PLANNING.ATTENDANCE.ABSENT');
  });

  it('offers the recurring week to MANAGE_SCHEDULE staff', async () => {
    TestBed.overrideProvider(AccessService, {useValue: {
      memberships, userId: signal(3), gymsWithPermission: () => [], staffGyms: () => [], hasGymPermission: () => true
    }});
    init();
    expect(text()).toContain('PLANNING.MANAGE.TITLE');
  });

  it('joins the waitlist of a full class and leaves it (D292)', () => {
    slotService.getSlots.mockReturnValue(of([
      slot({id: 1, date: today, booked: 14, waitlisted: 2, bookingRefusal: 'CLASS_FULL', caps: {canJoinWaitlist: true}}),
      slot({id: 2, date: today, startTime: '18:00:00', startsAt: `${today}T17:00:00Z`, booked: 14, waitlisted: 1,
        myBooking: {userId: 3, status: 'WAITLISTED', source: 'ATHLETE', presumedPresent: false, waitlistPosition: 1,
          lateCancel: false, excused: false, leftWaitlist: false}, caps: {canLeaveWaitlist: true}})
    ]));
    init();
    expect(text()).toContain('PLANNING.WAITING');
    expect(text()).toContain('PLANNING.WAITLIST.POSITION');
    (fixture.nativeElement.querySelector('[data-slot="join-waitlist"]') as HTMLButtonElement).click();
    expect(slotService.joinWaitlist).toHaveBeenCalledWith(1);
    expect(notifications.showSuccess).toHaveBeenCalledWith('PLANNING.MESSAGES.WAITLIST_JOINED');
    const leave = (Array.from(fixture.nativeElement.querySelectorAll('button')) as HTMLButtonElement[])
      .find(b => b.textContent?.includes('PLANNING.ACTIONS.LEAVE_WAITLIST'))!;
    leave.click();
    expect(slotService.leaveWaitlist).toHaveBeenCalledWith(2, 3);
  });

  it('offers the waitlist on a place freed for it, and tells a waitlist entry removed by the box (D311, D312)', () => {
    slotService.getSlots.mockReturnValue(of([
      slot({id: 1, date: today, booked: 13, waitlisted: 1, bookingRefusal: 'WAITLIST_PRIORITY', caps: {canJoinWaitlist: true}})
    ]));
    slotService.getMyBookings.mockReturnValue(of([
      slot({id: 6, myBooking: {userId: 3, status: 'CANCELLED', cancelReason: 'STAFF', source: 'ATHLETE', presumedPresent: false,
        lateCancel: false, excused: false, leftWaitlist: true}}),
      slot({id: 7, myBooking: {userId: 3, status: 'CANCELLED', cancelReason: 'STAFF', source: 'ATHLETE', presumedPresent: false,
        lateCancel: false, excused: false, leftWaitlist: false}})
    ]));
    init();
    expect(text()).toContain('PLANNING.WAITLIST.PRIORITY');
    expect(fixture.nativeElement.querySelector('[data-slot="join-waitlist"]')).not.toBeNull();
    (fixture.nativeElement.querySelector('[data-slot="tab-mine"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    const rows = fixture.nativeElement.querySelectorAll('[data-slot="upcoming"] li');
    expect(rows.length).toBe(2);
    expect(rows[0].textContent).toContain('PLANNING.WAITLIST.REMOVED_BY_BOX');
    expect(rows[0].textContent).not.toContain('PLANNING.CANCELLED_BY_BOX');
    expect(rows[1].textContent).toContain('PLANNING.CANCELLED_BY_BOX');
  });

  it('asks before a late cancellation (D291)', () => {
    slotService.getSlots.mockReturnValue(of([
      slot({id: 2, date: today, myBooking: {userId: 3, status: 'BOOKED', source: 'ATHLETE', presumedPresent: false,
        lateCancel: false, excused: false, leftWaitlist: false}, caps: {canCancelBooking: true, cancelIsLate: true}})
    ]));
    init();
    const cancel = (Array.from(fixture.nativeElement.querySelectorAll('[data-slot="class"] button')) as HTMLButtonElement[])
      .find(b => b.textContent?.includes('PLANNING.ACTIONS.CANCEL_BOOKING'))!;
    cancel.click();
    fixture.detectChanges();
    expect(slotService.cancelBooking).not.toHaveBeenCalled();
    (fixture.componentInstance as unknown as {confirmLateCancel(): void}).confirmLateCancel();
    expect(slotService.cancelBooking).toHaveBeenCalledWith(2, 3);
  });

  it("compares the opening of bookings with the instant Rigel computed, not the device's day (D301)", () => {
    const tomorrow = addDays(today, 1);
    slotService.getSlots.mockReturnValue(of([
      slot({id: 1, date: today, bookingOpensOn: tomorrow, bookingOpensAt: new Date(Date.now() - 60_000).toISOString()}),
      slot({id: 2, date: today, startTime: '18:00:00', startsAt: `${today}T17:00:00Z`, bookingOpensOn: tomorrow,
        bookingOpensAt: new Date(Date.now() + 3_600_000).toISOString()})
    ]));
    init();
    expect(fixture.nativeElement.querySelectorAll('[data-slot="class"]')[0].textContent).not.toContain('PLANNING.OPENS_ON');
    expect(fixture.nativeElement.querySelectorAll('[data-slot="class"]')[1].textContent).toContain('PLANNING.OPENS_ON');
  });

  it('shows the missed classes and a blocking under the bookings (D293)', () => {
    slotService.getMissed.mockReturnValue(of([{gymId: 4, noShowLimit: 2, noShowPeriodDays: 30, counted: 2,
      blockedUntil: addDays(today, 5), missed: [
        {slotId: 7, date: today, startTime: '07:00:00', trackName: 'WOD', kind: 'ABSENT', excused: false, leftWaitlist: false},
        {slotId: 8, date: today, startTime: '12:00:00', trackName: 'WOD', kind: 'LATE_CANCEL', excused: true}]}]));
    init();
    (fixture.nativeElement.querySelector('[data-slot="tab-mine"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    const missed = fixture.nativeElement.querySelector('[data-slot="missed"]').textContent;
    expect(missed).toContain('PLANNING.MISSED.BLOCKED');
    expect(missed).toContain('PLANNING.MISSED.ABSENT');
    expect(missed).toContain('PLANNING.MISSED.EXCUSED');
  });

  it('opens the attendance to the staff only (D298)', () => {
    init();
    expect(fixture.nativeElement.querySelector('[data-slot="stats-link"]')).toBeNull();
    staffGyms.set([box({gymRole: 'COACH'})]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-slot="stats-link"]')).not.toBeNull();
  });

  it("shows the athlete's attendance weeks in My bookings (D299)", () => {
    attendance.getMySummary.mockReturnValue(of([
      {gymId: 4, weeks: [{monday: mondayOf(today), booked: 3, present: 2, absent: 1, lateCancels: 0}]},
      {gymId: 5, weeks: [{monday: mondayOf(today), booked: 0, present: 0, absent: 0, lateCancels: 0}]}
    ]));
    init();
    (fixture.nativeElement.querySelector('[data-slot="tab-mine"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    const sections = fixture.nativeElement.querySelectorAll('[data-slot="my-attendance"]');
    expect(sections.length).toBe(1);
    expect(sections[0].textContent).toContain('PLANNING.SUMMARY.TOTAL');
  });
});
