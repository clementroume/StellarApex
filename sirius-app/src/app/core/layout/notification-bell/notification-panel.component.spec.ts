import {vi} from 'vitest';
import {ComponentFixture, TestBed} from '@angular/core/testing';
import {signal} from '@angular/core';
import {provideRouter, Router} from '@angular/router';
import {provideTranslateService} from '@ngx-translate/core';
import {of} from 'rxjs';
import {NotificationPanelComponent} from './notification-panel.component';
import {UnreadNotificationsService} from '../../services/unread-notifications.service';
import {NotificationFeedService} from '../../../api/antares/services/notification-feed.service';
import {AuthService} from '../../../api/antares/services/auth.service';
import {NotificationResponse} from '../../../api/antares/models/notification.model';

function notification(id: number, read = false): NotificationResponse {
  return {
    id, kind: 'PLACE_FREED', gymId: 10, gymName: 'Spartacus', link: `/box/schedule/classes/${id}`,
    createdAt: new Date().toISOString(), read,
    data: {slotId: id, date: '2026-12-16', startTime: '18:00', trackName: 'WOD'}
  };
}

describe('NotificationPanelComponent', () => {
  let fixture: ComponentFixture<NotificationPanelComponent>;
  let feed: {list: ReturnType<typeof vi.fn>; markRead: ReturnType<typeof vi.fn>};
  const unread = {set: vi.fn().mockName('Unread.set')};
  const currentUser = signal<object | null>({id: 1});

  async function create(page: NotificationResponse[]) {
    feed = {
      list: vi.fn().mockName('Feed.list').mockReturnValue(of(page)),
      markRead: vi.fn().mockName('Feed.markRead').mockReturnValue(of({unread: 0}))
    };
    await TestBed.configureTestingModule({
      imports: [NotificationPanelComponent],
      providers: [
        provideRouter([]), provideTranslateService(),
        {provide: NotificationFeedService, useValue: feed},
        {provide: UnreadNotificationsService, useValue: unread},
        {provide: AuthService, useValue: {currentUser}},
      ]
    }).compileComponents();
    fixture = TestBed.createComponent(NotificationPanelComponent);
    fixture.detectChanges();
  }

  const el = () => fixture.nativeElement as HTMLElement;

  beforeEach(() => {
    currentUser.set({id: 1});
    unread.set.mockClear();
  });

  it('shows the empty state', async () => {
    await create([]);
    expect(el().textContent).toContain('NOTIFICATIONS.EMPTY');
  });

  it('marks a notification read and opens its class', async () => {
    await create([notification(7), notification(6, true)]);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const closed = vi.fn();
    fixture.componentInstance.closed.subscribe(closed);
    const rows = el().querySelectorAll('li button');
    expect(rows.length).toBe(2);
    expect(rows[0].textContent).toContain('NOTIFICATIONS.PLACE_FREED');
    expect(rows[0].textContent).toContain('Spartacus');
    (rows[0] as HTMLButtonElement).click();
    expect(feed.markRead).toHaveBeenCalledWith({ids: [7]});
    expect(unread.set).toHaveBeenCalledWith(0);
    expect(closed).toHaveBeenCalled();
    expect(navigate).toHaveBeenCalledWith('/box/schedule/classes/7');
  });

  it('marks all read', async () => {
    await create([notification(7)]);
    const markAll = Array.from(el().querySelectorAll('header button'))
      .find(b => b.textContent?.includes('NOTIFICATIONS.MARK_ALL')) as HTMLButtonElement;
    markAll.click();
    fixture.detectChanges();
    expect(feed.markRead).toHaveBeenCalledWith({all: true});
    expect(el().textContent).not.toContain('NOTIFICATIONS.MARK_ALL');
  });

  it('marks nothing during a support session', async () => {
    currentUser.set({id: 1, supportSession: {id: 3}});
    await create([notification(7)]);
    expect(el().textContent).not.toContain('NOTIFICATIONS.MARK_ALL');
    vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    (el().querySelector('li button') as HTMLButtonElement).click();
    expect(feed.markRead).not.toHaveBeenCalled();
  });

  it('loads the next page from the last id', async () => {
    const page = Array.from({length: 20}, (_, i) => notification(40 - i));
    await create(page);
    const more = Array.from(el().querySelectorAll('button'))
      .find(b => b.textContent?.includes('NOTIFICATIONS.LOAD_MORE')) as HTMLButtonElement;
    feed.list.mockReturnValue(of([notification(3)]));
    more.click();
    fixture.detectChanges();
    expect(feed.list).toHaveBeenLastCalledWith(21, 20);
    expect(el().querySelectorAll('li').length).toBe(21);
  });
});
