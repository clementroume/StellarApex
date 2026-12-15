import {Discipline, SessionType} from '../../aldebaran/models/session.model';

/** Colour of a track (Rigel `TrackColor`), drawn with the theme's chart colours. */
export type TrackColor = 'BLUE' | 'GREEN' | 'AMBER' | 'RED' | 'VIOLET' | 'TEAL';
export type SlotStatus = 'SCHEDULED' | 'CANCELLED';
export type SessionLink = 'AUTO' | 'MANUAL' | 'NONE';
// WAITLISTED: waiting for a place (D292); EXPIRED: still waiting when the class began
export type BookingStatus = 'BOOKED' | 'WAITLISTED' | 'CANCELLED' | 'EXPIRED';
export type CancelReason = 'ATHLETE' | 'STAFF' | 'SLOT_CANCELLED' | 'MEMBERSHIP_ENDED' | 'PROMOTED_ELSEWHERE';
export type BookingSource = 'ATHLETE' | 'STAFF' | 'WALK_IN' | 'WAITLIST';
export type Attendance = 'PRESENT' | 'ABSENT';

/** Codes of a refused booking (409 ProblemDetail `code`). */
export type BookingRefusal = 'CLASS_FULL' | 'BOOKING_NOT_OPEN' | 'CLASS_STARTED' | 'CLASS_CANCELLED' | 'CLASS_OVERLAP'
  | 'CLASS_NOT_STARTED' | 'BOOKING_BLOCKED' | 'CLASS_NOT_FULL' | 'NO_PLAN' | 'TRACK_NOT_IN_PLAN' | 'QUOTA_REACHED'
  | 'WAITLIST_PRIORITY';
export type MissedKind = 'ABSENT' | 'LATE_CANCEL';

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
  // Rank in the waitlist (1 = next), when waiting (D292)
  waitlistPosition?: number | null;
  // Cancelled by the member after the deadline (D291)
  lateCancel: boolean;
  // Missed class excused by staff (D293)
  excused: boolean;
  // Cancelled while only waiting: left by the member or removed by the box, never a missed class (D312)
  leftWaitlist: boolean;
}

/** What the backend lets the caller do on a class. */
export interface SlotCapabilities {
  canBook: boolean;
  canCancelBooking: boolean;
  canManage: boolean;
  canTakeAttendance: boolean;
  canLink: boolean;
  canJoinWaitlist: boolean;
  canLeaveWaitlist: boolean;
  // Cancelling one's own booking now counts as a missed class (D291)
  cancelIsLate: boolean;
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
  // First local day a member may book it (shown), and its start in the box's zone (compared, D301)
  bookingOpensOn: string;
  bookingOpensAt: string;
  // Last instant a member cancels without it counting, when the box has a deadline (D291)
  cancellationDeadline?: string | null;
  // Members waiting for a place (D292)
  waitlisted: number;
  // Why the caller cannot book it now, decided by Rigel
  bookingRefusal?: BookingRefusal | null;
  myBooking?: BookingResponse | null;
  capabilities: SlotCapabilities;
}

/** A class with who is booked (staff only: Rigel leaves the field out for others). */
export interface SlotDetailResponse {
  slot: SlotResponse;
  bookings?: BookingResponse[];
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
  // Minutes before a class a cancellation is late, 0 = none (D291)
  cancellationDeadlineMinutes: number;
  // The waitlist gives places until this many minutes before the deadline (D292)
  promotionMarginMinutes: number;
  // Missed classes that block self-booking, null = off (D293)
  noShowLimit?: number | null;
  noShowPeriodDays: number;
  // Without a plan a member cannot book for themselves (D294)
  plansRequired: boolean;
  // Read-only here: changed in the box settings (Antares)
  timeZone: string;
  capabilities: {canModify: boolean};
}

/** Planning settings to save; an omitted field keeps its value (noShowLimit 0 = off). */
export interface PlanningSettingsRequest {
  bookingWindowDays: number;
  cancellationDeadlineMinutes?: number | null;
  promotionMarginMinutes?: number | null;
  noShowLimit?: number | null;
  noShowPeriodDays?: number | null;
  plansRequired?: boolean | null;
}

/** A missed class of the caller (D293). */
export interface MissedClassResponse {
  slotId: number;
  date: string;
  startTime: string;
  trackName: string;
  kind: MissedKind;
  excused: boolean;
}

