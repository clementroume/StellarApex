import {vi} from 'vitest';
import {ComponentFixture, TestBed} from '@angular/core/testing';
import {signal} from '@angular/core';
import {provideRouter} from '@angular/router';
import {provideTranslateService} from '@ngx-translate/core';
import {provideIcons} from '@ng-icons/core';
import {of} from 'rxjs';
import {NotificationBellComponent} from './notification-bell.component';
import {UnreadNotificationsService} from '../../services/unread-notifications.service';
import {NotificationFeedService} from '../../../api/antares/services/notification-feed.service';
import {AuthService} from '../../../api/antares/services/auth.service';
import {APP_ICONS} from '../../../app.config';

describe('NotificationBellComponent', () => {
  let fixture: ComponentFixture<NotificationBellComponent>;
  const unread = signal(0);
  const unreadService = {
    unread, start: vi.fn().mockName('Unread.start'), refresh: vi.fn().mockName('Unread.refresh'),
    set: vi.fn().mockName('Unread.set')
  };
  const feed = {list: vi.fn().mockName('Feed.list').mockReturnValue(of([])), markRead: vi.fn()};

  beforeEach(async () => {
    unread.set(0);
    await TestBed.configureTestingModule({
      imports: [NotificationBellComponent],
      providers: [
        provideRouter([]), provideTranslateService(), provideIcons(APP_ICONS),
        {provide: UnreadNotificationsService, useValue: unreadService},
        {provide: NotificationFeedService, useValue: feed},
        {provide: AuthService, useValue: {currentUser: signal({id: 1})}},
      ]
    }).compileComponents();
    fixture = TestBed.createComponent(NotificationBellComponent);
    fixture.detectChanges();
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const bell = () => el().querySelector('button') as HTMLButtonElement;

  it('starts counting and shows the unread count, 9+ past nine', () => {
    expect(unreadService.start).toHaveBeenCalled();
    expect(el().textContent).not.toContain('1');
    unread.set(3);
    fixture.detectChanges();
    expect(bell().textContent).toContain('3');
    expect(bell().getAttribute('aria-label')).toBe('NOTIFICATIONS.BELL_UNREAD');
    unread.set(12);
    fixture.detectChanges();
    expect(bell().textContent).toContain('9+');
  });

  it('opens and closes the panel (Escape, outside click)', async () => {
    bell().click();
    fixture.detectChanges();
    expect(bell().getAttribute('aria-expanded')).toBe('true');
    expect(unreadService.refresh).toHaveBeenCalled();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(el().querySelector('app-notification-panel')).not.toBeNull();

    document.dispatchEvent(new KeyboardEvent('keydown', {key: 'Escape'}));
    fixture.detectChanges();
    expect(bell().getAttribute('aria-expanded')).toBe('false');

    bell().click();
    fixture.detectChanges();
    document.body.click();
    fixture.detectChanges();
    expect(bell().getAttribute('aria-expanded')).toBe('false');
  });
});
