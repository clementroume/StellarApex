import {NotificationClassRef, NotificationResponse} from '../../../api/antares/models/notification.model';

/** Translate function (ngx-translate `instant`). */
type Translate = (key: string, params?: Record<string, unknown>) => string;

/** The lines of a notification in the language shown: the main sentence, then details. */
export interface NotificationText {
  main: string;
  details: string[];
}

/** A box-local day (yyyy-MM-dd) written short, e.g. "Wed, Dec 16" / "mer. 16 déc.". */
export function shortDay(date: string | undefined, lang: string): string {
  if (!date) return '';
  const [y, m, d] = date.split('-').map(Number);
  return new Date(y, m - 1, d).toLocaleDateString(lang, {weekday: 'short', day: 'numeric', month: 'short'});
}

/** A box-local time (HH:mm[:ss]) without seconds, never converted. */
export function shortTime(time: string | undefined): string {
  return time ? time.slice(0, 5) : '';
}

function className(ref: Partial<NotificationClassRef>, t: Translate, lang: string): string {
  return t('NOTIFICATIONS.CLASS', {
    track: ref.trackName ?? '',
    day: shortDay(ref.date, lang),
    time: shortTime(ref.startTime)
  });
}

/** Writes a notification from its kind and facts (nothing is stored as text, D307). */
export function notificationText(n: NotificationResponse, t: Translate, lang: string): NotificationText {
  const data = n.data ?? {};
  const cls = className(data, t, lang);
  const details: string[] = [];
  switch (n.kind) {
    case 'BOOKING_PROMOTED': {
      if (data.cancelUntil) {
        const [day, time] = data.cancelUntil.split('T');
        details.push(t('NOTIFICATIONS.BOOKING_PROMOTED_CANCEL', {until: `${shortDay(day, lang)} ${shortTime(time)}`}));
      }
      if (data.withdrawn?.length) {
        details.push(t('NOTIFICATIONS.BOOKING_PROMOTED_WITHDRAWN', {
          classes: data.withdrawn.map(ref => className(ref, t, lang)).join(', ')
        }));
      }
      return {main: t('NOTIFICATIONS.BOOKING_PROMOTED', {class: cls}), details};
    }
    case 'SLOT_CANCELLED':
      if (data.note) details.push(t('NOTIFICATIONS.SLOT_CANCELLED_NOTE', {note: data.note}));
      return {
        main: t(data.waitlisted ? 'NOTIFICATIONS.SLOT_CANCELLED_WAITLISTED' : 'NOTIFICATIONS.SLOT_CANCELLED', {class: cls}),
        details
      };
    case 'PLACE_FREED':
      return {main: t('NOTIFICATIONS.PLACE_FREED', {class: cls}), details};
  }
}

/** "5 min ago" from an instant, against now. */
export function timeAgo(createdAt: string, now: number, t: Translate): string {
  const minutes = Math.max(0, Math.floor((now - Date.parse(createdAt)) / 60_000));
  if (minutes < 1) return t('NOTIFICATIONS.AGO.NOW');
  if (minutes < 60) return t('NOTIFICATIONS.AGO.MINUTES', {count: minutes});
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return t('NOTIFICATIONS.AGO.HOURS', {count: hours});
  return t('NOTIFICATIONS.AGO.DAYS', {count: Math.floor(hours / 24)});
}
