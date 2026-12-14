import {vi} from 'vitest';
import {TestBed} from '@angular/core/testing';
import {signal} from '@angular/core';
import {provideRouter} from '@angular/router';
import {of} from 'rxjs';
import {UnreadNotificationsService} from './unread-notifications.service';
import {NotificationFeedService} from '../../api/antares/services/notification-feed.service';
import {AuthService} from '../../api/antares/services/auth.service';

describe('UnreadNotificationsService', () => {
  const isAuthenticated = signal(true);
  const feed = {unreadCount: vi.fn().mockName('Feed.unreadCount').mockReturnValue(of({unread: 4}))};
  let service: UnreadNotificationsService;

  beforeEach(() => {
    vi.useFakeTimers();
    isAuthenticated.set(true);
    feed.unreadCount.mockClear();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        {provide: NotificationFeedService, useValue: feed},
        {provide: AuthService, useValue: {isAuthenticated}},
      ]
    });
    service = TestBed.inject(UnreadNotificationsService);
  });

  afterEach(() => vi.useRealTimers());

  it('counts at start, once, then every minute', () => {
    service.start();
    service.start();
    expect(feed.unreadCount).toHaveBeenCalledTimes(1);
    expect(service.unread()).toBe(4);
    vi.advanceTimersByTime(60_000);
    expect(feed.unreadCount).toHaveBeenCalledTimes(2);
  });

  it('asks nothing for a signed-out user', () => {
    isAuthenticated.set(false);
    service.refresh();
    expect(feed.unreadCount).not.toHaveBeenCalled();
    expect(service.unread()).toBe(0);
  });

  it('takes the count answered by a read mark', () => {
    service.set(-1);
    expect(service.unread()).toBe(0);
    service.set(2);
    expect(service.unread()).toBe(2);
  });
});
