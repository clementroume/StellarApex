import {NotificationResponse} from '../../../api/antares/models/notification.model';
import {notificationText, shortTime, timeAgo} from './notification.utils';

const t = (key: string, params?: Record<string, unknown>) =>
  params ? `${key} ${JSON.stringify(params)}` : key;

function notification(partial: Partial<NotificationResponse>): NotificationResponse {
  return {
    id: 1, kind: 'BOOKING_PROMOTED', gymId: 10, gymName: 'Box', link: '/box/schedule/classes/42',
    createdAt: '2026-12-14T10:00:00Z', read: false,
    data: {slotId: 42, date: '2026-12-16', startTime: '18:00:00', trackName: 'WOD'},
    ...partial
  };
}

describe('notification.utils', () => {
  it('writes a place obtained with its deadline and the waitlists left', () => {
    const text = notificationText(notification({
      data: {
        slotId: 42, date: '2026-12-16', startTime: '18:00', trackName: 'WOD', cancelUntil: '2026-12-16T16:00',
        withdrawn: [{slotId: 43, date: '2026-12-16', startTime: '18:30', trackName: 'Haltéro'}]
      }
    }), t, 'en');
    expect(text.main).toContain('NOTIFICATIONS.BOOKING_PROMOTED');
    expect(text.main).toContain('WOD');
    expect(text.main).toContain('18:00');
    expect(text.details[0]).toContain('NOTIFICATIONS.BOOKING_PROMOTED_CANCEL');
    expect(text.details[0]).toContain('16:00');
    expect(text.details[1]).toContain('Haltéro');
  });

  it('writes a cancelled class, waited for, with the note of the box', () => {
    const text = notificationText(notification({
      kind: 'SLOT_CANCELLED',
      data: {slotId: 42, date: '2026-12-16', startTime: '18:00', trackName: 'WOD', waitlisted: true, note: 'Coach malade'}
    }), t, 'fr');
    expect(text.main).toContain('NOTIFICATIONS.SLOT_CANCELLED_WAITLISTED');
    expect(text.details).toEqual(['NOTIFICATIONS.SLOT_CANCELLED_NOTE {"note":"Coach malade"}']);
  });

  it('writes a freed place', () => {
    expect(notificationText(notification({kind: 'PLACE_FREED'}), t, 'en').main).toContain('NOTIFICATIONS.PLACE_FREED');
  });

  it('cuts the seconds and says how long ago', () => {
    expect(shortTime('18:00:00')).toBe('18:00');
    const now = Date.parse('2026-12-14T12:00:00Z');
    expect(timeAgo('2026-12-14T11:59:40Z', now, t)).toBe('NOTIFICATIONS.AGO.NOW');
    expect(timeAgo('2026-12-14T11:55:00Z', now, t)).toContain('MINUTES {"count":5}');
    expect(timeAgo('2026-12-14T09:00:00Z', now, t)).toContain('HOURS {"count":3}');
    expect(timeAgo('2026-12-12T12:00:00Z', now, t)).toContain('DAYS {"count":2}');
  });
});
