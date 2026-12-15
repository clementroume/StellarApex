import {ComponentFixture, TestBed} from '@angular/core/testing';
import {signal} from '@angular/core';
import {provideRouter} from '@angular/router';
import {provideTranslateService} from '@ngx-translate/core';
import {provideIcons} from '@ng-icons/core';
import {of, throwError} from 'rxjs';
import {beforeEach, describe, expect, it, vi} from 'vitest';
import {NextClassCardComponent} from './next-class-card.component';
import {APP_ICONS} from '../../../app.config';
import {SlotService} from '../../../api/rigel/services/slot.service';
import {UserService} from '../../../api/antares/services/user.service';
import {AccessService} from '../../../core/services/access.service';
import {MembershipSummary} from '../../../api/antares/models/membership.model';
import {box, slot} from '../planning.testing';

describe('NextClassCardComponent', () => {
  let fixture: ComponentFixture<NextClassCardComponent>;
  const slotService = {getNext: vi.fn().mockName('SlotService.getNext')};
  const memberships = signal<MembershipSummary[]>([]);

  const init = () => {
    fixture = TestBed.createComponent(NextClassCardComponent);
    fixture.detectChanges();
  };
  const text = (): string => fixture.nativeElement.textContent;

  beforeEach(async () => {
    vi.clearAllMocks();
    memberships.set([box()]);
    await TestBed.configureTestingModule({
      imports: [NextClassCardComponent],
      providers: [provideRouter([]), provideTranslateService(), provideIcons(APP_ICONS),
        {provide: SlotService, useValue: slotService},
        {provide: UserService, useValue: {getDisplayNames: vi.fn().mockReturnValue(of([{id: 8, displayName: 'Léa C.'}]))}},
        {provide: AccessService, useValue: {memberships}}]
    }).compileComponents();
  });

  it('shows the next class booked with its box, coach and free cancellation time', () => {
    slotService.getNext.mockReturnValue(of(slot({startsAt: '2026-12-14T06:00:00Z', cancellationDeadline: '2026-12-14T04:00:00Z',
      myBooking: {userId: 3, status: 'BOOKED', source: 'ATHLETE', presumedPresent: false, lateCancel: false, excused: false, leftWaitlist: false}})));
    init();
    expect(text()).toContain('TODAY.NEXT_CLASS.TITLE');
    expect(text()).toContain('Spartacus');
    expect(text()).toContain('Léa C.');
    expect(text()).toContain('TODAY.NEXT_CLASS.FREE_UNTIL');
    expect(text()).toContain('PLANNING.BOOKED');
  });

  it('shows a waited class with its rank, and a link to book without any', () => {
    slotService.getNext.mockReturnValue(of(slot({myBooking: {userId: 3, status: 'WAITLISTED', source: 'ATHLETE',
      presumedPresent: false, waitlistPosition: 2, lateCancel: false, excused: false, leftWaitlist: false}})));
    init();
    expect(text()).toContain('PLANNING.WAITLIST.POSITION');
    slotService.getNext.mockReturnValue(of(null));
    init();
    expect(text()).toContain('TODAY.NEXT_CLASS.BOOK');
  });

  it('stays quiet on a Rigel failure and shows nothing to a member of programs only', () => {
    slotService.getNext.mockReturnValue(throwError(() => new Error('down')));
    init();
    expect(text()).toContain('TODAY.NEXT_CLASS.EMPTY');
    memberships.set([box({gymProgramming: true})]);
    slotService.getNext.mockClear();
    init();
    expect(slotService.getNext).not.toHaveBeenCalled();
    expect(text().trim()).toBe('');
  });

  it('loads once the memberships arrive after the card is built', () => {
    memberships.set([]);
    slotService.getNext.mockReturnValue(of(null));
    init();
    expect(slotService.getNext).not.toHaveBeenCalled();
    memberships.set([box()]);
    fixture.detectChanges();
    expect(slotService.getNext).toHaveBeenCalledTimes(1);
    expect(text()).toContain('TODAY.NEXT_CLASS.BOOK');
  });
});
