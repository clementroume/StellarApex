import {describe, expect, it} from 'vitest';
import {planLimit, planTrackNames} from './plan.utils';
import {TrackResponse} from '../../../api/rigel/models/planning.model';

describe('plan.utils', () => {
  it('names the limit of each kind of plan', () => {
    expect(planLimit({kind: 'WEEKLY', maxBookings: 3})).toEqual({key: 'PLANNING.PLANS.LIMIT.WEEKLY', params: {count: 3}});
    expect(planLimit({kind: 'UNLIMITED', maxBookings: null}).key).toBe('PLANNING.PLANS.LIMIT.UNLIMITED');
  });

  it('lists the tracks a plan opens, none meaning all', () => {
    const tracks = [{id: 1, name: 'WOD'}, {id: 2, name: 'Haltéro'}] as TrackResponse[];
    expect(planTrackNames({trackIds: []}, tracks)).toBeNull();
    expect(planTrackNames({trackIds: [2]}, tracks)).toBe('Haltéro');
  });
});