/** The caller's missed classes in one box, with the box's rule (facts only). */
export interface MissedClassesResponse {
  gymId: number;
  noShowLimit?: number | null;
  noShowPeriodDays: number;
  counted: number;
  // First day the member books again, when blocked
  blockedUntil?: string | null;
  missed: MissedClassResponse[];
}

// --- Plans (lot G, D294-D295) ---

export type PlanKind = 'UNLIMITED' | 'WEEKLY' | 'MONTHLY' | 'PACK';
export const PLAN_KINDS: PlanKind[] = ['UNLIMITED', 'WEEKLY', 'MONTHLY', 'PACK'];

/** A plan of a box ("3 cours / semaine", "Carte 10 cours"...). */
export interface PlanResponse {
  id: number;
  gymId: number;
  name: string;
  kind: PlanKind;
  // Classes per period, null for unlimited
  maxBookings?: number | null;
  // Tracks it opens, empty = every track
  trackIds: number[];
  sortOrder: number;
  archived: boolean;
  capabilities: {canModify: boolean};
}

export interface PlanRequest {
  name: string;
  kind: PlanKind;
  maxBookings?: number | null;
  trackIds: number[];
  sortOrder?: number | null;
}

/** A plan given to a member over local days (yyyy-MM-dd, last day included, null = no end). */
export interface MemberPlanResponse {
  id: number;
  gymId: number;
  userId: number;
  plan: PlanResponse;
  validFrom: string;
  validUntil?: string | null;
  capabilities: {canModify: boolean};
}

export interface MemberPlanRequest {
  // Ignored when changing the days
  planId?: number | null;
  validFrom: string;
  validUntil?: string | null;
}

/** The caller's plan in a box and what they used of today's period. */
export interface MyPlanResponse {
  gymId: number;
  plansRequired: boolean;
  current?: MemberPlanResponse | null;
  // Null without limit
  used?: number | null;
  periodFrom?: string | null;
  periodTo?: string | null;
  next?: MemberPlanResponse | null;
}

// --- Attendance (lot G, D298-D299): facts computed by Rigel from the past classes ---

/** Planned (booked) against done (present) over some past classes. */
export interface AttendanceFigures {
  classes: number;
  places: number;
  booked: number;
  present: number;
  absent: number;
  lateCancels: number;
  // Waits that never got a place
  unserved: number;
  fillRate?: number | null;
  presenceRate?: number | null;
}

export interface TrackAttendance {
  trackId: number;
  trackName: string;
  color: TrackColor;
  figures: AttendanceFigures;
}

/** One class time of the week ("the Tuesday 7:00 WOD"). */
export interface SlotTimeAttendance {
  day: 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY';
  startTime: string;
  trackId: number;
  trackName: string;
  figures: AttendanceFigures;
}

export interface WeekAttendance {
  monday: string;
  figures: AttendanceFigures;
}

/** A box's attendance over a period (staff of any role). */
export interface AttendanceStatsResponse {
  from: string;
  to: string;
  totals: AttendanceFigures;
  tracks: TrackAttendance[];
  slotTimes: SlotTimeAttendance[];
  weeks: WeekAttendance[];
}

/** One usable member's attendance over the period; the longest without a class first. */
export interface MemberAttendanceResponse {
  userId: number;
  present: number;
  absent: number;
  lateCancels: number;
  // Last class done in the box, ever
  lastClass?: string | null;
  planName?: string | null;
}

export interface MemberClassResponse {
  slotId: number;
  date: string;
  startTime: string;
  trackName: string;
  status: BookingStatus;
  attendance?: Attendance | null;
  cancelReason?: CancelReason | null;
  lateCancel: boolean;
  excused: boolean;
  started: boolean;
  // Cancelled while only waiting (D312)
  leftWaitlist: boolean;
}

/** A member's planning sheet (staff): recent and coming classes, missed classes. */
export interface MemberPlanningResponse {
  userId: number;
  classes: MemberClassResponse[];
  missed: MissedClassesResponse;
}

/** The caller's attendance in one box, week by week (oldest first). */
export interface MyAttendanceResponse {
  gymId: number;
  weeks: {monday: string; booked: number; present: number; absent: number; lateCancels: number}[];
}
