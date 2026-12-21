import type {MockedObject} from "vitest";
import {vi} from 'vitest';
import {TestBed} from '@angular/core/testing';
import {HttpTestingController, provideHttpClientTesting} from '@angular/common/http/testing';
import {HttpClient, HttpErrorResponse, provideHttpClient, withInterceptors, withXhr} from '@angular/common/http';
import {authInterceptor} from './auth.interceptor';
import {AuthService} from '../../api/antares/services/auth.service';
import {UserResponse} from '../../api/antares/models/user.model';
import {SupportSessionService} from '../services/support-session.service';
import {Router} from '@angular/router';
import {of} from 'rxjs';
import {environment} from '../../../environments/environment';

describe('authInterceptor', () => {
  let httpMock: HttpTestingController;
  let httpClient: HttpClient;
  let authServiceSpy: MockedObject<AuthService>;
  let routerSpy: MockedObject<Router>;
  let supportSessionSpy: {handleExpired: ReturnType<typeof vi.fn>};
  const baseApiUrl = `${environment.authUrl}`;

  beforeEach(() => {
    authServiceSpy = {
      refreshSession: vi.fn().mockName("AuthService.refreshSession"),
      logout: vi.fn().mockName("AuthService.logout"),
      ensureCsrfToken: vi.fn().mockName("AuthService.ensureCsrfToken").mockReturnValue(of(undefined)),
      isAuthenticated: vi.fn().mockName("AuthService.isAuthenticated").mockReturnValue(true)
    } as any;
    supportSessionSpy = {handleExpired: vi.fn().mockName('SupportSessionService.handleExpired')};
    routerSpy = {
      navigate: vi.fn().mockName("Router.navigate")
    } as any;

    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withXhr(), withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        {provide: AuthService, useValue: authServiceSpy},
        {provide: Router, useValue: routerSpy},
        {provide: SupportSessionService, useValue: supportSessionSpy},
      ],
    });

    httpMock = TestBed.inject(HttpTestingController);
    httpClient = TestBed.inject(HttpClient);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('should add withCredentials to API requests', () => {
    httpClient.get(`${baseApiUrl}/users/me`).subscribe();
    const req = httpMock.expectOne(`${baseApiUrl}/users/me`);
    expect(req.request.withCredentials).toBe(true);
    req.flush({});
  });

  it('should NOT add withCredentials to non-API requests', () => {
    httpClient.get('/assets/i18n/en.json').subscribe();
    const req = httpMock.expectOne('/assets/i18n/en.json');
    expect(req.request.withCredentials).toBe(false);
    req.flush({});
  });

  it('should re-throw non-401 errors', () => {
    httpClient.get(`${baseApiUrl}/users/me`).subscribe({
      error: (err: HttpErrorResponse) => {
        expect(err.status).toBe(500);
      }
    });

    const req = httpMock.expectOne(`${baseApiUrl}/users/me`);
    req.flush({}, {status: 500, statusText: 'Server Error'});
    expect(authServiceSpy.refreshSession).not.toHaveBeenCalled();
  });

  it('should reset an expired support session instead of refreshing into the admin identity', () => {
    let status = 0;
    httpClient.get(`${environment.trainingUrl}/wods`).subscribe({error: (err: HttpErrorResponse) => status = err.status});

    httpMock.expectOne(`${environment.trainingUrl}/wods`)
      .flush({code: 'SUPPORT_SESSION_EXPIRED'}, {status: 401, statusText: 'Unauthorized'});

    expect(status).toBe(401);
    expect(supportSessionSpy.handleExpired).toHaveBeenCalled();
    expect(authServiceSpy.refreshSession).not.toHaveBeenCalled();
  });

  it('should fetch a CSRF token and retry once on 403 CSRF_INVALID, without logout', () => {
    let result: unknown;
    httpClient.post(`${baseApiUrl}/gyms/join`, {}).subscribe(r => result = r);

    httpMock.expectOne(`${baseApiUrl}/gyms/join`)
      .flush({code: 'CSRF_INVALID'}, {status: 403, statusText: 'Forbidden'});
    expect(authServiceSpy.ensureCsrfToken).toHaveBeenCalledTimes(1);

    httpMock.expectOne(`${baseApiUrl}/gyms/join`).flush({ok: true});
    expect(result).toEqual({ok: true});
    expect(authServiceSpy.refreshSession).not.toHaveBeenCalled();
    expect(authServiceSpy.logout).not.toHaveBeenCalled();
  });

  it('should not retry twice nor logout when the retry is rejected again', () => {
    let status = 0;
    httpClient.post(`${baseApiUrl}/gyms/join`, {}).subscribe({error: (err: HttpErrorResponse) => status = err.status});

    httpMock.expectOne(`${baseApiUrl}/gyms/join`)
      .flush({code: 'CSRF_INVALID'}, {status: 403, statusText: 'Forbidden'});
    httpMock.expectOne(`${baseApiUrl}/gyms/join`)
      .flush({code: 'CSRF_INVALID'}, {status: 403, statusText: 'Forbidden'});

    expect(status).toBe(403);
    expect(authServiceSpy.ensureCsrfToken).toHaveBeenCalledTimes(1);
    expect(authServiceSpy.logout).not.toHaveBeenCalled();
  });

  it('should leave other 403 errors untouched', () => {
    let status = 0;
    httpClient.get(`${baseApiUrl}/gyms`).subscribe({error: (err: HttpErrorResponse) => status = err.status});
    httpMock.expectOne(`${baseApiUrl}/gyms`).flush({}, {status: 403, statusText: 'Forbidden'});
    expect(status).toBe(403);
    expect(authServiceSpy.ensureCsrfToken).not.toHaveBeenCalled();
  });
});

