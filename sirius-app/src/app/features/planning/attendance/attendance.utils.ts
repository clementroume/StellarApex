import {AttendanceFigures} from '../../../api/rigel/models/planning.model';

/** A rate as a whole percentage, or a dash without a rate. */
export function percent(rate: number | null | undefined): string {
  return rate === null || rate === undefined ? '–' : `${Math.round(rate * 100)} %`;
}

/** Width of a bar for a rate, bounded to 0-100 %. */
export function barWidth(rate: number | null | undefined): string {
  return `${Math.max(0, Math.min(100, Math.round((rate ?? 0) * 100)))}%`;
}

/** Days between two local days (yyyy-MM-dd), never negative. */
export function daysBetween(from: string, to: string): number {
  const ms = Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`);
  return Math.max(0, Math.round(ms / 86_400_000));
}

/** Whether some classes were held (otherwise the figures are all zero). */
export function hasClasses(figures: AttendanceFigures | null | undefined): boolean {
  return !!figures && figures.classes > 0;
}

const WEEK_DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];

/** A day of the week ("MONDAY") written in the language shown ("lundi", "Monday"). */
export function weekdayName(day: string, lang: string): string {
  const index = Math.max(0, WEEK_DAYS.indexOf(day));
  // 2024-01-01 was a Monday
  return new Date(Date.UTC(2024, 0, 1 + index)).toLocaleDateString(lang, {weekday: 'long', timeZone: 'UTC'});
}
