import {TestBed} from '@angular/core/testing';
import {provideHttpClient, withXhr} from '@angular/common/http';
import {HttpTestingController, provideHttpClientTesting} from '@angular/common/http/testing';
import {afterEach, beforeEach, describe, expect, it} from 'vitest';
import {PlanService} from './plan.service';
import {environment} from '../../../../environments/environment';

describe('PlanService', () => {
  let service: PlanService;
  let http: HttpTestingController;
  const base = environment.planningUrl;

  beforeEach(() => {
    TestBed.configureTestingModule({providers: [provideHttpClient(withXhr()), provideHttpClientTesting()]});
    service = TestBed.inject(PlanService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('reads and writes the plans of a box', () => {
    service.getPlans(7).subscribe();
    http.expectOne(`${base}/gyms/7/plans`).flush([]);
    const request = {name: '3 / semaine', kind: 'WEEKLY' as const, maxBookings: 3, trackIds: []};
    service.createPlan(7, request).subscribe();
    const created = http.expectOne(`${base}/gyms/7/plans`);
    expect(created.request.method).toBe('POST');
    expect(created.request.body).toEqual(request);
    created.flush({});
    service.updatePlan(4, request).subscribe();
    expect(http.expectOne(`${base}/plans/4`).request.method).toBe('PUT');
    service.deletePlan(4).subscribe();
    expect(http.expectOne(`${base}/plans/4`).request.method).toBe('DELETE');
  });

  it('gives, changes and deletes the plan of a member, and reads the caller\'s', () => {
    service.getCurrentMemberPlans(7).subscribe();
    http.expectOne(`${base}/gyms/7/member-plans`).flush([]);
    service.getMemberPlans(7, 42).subscribe();
    http.expectOne(`${base}/gyms/7/members/42/plans`).flush([]);
    service.give(7, 42, {planId: 4, validFrom: '2026-12-14'}).subscribe();
    const given = http.expectOne(`${base}/gyms/7/members/42/plans`);
    expect(given.request.method).toBe('POST');
    given.flush({});
    service.changeDays(9, {validFrom: '2026-12-14', validUntil: '2026-12-31'}).subscribe();
    expect(http.expectOne(`${base}/member-plans/9`).request.method).toBe('PUT');
    service.deleteMemberPlan(9).subscribe();
    expect(http.expectOne(`${base}/member-plans/9`).request.method).toBe('DELETE');
    service.getMyPlans().subscribe();
    http.expectOne(`${base}/me/plans`).flush([]);
  });
});
