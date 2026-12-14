import {MembershipSummary} from '../../api/antares/models/membership.model';
import {SlotCapabilities, SlotResponse, TrackResponse} from '../../api/rigel/models/planning.model';

/** Test data shared by the planning specs. */
export const track = (over: Partial<TrackResponse> = {}): TrackResponse => ({
  id: 1, gymId: 4, name: 'WOD', sessionType: 'WOD', discipline: 'CROSSFIT', color: 'BLUE', sortOrder: 0,
  capabilities: {canModify: false}, ...over
});

const NO_CAPS: SlotCapabilities = {canBook: false, canCancelBooking: false, canManage: false, canTakeAttendance: false, canLink: false,
  canJoinWaitlist: false, canLeaveWaitlist: false, cancelIsLate: false};

export const slot = (over: Partial<SlotResponse> & {caps?: Partial<SlotCapabilities>} = {}): SlotResponse => {
  const {caps, ...rest} = over;
  return {
    id: 10, gymId: 4, track: track(), recurringSlotId: 3, date: '2026-12-14', startTime: '07:00:00',
    startsAt: '2026-12-14T06:00:00Z', endsAt: '2026-12-14T07:00:00Z', durationMinutes: 60, capacity: 14, booked: 3,
    coachId: 8, status: 'SCHEDULED', note: null, sessionId: null, sessionLink: 'NONE', sessionTitle: null, started: false,
    bookingOpensOn: '2026-12-07', bookingOpensAt: '2026-12-06T23:00:00Z', cancellationDeadline: null, waitlisted: 0,
    bookingRefusal: null, myBooking: null, capabilities: {...NO_CAPS, ...caps}, ...rest
  };
};

export const box = (over: Partial<MembershipSummary> = {}): MembershipSummary => ({
  gymId: 4, gymName: 'Spartacus', gymStatus: 'ACTIVE', gymRole: 'ATHLETE', status: 'ACTIVE', permissions: [],
  gymProgramming: false, usable: true, ...over
});
