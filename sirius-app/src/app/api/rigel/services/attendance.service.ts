import {inject, Injectable} from '@angular/core';
import {HttpClient, HttpContext, HttpParams} from '@angular/common/http';
import {Observable} from 'rxjs';
import {environment} from '../../../../environments/environment';
import {
  AttendanceStatsResponse, MemberAttendanceResponse, MemberPlanningResponse, MyAttendanceResponse
} from '../models/planning.model';
import {BYPASS_LOADER} from '../../../core/interceptors/loading.interceptor';

/** Attendance of the boxes and of their members (Rigel, lot G, D298-D299): facts only. */
@Injectable({providedIn: 'root'})
export class AttendanceService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = environment.planningUrl;
  private readonly context = () => new HttpContext().set(BYPASS_LOADER, true);

  /** A box's attendance over local days (92 days at most; staff of any role). */
  getStats(gymId: number, from: string, to: string): Observable<AttendanceStatsResponse> {
    return this.http.get<AttendanceStatsResponse>(`${this.baseUrl}/gyms/${gymId}/stats`,
      {params: new HttpParams().set('from', from).set('to', to), context: this.context()});
  }

  /** Each usable member's attendance over the period, the longest without a class first. */
  getMembers(gymId: number, from: string, to: string): Observable<MemberAttendanceResponse[]> {
    return this.http.get<MemberAttendanceResponse[]>(`${this.baseUrl}/gyms/${gymId}/stats/members`,
      {params: new HttpParams().set('from', from).set('to', to), context: this.context()});
  }

  /** A member's planning sheet (staff of any role). */
  getMemberSheet(gymId: number, userId: number): Observable<MemberPlanningResponse> {
    return this.http.get<MemberPlanningResponse>(`${this.baseUrl}/gyms/${gymId}/members/${userId}/planning`,
      {context: this.context()});
  }

  /** The caller's attendance week by week, every box. */
  getMySummary(weeks = 8): Observable<MyAttendanceResponse[]> {
    return this.http.get<MyAttendanceResponse[]>(`${this.baseUrl}/bookings/me/summary`,
      {params: new HttpParams().set('weeks', weeks), context: this.context()});
  }
}
