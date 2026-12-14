import {inject, Injectable, signal} from '@angular/core';
import {UserService} from '../../api/antares/services/user.service';

/**
 * Names of the members a planning screen shows (coaches, booked members), asked to Antares once
 * per id: Antares only returns the names the user may see. Provided by each planning component.
 */
@Injectable()
export class MemberNames {
  // --- INJECTIONS ---
  private readonly userService = inject(UserService);

  // --- STATE (SIGNALS & VARIABLES) ---
  private readonly names = signal<ReadonlyMap<number, string>>(new Map());
  private readonly asked = new Set<number>();

  // --- ACTIONS & EVENTS ---
  /** Asks the names not asked yet (at most 100 per call, as Antares takes). */
  ensure(ids: (number | null | undefined)[]): void {
    const missing = [...new Set(ids.filter((id): id is number => id != null && !this.asked.has(id)))];
    for (let i = 0; i < missing.length; i += 100) {
      const batch = missing.slice(i, i + 100);
      batch.forEach(id => this.asked.add(id));
      this.userService.getDisplayNames(batch).subscribe({
        next: found => this.names.update(map => {
          const next = new Map(map);
          found.forEach(n => next.set(n.id, n.displayName));
          return next;
        }),
        error: () => batch.forEach(id => this.asked.delete(id))
      });
    }
  }

  /** Known names, set by hand (e.g. from a members list). */
  remember(entries: {id: number; displayName: string}[]): void {
    entries.forEach(e => this.asked.add(e.id));
    this.names.update(map => {
      const next = new Map(map);
      entries.forEach(e => next.set(e.id, e.displayName));
      return next;
    });
  }

  /** A member's name, or null while unknown (or hidden by Antares). */
  nameOf(id: number | null | undefined): string | null {
    return id == null ? null : this.names().get(id) ?? null;
  }
}
