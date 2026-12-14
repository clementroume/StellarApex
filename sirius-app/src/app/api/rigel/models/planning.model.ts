import {Discipline, SessionType} from '../../aldebaran/models/session.model';

/** Colour of a track (Rigel `TrackColor`), drawn with the theme's chart colours. */
export type TrackColor = 'BLUE' | 'GREEN' | 'AMBER' | 'RED' | 'VIOLET' | 'TEAL';
export type SlotStatus = 'SCHEDULED' | 'CANCELLED';
export type SessionLink = 'AUTO' | 'MANUAL' | 'NONE';
export type BookingStatus = 'BOOKED' | 'CANCELLED';
export type CancelReason = 'ATHLETE' | 'STAFF' | 'CLASS_CANCELLED' | 'MEMBERSHIP_ENDED';
export type BookingSource = 'ATHLETE' | 'STAFF' | 'WALK_IN';
export type Attendance = 'PRESENT' | 'ABSENT';

/** Codes of a refused booking (409 ProblemDetail `code`). */
export type BookingRefusal = 'CLASS_FULL' | 'BOOKING_NOT_OPEN' | 'CLASS_STARTED' | 'CLASS_CANCELLED' | 'CLASS_OVERLAP'
  | 'CLASS_NOT_STARTED';

export const TRACK_COLORS: TrackColor[] = ['BLUE', 'GREEN', 'AMBER', 'RED', 'VIOLET', 'TEAL'];

/** A line of classes of a box ("WOD", "Haltéro"...), with the session type and discipline it links to. */
export interface TrackResponse {
  id: number;
  gymId: number;
  name: string;
  sessionType: SessionType;
  discipline: Discipline;
  color: TrackColor;
  sortOrder: number;
  capabilities: {canModify: boolean};
}

export interface TrackRequest {
  name: string;
  sessionType: SessionType;
  discipline: Discipline;
  color: TrackColor;
  sortOrder?: number | null;
}

/** A class of the recurring week (local time of the box), valid from a day. */
export interface RecurringSlotResponse {
  id: number;
  gymId: number;
  trackId: number;
  // ISO day of week, 1 = Monday
  dayOfWeek: number;
  // HH:mm:ss
  startTime: string;
  durationMinutes: number;
  capacity: number;
  coachId?: number | null;
  validFrom: string;
  validUntil?: string | null;
  capabilities: {canModify: boolean};
}

export interface RecurringSlotRequest {
  trackId: number;
  dayOfWeek: number;
  startTime: string;
  durationMinutes: number;
  capacity: number;
  coachId?: number | null;
  // First day (yyyy-MM-dd); today when omitted
  validFrom?: string | null;
}

export interface BookingResponse {
  userId: number;
  status: BookingStatus;
  cancelReason?: CancelReason | null;
  source: BookingSource;
  attendance?: Attendance | null;
  // Booked in a started class without a mark: counted present (D266)
  presumedPresent: boolean;
}

/** What the backend lets the caller do on a class. */
export interface SlotCapabilities {
  canBook: boolean;
  canCancelBooking: boolean;
  canManage: boolean;
  canTakeAttendance: boolean;
  canLink: boolean;
}

/** A dated class. */
export interface SlotResponse {
  id: number;
  gymId: number;
  track: TrackResponse;
  recurringSlotId?: number | null;
  // Local day of the box (yyyy-MM-dd) and local start time (HH:mm:ss)
  date: string;
  startTime: string;
  startsAt: string;
  endsAt: string;
  durationMinutes: number;
  capacity: number;
  booked: number;
  coachId?: number | null;
  status: SlotStatus;
  note?: string | null;
  sessionId?: number | null;
  sessionLink: SessionLink;
  // Title of the linked session (frame, shown to members)
  sessionTitle?: string | null;
  started: boolean;
  // First local day a member may book it
  bookingOpensOn: string;
  myBooking?: BookingResponse | null;
  capabilities: SlotCapabilities;
}

/** A class with who is booked (staff only; empty for others). */
export interface SlotDetailResponse {
  slot: SlotResponse;
  bookings: BookingResponse[];
}

export interface SlotRequest {
  trackId: number;
  date: string;
  startTime: string;
  durationMinutes: number;
  capacity: number;
  coachId?: number | null;
}

/** Partial change of a class: null keeps a value. */
export interface SlotUpdateRequest {
  startTime?: string | null;
  durationMinutes?: number | null;
  capacity?: number | null;
  coachId?: number | null;
  removeCoach?: boolean;
  note?: string | null;
}

export interface SessionLinkRequest {
  sessionId?: number | null;
  automatic: boolean;
}

export interface PlanningSettingsResponse {
  gymId: number;
  bookingWindowDays: number;
  // Read-only here: changed in the box settings (Antares)
  timeZone: string;
  capabilities: {canModify: boolean};
}
