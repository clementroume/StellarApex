import {TestBed} from '@angular/core/testing';
import {provideHttpClient, withXhr} from '@angular/common/http';
import {HttpTestingController, provideHttpClientTesting} from '@angular/common/http/testing';
import {NotificationFeedService} from './notification-feed.service';
import {environment} from '../../../../environments/environment';
import {BYPASS_LOADER} from '../../../core/interceptors/loading.interceptor';

describe('NotificationFeedService', () => {
  let service: NotificationFeedService;
  let http: HttpTestingController;
  const base = `${environment.authUrl}/notifications/me`;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withXhr()), provideHttpClientTesting()]
    });
    service = TestBed.inject(NotificationFeedService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lists a page before a cursor, without the global loader', () => {
    service.list(12, 5).subscribe();
    const req = http.expectOne(`${base}?limit=5&before=12`);
    expect(req.request.method).toBe('GET');
    expect(req.request.context.get(BYPASS_LOADER)).toBe(true);
    req.flush([]);
  });

  it('counts the unread notifications', () => {
    service.unreadCount().subscribe(r => expect(r.unread).toBe(3));
    http.expectOne(`${base}/unread-count`).flush({unread: 3});
  });

  it('marks notifications read', () => {
    service.markRead({all: true}).subscribe();
    const req = http.expectOne(`${base}/read`);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({all: true});
    req.flush({unread: 0});
  });
});
