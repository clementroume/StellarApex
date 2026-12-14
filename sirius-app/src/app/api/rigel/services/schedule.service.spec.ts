import {TestBed} from '@angular/core/testing';
import {provideHttpClient, withXhr} from '@angular/common/http';
import {HttpTestingController, provideHttpClientTesting} from '@angular/common/http/testing';
import {afterEach, beforeEach, describe, expect, it} from 'vitest';
import {ScheduleService} from './schedule.service';
import {environment} from '../../../../environments/environment';

describe('ScheduleService', () => {
  let service: ScheduleService;
  let http: HttpTestingController;
  const base = environment.planningUrl;

  beforeEach(() => {
    TestBed.configureTestingModule({providers: [provideHttpClient(withXhr()), provideHttpClientTesting()]});
    service = TestBed.inject(ScheduleService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('reads and writes the tracks of a box', () => {
    service.getTracks(7).subscribe();
    expect(http.expectOne(`${base}/gyms/7/tracks`).request.method).toBe('GET');
    service.createTrack(7, {name: 'WOD', sessionType: 'WOD', discipline: 'CROSSFIT', color: 'BLUE'}).subscribe();
    expect(http.expectOne(`${base}/gyms/7/tracks`).request.method).toBe('POST');
    service.archiveTrack(4).subscribe();
    expect(http.expectOne(`${base}/tracks/4`).request.method).toBe('DELETE');
  });

  it('changes and removes a class of the recurring week from a day', () => {
    const request = {trackId: 4, dayOfWeek: 1, startTime: '07:30', durationMinutes: 60, capacity: 14};
    service.updateRecurringSlot(5, request, '2026-12-21').subscribe();
    const put = http.expectOne(r => r.url === `${base}/recurring-slots/5`);
    expect(put.request.method).toBe('PUT');
    expect(put.request.params.get('from')).toBe('2026-12-21');
    put.flush({});
    service.deleteRecurringSlot(5, '2026-12-21').subscribe();
    const del = http.expectOne(r => r.url === `${base}/recurring-slots/5`);
    expect(del.request.method).toBe('DELETE');
    expect(del.request.params.get('from')).toBe('2026-12-21');
    del.flush(null);
  });

  it('saves the booking window', () => {
    service.updateSettings(7, {bookingWindowDays: 10, cancellationDeadlineMinutes: 120}).subscribe();
    const req = http.expectOne(`${base}/gyms/7/settings`);
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({bookingWindowDays: 10, cancellationDeadlineMinutes: 120});
  });
});
