import {inject, Injectable} from '@angular/core';
import {HttpClient, HttpContext} from '@angular/common/http';
import {Observable} from 'rxjs';
import {environment} from '../../../../environments/environment';
import {BalanceExclusion, ReadableTextsCheck, UncountedLine, WeeklyBalance} from '../models/balance.model';

/**
 * The athlete's weekly balance (Aldebaran `/balance`, lot D): only one's own; plus the checks of the
 * line texts the balance reads (D121).
 */
@Injectable({providedIn: 'root'})
export class BalanceService {
  private readonly http = inject(HttpClient);

  /**
   * The current user's balance of a week.
   *
   * @param weekStart Monday of the week, in the athlete's local calendar (yyyy-MM-dd).
   */
  getMyBalance(weekStart: string, context?: HttpContext): Observable<WeeklyBalance> {
    return this.http.get<WeeklyBalance>(`${environment.trainingUrl}/balance/me`, {params: {week: weekStart}, context});
  }

  /**
   * Whether the balance reads each text of a WOD line as that WOD counts it (D121): the WOD form
   * warns, never blocks.
   *
   * @param check The texts of the lines, in order, and the WOD's format, score type, ladder and N RM.
   * @return One flag per text; a blank text is readable (its measures count).
   */
  readableTexts(check: ReadableTextsCheck, context?: HttpContext): Observable<boolean[]> {
    return this.http.post<boolean[]>(`${environment.trainingUrl}/balance/readable-texts`, check, {context});
  }

  /**
   * Marks every stored week to rebuild and rebuilds every record after a catalog or rules change
   * (platform admins).
   */
  recomputeAll(): Observable<void> {
    return this.http.post<void>(`${environment.trainingUrl}/balance/recompute`, {});
  }

  /** Every WOD line that counts nothing in the balance (platform admins). */
  getUncountedLines(): Observable<UncountedLine[]> {
    return this.http.get<UncountedLine[]>(`${environment.trainingUrl}/balance/uncounted-lines`);
  }

  /** Validates a line of the control as counting nothing on purpose, with a note (platform admins, D316). */
  excludeLine(wodMovementId: number, note: string): Observable<BalanceExclusion> {
    return this.http.put<BalanceExclusion>(
      `${environment.trainingUrl}/balance/uncounted-lines/${wodMovementId}/exclusion`, {note});
  }

  /** Withdraws the validation of a line: it is to be checked again (platform admins). */
  includeLine(wodMovementId: number): Observable<void> {
    return this.http.delete<void>(`${environment.trainingUrl}/balance/uncounted-lines/${wodMovementId}/exclusion`);
  }
}
