import {TestBed} from '@angular/core/testing';
import {provideHttpClient, withXhr} from '@angular/common/http';
import {HttpTestingController, provideHttpClientTesting} from '@angular/common/http/testing';
import {AttendanceService} from './attendance.service';
import {BYPASS_LOADER} from '../../../core/interceptors/loading.interceptor';

describe('AttendanceService', () => {
  let service: AttendanceService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({providers: [provideHttpClient(withXhr()), provideHttpClientTesting()]});
    service = TestBed.inject(AttendanceService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('asks the stats of a period without the global loader', () => {
    service.getStats(4, '2026-11-01', '2026-11-30').subscribe();
    const req = http.expectOne(r => r.url === '/rigel/gyms/4/stats');
    expect(req.request.params.get('from')).toBe('2026-11-01');
    expect(req.request.params.get('to')).toBe('2026-11-30');
    expect(req.request.context.get(BYPASS_LOADER)).toBe(true);
    req.flush({});
  });

  it('asks the members, a sheet and my summary', () => {
    service.getMembers(4, '2026-11-01', '2026-11-30').subscribe();
    http.expectOne(r => r.url === '/rigel/gyms/4/stats/members').flush([]);
    service.getMemberSheet(4, 9).subscribe();
    http.expectOne('/rigel/gyms/4/members/9/planning').flush({});
    service.getMySummary().subscribe();
    expect(http.expectOne(r => r.url === '/rigel/bookings/me/summary').request.params.get('weeks')).toBe('8');
  });
});
