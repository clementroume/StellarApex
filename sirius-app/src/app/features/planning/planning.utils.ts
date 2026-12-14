import {MembershipSummary} from '../../api/antares/models/membership.model';
import {Discipline} from '../../api/aldebaran/models/session.model';
import {BookingRefusal, SlotResponse, TrackColor} from '../../api/rigel/models/planning.model';

/** Theme utility drawing each track colour (no hard-coded colour: the palette decides). */
const TRACK_DOT: Record<TrackColor, string> = {
  BLUE: 'bg-primary',
  GREEN: 'bg-accent',
  AMBER: 'bg-chrono',
  RED: 'bg-destructive',
  VIOLET: 'bg-secondary',
  TEAL: 'bg-warning'
};

export function trackDotClass(color: TrackColor | null | undefined): string {
  return TRACK_DOT[color ?? 'BLUE'];
}

/** "07:00" from a local time "07:00:00". */
export function hhmm(time: string | null | undefined): string {
  return (time ?? '').slice(0, 5);
}

/** Local end time of a class ("08:00"), from its start and duration. */
export function endTime(slot: Pick<SlotResponse, 'startTime' | 'durationMinutes'>): string {
  const [h, m] = hhmm(slot.startTime).split(':').map(Number);
  const total = (h * 60 + m + slot.durationMinutes) % (24 * 60);
  return `${String(Math.floor(total / 60)).padStart(2, '0')}:${String(total % 60).padStart(2, '0')}`;
}

/** Physical boxes among the memberships: the planning exists for boxes only (D261). */
/**
 * Local time of the box when cancelling stops being free (D291), from the class's local start and
 * the instants Rigel sent (never the device's zone); `dayBefore` when it falls the day before.
 */
export function deadlineTime(slot: Pick<SlotResponse, 'startTime' | 'startsAt' | 'cancellationDeadline'>):
  {time: string; dayBefore: boolean} | null {
  if (!slot.cancellationDeadline) return null;
  const before = Math.round((Date.parse(slot.startsAt) - Date.parse(slot.cancellationDeadline)) / 60000);
  const [h, m] = hhmm(slot.startTime).split(':').map(Number);
  let total = h * 60 + m - before;
  let dayBefore = false;
  while (total < 0) {
    total += 24 * 60;
    dayBefore = true;
  }
  return {time: `${String(Math.floor(total / 60)).padStart(2, '0')}:${String(total % 60).padStart(2, '0')}`, dayBefore};
}

/** Refusals of a member's plan (lot G, D294), shown with their own message. */
export const PLAN_REFUSALS: BookingRefusal[] = ['NO_PLAN', 'TRACK_NOT_IN_PLAN', 'QUOTA_REACHED'];

/** The plan refusal of a class for the caller, or null. */
export function planRefusal(slot: Pick<SlotResponse, 'bookingRefusal'>): BookingRefusal | null {
  return slot.bookingRefusal && PLAN_REFUSALS.includes(slot.bookingRefusal) ? slot.bookingRefusal : null;
}

export function planningBoxes(memberships: MembershipSummary[]): MembershipSummary[] {
  return memberships.filter(m => !m.gymProgramming);
}

/** Classes in time order (start, then track order). */
export function sortSlots(slots: SlotResponse[]): SlotResponse[] {
  return [...slots].sort((a, b) =>
    a.startsAt.localeCompare(b.startsAt) || a.track.sortOrder - b.track.sortOrder || a.id - b.id);
}

/** ISO day of week (1 = Monday) of a local day "yyyy-MM-dd". */
export function isoDayOfWeek(day: string): number {
  const [y, m, d] = day.split('-').map(Number);
  const dow = new Date(Date.UTC(y, m - 1, d)).getUTCDay();
  return dow === 0 ? 7 : dow;
}

/** Disciplines a track may take (Aldebaran's `Discipline`, copied by Rigel). */
export const DISCIPLINES: Discipline[] = ['CROSSFIT', 'WEIGHTLIFTING', 'STRENGTH', 'GYMNASTICS', 'ENDURANCE', 'HYROX',
  'MOBILITY', 'BODYBUILDING', 'STRONGMAN', 'OTHER'];
