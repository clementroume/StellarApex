/** What a notification tells (Antares `NotificationKind`, lot G D296). */
export type NotificationKind = 'BOOKING_PROMOTED' | 'SLOT_CANCELLED' | 'PLACE_FREED';

/** A class named in a notification (box-local day and time, as Rigel sent them). */
export interface NotificationClassRef {
  slotId: number;
  date: string;
  startTime: string;
  trackName: string;
}

/** The facts of a notification; Sirius writes the text in the language shown. */
export interface NotificationData {
  slotId?: number;
  date?: string;
  startTime?: string;
  trackName?: string;
  note?: string;
  waitlisted?: boolean;
  // Box-local end of the free cancellation (yyyy-MM-ddTHH:mm), absent without a deadline
  cancelUntil?: string;
  withdrawn?: NotificationClassRef[];
}

/** Antares `NotificationResponse`. */
export interface NotificationResponse {
  id: number;
  kind: NotificationKind;
  gymId: number | null;
  gymName: string | null;
  data: NotificationData;
  link: string | null;
  createdAt: string;
  read: boolean;
}

export interface UnreadCountResponse {
  unread: number;
}

/** Some notifications (the caller's) or all. */
export interface NotificationReadRequest {
  ids?: number[];
  all?: boolean;
}
