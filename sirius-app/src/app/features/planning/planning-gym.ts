import {computed, inject, Signal, signal} from '@angular/core';
import {MembershipSummary, Permission} from '../../api/antares/models/membership.model';
import {AccessService} from '../../core/services/access.service';
import {DisplayGymService} from '../../core/services/display-gym.service';
import {planningBoxes} from './planning.utils';

export interface PlanningGymSelection {
  /** Physical boxes the page may show (with the permission, when one is asked). */
  candidates: Signal<MembershipSummary[]>;
  /** The box shown: the one picked here, else the displayed one when it is a candidate, else the first. */
  gymId: Signal<number | null>;
  select(gymId: number): void;
}

/**
 * Which box a planning page shows (physical boxes only, D261). Follows the display selector
 * (D7); never sent as an "active gym": the gym id is part of each request. Call in an injection context.
 *
 * @param permission Permission the page needs on the box ('STAFF': any staff role), or none for every member.
 */
export function planningGymSelection(permission?: Permission | 'STAFF'): PlanningGymSelection {
  const accessService = inject(AccessService);
  const displayGymService = inject(DisplayGymService);
  const picked = signal<number | null>(null);
  const candidates = computed(() => planningBoxes(
    permission === 'STAFF' ? accessService.staffGyms()
      : permission ? accessService.gymsWithPermission(permission) : accessService.memberships()));
  const gymId = computed(() => {
    const ids = candidates().map(m => m.gymId);
    const choice = picked();
    if (choice !== null && ids.includes(choice)) return choice;
    const displayed = displayGymService.gymId();
    if (displayed !== null && ids.includes(displayed)) return displayed;
    return ids[0] ?? null;
  });
  return {candidates, gymId, select: (id: number) => picked.set(id)};
}
