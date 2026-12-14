import {TestBed} from '@angular/core/testing';
import {of} from 'rxjs';
import {describe, expect, it, vi} from 'vitest';
import {MemberNames} from './member-names';
import {UserService} from '../../api/antares/services/user.service';

describe('MemberNames', () => {
  it('asks each id once and keeps the names Antares returns', () => {
    const getDisplayNames = vi.fn().mockName('UserService.getDisplayNames').mockReturnValue(of([{id: 8, displayName: 'Léa C.'}]));
    TestBed.configureTestingModule({providers: [MemberNames, {provide: UserService, useValue: {getDisplayNames}}]});
    const names = TestBed.inject(MemberNames);
    names.ensure([8, 9, 8, null]);
    names.ensure([8, 9]);
    expect(getDisplayNames).toHaveBeenCalledTimes(1);
    expect(getDisplayNames).toHaveBeenCalledWith([8, 9]);
    expect(names.nameOf(8)).toBe('Léa C.');
    expect(names.nameOf(9)).toBeNull();
    names.remember([{id: 12, displayName: 'Tom B.'}]);
    names.ensure([12]);
    expect(getDisplayNames).toHaveBeenCalledTimes(1);
    expect(names.nameOf(12)).toBe('Tom B.');
  });
});
