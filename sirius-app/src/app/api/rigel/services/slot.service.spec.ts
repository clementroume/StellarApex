import {TestBed} from '@angular/core/testing';
import {provideHttpClient, withXhr} from '@angular/common/http';
import {HttpTestingController, provideHttpClientTesting} from '@angular/common/http/testing';
import {afterEach, beforeEach, describe, expect, it} from 'vitest';
import {SlotService} from './slot.service';
import {environment} from '../../../../environments/environment';

describe('SlotService', () => {
  let service: SlotService;
  let http: HttpTestingController;
  const base = environment.planningUrl;

  beforeEach(() => {
    TestBed.configureTestingModule({providers: [provideHttpClient(withXhr()), provideHttpClientTesting()]});
    service = TestBed.inject(SlotService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lists the classes of a box over local days', () => {
    service.getSlots(7, '2026-12-14', '2026-12-20').subscribe();
    const req = http.expectOne(r => r.url === `${base}/gyms/7/slots`);
    expect(req.request.method).toBe('GET');
    expect(req.request.params.get('from')).toBe('2026-12-14');
    expect(req.request.params.get('to')).toBe('2026-12-20');
    req.flush([]);
  });

  it('books for oneself without a user id and for a member with one', () => {
    service.book(3).subscribe();
    const own = http.expectOne(`${base}/slots/3/bookings`);
    expect(own.request.method).toBe('POST');
    expect(own.request.body).toEqual({});
    own.flush({});
    service.book(3, 42).subscribe();
    const staff = http.expectOne(`${base}/slots/3/bookings`);
    expect(staff.request.body).toEqual({userId: 42});
    staff.flush({});
  });

  it('cancels a booking and marks attendance on the member', () => {
    service.cancelBooking(3, 42).subscribe();
    expect(http.expectOne(`${base}/slots/3/bookings/42`).request.method).toBe('DELETE');
    service.setAttendance(3, 42, 'ABSENT').subscribe();
    const req = http.expectOne(`${base}/slots/3/bookings/42/attendance`);
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({attendance: 'ABSENT'});
  });

  it('changes, cancels and links a class', () => {
    service.updateSlot(3, {capacity: 10}).subscribe();
    expect(http.expectOne(`${base}/slots/3`).request.method).toBe('PATCH');
    service.cancelSlot(3, 'Coach malade').subscribe();
    expect(http.expectOne(`${base}/slots/3/cancel`).request.body).toEqual({note: 'Coach malade'});
    service.linkSession(3, {sessionId: 9, automatic: false}).subscribe();
    expect(http.expectOne(`${base}/slots/3/session`).request.method).toBe('PUT');
  });

  it("lists the caller's bookings", () => {
    service.getMyBookings('2026-12-01', '2026-12-31').subscribe();
    const req = http.expectOne(r => r.url === `${base}/bookings/me`);
    expect(req.request.params.get('to')).toBe('2026-12-31');
    req.flush([]);
  });
});
