import {TestBed} from '@angular/core/testing';
import {provideRouter} from '@angular/router';
import {provideTranslateService} from '@ngx-translate/core';
import {of, throwError} from 'rxjs';
import {UncountedLine} from '../../../api/aldebaran/models/balance.model';
import {BalanceService} from '../../../api/aldebaran/services/balance.service';
import {NotificationService} from '../../../core/services/notification.service';
import {AdminBalanceComponent} from './admin-balance.component';

const line = (wodId: number, reason: UncountedLine['reason'], standalone = true, excluded = false): UncountedLine => ({
  wodMovementId: wodId * 10, wodId, wodTitle: `WOD ${wodId}`, isPublic: wodId === 1, standalone, orderIndex: 1, movementName: 'Burpee',
  repsScheme: reason === 'UNREADABLE' ? '10 each side' : null, reason,
  exclusion: excluded ? {note: 'On purpose', at: '2026-12-15T10:00:00Z'} : null
});

describe('AdminBalanceComponent', () => {
  const recomputeAll = vi.fn(() => of(undefined));
  const excludeLine = vi.fn((_id: number, note: string) => of({note, at: '2026-12-15T10:00:00Z'}));
  const includeLine = vi.fn(() => of(undefined));
  const showSuccess = vi.fn();

  async function create(response: unknown) {
    await TestBed.configureTestingModule({
      imports: [AdminBalanceComponent],
      providers: [provideRouter([]), provideTranslateService(), {provide: BalanceService, useValue: {getUncountedLines: () => response, recomputeAll, excludeLine, includeLine}},
        {provide: NotificationService, useValue: {showSuccess, showError: vi.fn()}}]
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminBalanceComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('lists the uncounted lines, counts them per reason and filters', async () => {
    const fixture = await create(of([line(1, 'UNREADABLE'), line(2, 'NO_SET_VALUE'), line(3, 'UNREADABLE', false)]));
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelectorAll('[data-slot="uncounted-line"]')).toHaveLength(3);
    expect(fixture.componentInstance.counts()).toEqual({UNREADABLE: 2, NO_SET_VALUE: 1});
    expect(el.querySelectorAll('a[href="/wods/1"]')).toHaveLength(1);
    expect(el.querySelector('a[href="/wods/3"]')).toBeNull();
    fixture.componentInstance.pickReason('NO_SET_VALUE');
    fixture.detectChanges();
    expect(el.querySelectorAll('[data-slot="uncounted-line"]')).toHaveLength(1);
    fixture.componentInstance.pickReason('NO_SET_VALUE');
    expect(fixture.componentInstance.shown()).toHaveLength(3);
  });

  it('says when every line counts', async () => {
    const fixture = await create(of([]));
    expect(fixture.nativeElement.querySelector('[data-slot="balance-all-counted"]')).not.toBeNull();
  });

  it('says so when the control cannot be loaded', async () => {
    const fixture = await create(throwError(() => new Error('down')));
    expect(fixture.nativeElement.textContent).toContain('ADMIN.BALANCE.LOAD_ERROR');
  });

  it('asks every balance to be rebuilt', async () => {
    const fixture = await create(of([]));
    (fixture.nativeElement.querySelector('[data-slot="balance-recompute"]') as HTMLButtonElement).click();
    expect(recomputeAll).toHaveBeenCalled();
    expect(showSuccess).toHaveBeenCalledWith('ADMIN.BALANCE.RECOMPUTED');
  });

  it('validates an exclusion with a note: it leaves the lines to check and their counts', async () => {
    const fixture = await create(of([line(1, 'UNREADABLE'), line(2, 'NO_SET_VALUE')]));
    const el = fixture.nativeElement as HTMLElement;
    (el.querySelector('[data-slot="exclusion-start"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    const save = el.querySelector('[data-slot="exclusion-save"]') as HTMLButtonElement;
    expect(save.disabled).toBe(true);
    const note = el.querySelector('[data-slot="exclusion-note"]') as HTMLTextAreaElement;
    note.value = '  Counted by the complex ';
    note.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    save.click();
    fixture.detectChanges();
    expect(excludeLine).toHaveBeenCalledWith(10, 'Counted by the complex');
    expect(el.querySelectorAll('[data-slot="uncounted-line"]')).toHaveLength(1);
    expect(fixture.componentInstance.counts()).toEqual({UNREADABLE: 0, NO_SET_VALUE: 1});
    expect(el.querySelectorAll('[data-slot="excluded-line"]')).toHaveLength(1);
    expect(showSuccess).toHaveBeenCalledWith('ADMIN.BALANCE.EXCLUDED');
  });

  it('withdraws an exclusion: the line is to check again', async () => {
    const fixture = await create(of([line(1, 'UNREADABLE', true, true)]));
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('[data-slot="balance-all-reviewed"]')).not.toBeNull();
    (el.querySelector('[data-slot="exclusion-withdraw"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(includeLine).toHaveBeenCalledWith(10);
    expect(el.querySelectorAll('[data-slot="uncounted-line"]')).toHaveLength(1);
    expect(el.querySelector('[data-slot="balance-exclusions"]')).toBeNull();
  });
});
