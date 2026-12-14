import {describe, expect, it} from 'vitest';
import {deadlineTime, endTime, hhmm, isoDayOfWeek, planningBoxes, sortSlots, trackDotClass} from './planning.utils';
import {box, slot, track} from './planning.testing';

describe('planning utils', () => {
  it('writes local times and the end of a class', () => {
    expect(hhmm('07:30:00')).toBe('07:30');
    expect(endTime({startTime: '07:30:00', durationMinutes: 60})).toBe('08:30');
    expect(endTime({startTime: '23:30:00', durationMinutes: 45})).toBe('00:15');
  });

  it('keeps physical boxes only (D261)', () => {
    expect(planningBoxes([box(), box({gymId: 5, gymProgramming: true})]).map(m => m.gymId)).toEqual([4]);
  });

  it('sorts classes by start, then track order', () => {
    const a = slot({id: 1, startsAt: '2026-12-14T17:00:00Z', track: track({sortOrder: 1})});
    const b = slot({id: 2, startsAt: '2026-12-14T17:00:00Z', track: track({sortOrder: 0})});
    const c = slot({id: 3, startsAt: '2026-12-14T06:00:00Z'});
    expect(sortSlots([a, b, c]).map(s => s.id)).toEqual([3, 2, 1]);
  });

  it('gives the ISO day of week and a theme colour per track', () => {
    expect(isoDayOfWeek('2026-12-14')).toBe(1);
    expect(isoDayOfWeek('2026-12-20')).toBe(7);
    expect(trackDotClass('GREEN')).toBe('bg-accent');
  });

  it('gives the free cancellation time in the local time of the box (D291)', () => {
    const base = {startTime: '18:00:00', startsAt: '2026-12-14T17:00:00Z'};
    expect(deadlineTime({...base, cancellationDeadline: null})).toBeNull();
    expect(deadlineTime({...base, cancellationDeadline: '2026-12-14T15:00:00Z'})).toEqual({time: '16:00', dayBefore: false});
    expect(deadlineTime({startTime: '07:00:00', startsAt: '2026-12-14T06:00:00Z', cancellationDeadline: '2026-12-13T18:00:00Z'}))
      .toEqual({time: '19:00', dayBefore: true});
  });
});
