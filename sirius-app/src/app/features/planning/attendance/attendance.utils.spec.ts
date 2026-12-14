import {barWidth, daysBetween, hasClasses, percent, weekdayName} from './attendance.utils';

describe('attendance utils', () => {
  it('writes rates as percentages', () => {
    expect(percent(0.456)).toBe('46 %');
    expect(percent(null)).toBe('–');
    expect(barWidth(1.2)).toBe('100%');
    expect(barWidth(undefined)).toBe('0%');
  });

  it('counts days and held classes', () => {
    expect(daysBetween('2026-12-01', '2026-12-14')).toBe(13);
    expect(daysBetween('2026-12-14', '2026-12-01')).toBe(0);
    expect(hasClasses(null)).toBe(false);
    expect(hasClasses({classes: 2} as never)).toBe(true);
  });

  it('names the days of the week', () => {
    expect(weekdayName('WEDNESDAY', 'en')).toBe('Wednesday');
    expect(weekdayName('SUNDAY', 'fr')).toBe('dimanche');
  });
});