/** With the real AuthService: what the browser sends when the access token expires. */
describe('authInterceptor session refresh', () => {
  const refreshUrl = `${environment.authUrl}/auth/refresh-token`;
  const logoutUrl = `${environment.authUrl}/auth/logout`;
  const urls = [`${environment.authUrl}/users/me`, `${environment.trainingUrl}/wods`, `${environment.planningUrl}/bookings/me`];
  const unauthorized = {status: 401, statusText: 'Unauthorized'};

  let httpMock: HttpTestingController;
  let httpClient: HttpClient;
  let authService: AuthService;
  let router: {navigate: ReturnType<typeof vi.fn>; url: string};
  let handleExpired: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    router = {navigate: vi.fn(), url: '/today'};
    handleExpired = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withXhr(), withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        {provide: Router, useValue: router},
        {provide: SupportSessionService, useValue: {handleExpired}},
      ],
    });
    httpMock = TestBed.inject(HttpTestingController);
    httpClient = TestBed.inject(HttpClient);
    authService = TestBed.inject(AuthService);
    authService.updateCurrentUser({id: 1} as UserResponse);
  });

  afterEach(() => httpMock.verify());

  /** Sends the requests and has them all refused; returns what the callers receive. */
  const sendRefused = (targets = urls) => {
    const outcomes: (string | number)[] = [];
    targets.forEach((url, i) => httpClient.get<string>(url).subscribe({
      next: body => outcomes[i] = body,
      error: (err: HttpErrorResponse) => outcomes[i] = err.status
    }));
    targets.map(url => httpMock.expectOne(url)).forEach(req => req.flush({}, unauthorized));
    return outcomes;
  };

  it('should share one refresh between the requests refused together, planning included, and replay them all', () => {
    const outcomes = sendRefused();

    httpMock.expectOne(refreshUrl).flush({accessToken: 'new'});
    urls.forEach(url => {
      const retry = httpMock.expectOne(url);
      expect(retry.request.withCredentials).toBe(true);
      retry.flush('ok');
    });

    expect(outcomes).toEqual(['ok', 'ok', 'ok']);
  });

  it('should log out and redirect once when the shared refresh fails', () => {
    const outcomes = sendRefused();

    httpMock.expectOne(refreshUrl).flush({}, {status: 404, statusText: 'Not Found'});
    httpMock.expectOne(logoutUrl).flush(null);

    expect(outcomes).toEqual([404, 404, 404]);
    expect(authService.isAuthenticated()).toBe(false);
    expect(router.navigate).toHaveBeenCalledWith(['/auth/login'], {queryParams: {returnUrl: '/today'}});
  });

  it.each([['succeeded', 200], ['failed', 404]])('should start a new refresh after one that %s', (_, status) => {
    sendRefused([urls[0]]);
    httpMock.expectOne(refreshUrl).flush({}, {status, statusText: 'Done'});
    if (status === 200) httpMock.expectOne(urls[0]).flush('ok');
    else httpMock.expectOne(logoutUrl).flush(null);

    const outcomes = sendRefused([urls[1]]);
    httpMock.expectOne(refreshUrl).flush({accessToken: 'newer'});
    httpMock.expectOne(urls[1]).flush('ok');

    expect(outcomes).toEqual(['ok']);
  });

  it.each([503, 0])('should keep the session when Antares cannot answer the refresh (%s)', status => {
    const outcomes = sendRefused([urls[0]]);

    const refresh = httpMock.expectOne(refreshUrl);
    if (status) refresh.flush({}, {status, statusText: 'Unavailable'});
    else refresh.error(new ProgressEvent('error'));

    expect(outcomes).toEqual([status]);
    expect(authService.isAuthenticated()).toBe(true);
  });

  it('should not cancel the refresh when the callers go away', () => {
    const subscription = httpClient.get(urls[0]).subscribe();
    httpMock.expectOne(urls[0]).flush({}, unauthorized);
    const refresh = httpMock.expectOne(refreshUrl);

    subscription.unsubscribe();

    expect(refresh.cancelled).toBe(false);
    refresh.flush({accessToken: 'new'});
  });

  it('should not log out when the replayed request fails', () => {
    const outcomes = sendRefused([urls[1]]);

    httpMock.expectOne(refreshUrl).flush({accessToken: 'new'});
    httpMock.expectOne(urls[1]).flush({}, {status: 409, statusText: 'Conflict'});

    expect(outcomes).toEqual([409]);
    expect(authService.isAuthenticated()).toBe(true);
  });

  it('should reset the support session when the replayed request reports it expired', () => {
    const outcomes = sendRefused([urls[1]]);

    httpMock.expectOne(refreshUrl).flush({accessToken: 'new'});
    httpMock.expectOne(urls[1]).flush({code: 'SUPPORT_SESSION_EXPIRED'}, unauthorized);

    expect(outcomes).toEqual([401]);
    expect(handleExpired).toHaveBeenCalledTimes(1);
    expect(authService.isAuthenticated()).toBe(true);
  });

  it('should not log out an anonymous visitor whose refresh fails', () => {
    authService.updateCurrentUser(null);
    const outcomes = sendRefused([urls[0]]);

    httpMock.expectOne(refreshUrl).flush({}, {status: 404, statusText: 'Not Found'});

    expect(outcomes).toEqual([404]);
    expect(router.navigate).not.toHaveBeenCalled();
  });
});
