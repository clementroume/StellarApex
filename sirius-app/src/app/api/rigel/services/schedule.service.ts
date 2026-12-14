import {inject, Injectable} from '@angular/core';
import {HttpClient, HttpContext, HttpParams} from '@angular/common/http';
import {Observable} from 'rxjs';
import {environment} from '../../../../environments/environment';
import {
  PlanningSettingsRequest, PlanningSettingsResponse, RecurringSlotRequest, RecurringSlotResponse, TrackRequest, TrackResponse
} from '../models/planning.model';

/**
 * The planning frame of a physical box (Rigel, lot F): tracks, recurring week and settings.
 * Members read; writes need MANAGE_SCHEDULE (Rigel decides).
 */
@Injectable({providedIn: 'root'})
export class ScheduleService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = environment.planningUrl;

  getTracks(gymId: number, context?: HttpContext): Observable<TrackResponse[]> {
    return this.http.get<TrackResponse[]>(`${this.baseUrl}/gyms/${gymId}/tracks`, {context});
  }

  createTrack(gymId: number, request: TrackRequest): Observable<TrackResponse> {
    return this.http.post<TrackResponse>(`${this.baseUrl}/gyms/${gymId}/tracks`, request);
  }

  updateTrack(id: number, request: TrackRequest): Observable<TrackResponse> {
    return this.http.put<TrackResponse>(`${this.baseUrl}/tracks/${id}`, request);
  }

  /** Archives a track (409 while the recurring week still uses it). */
  archiveTrack(id: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/tracks/${id}`);
  }

  getRecurringSlots(gymId: number, context?: HttpContext): Observable<RecurringSlotResponse[]> {
    return this.http.get<RecurringSlotResponse[]>(`${this.baseUrl}/gyms/${gymId}/recurring-slots`, {context});
  }

  createRecurringSlot(gymId: number, request: RecurringSlotRequest): Observable<RecurringSlotResponse> {
    return this.http.post<RecurringSlotResponse>(`${this.baseUrl}/gyms/${gymId}/recurring-slots`, request);
  }

  /**
   * Changes a class of the recurring week from a day: booked classes keep their members.
   *
   * @param id The row.
   * @param request The new values.
   * @param from First day changed (yyyy-MM-dd).
   */
  updateRecurringSlot(id: number, request: RecurringSlotRequest, from: string): Observable<RecurringSlotResponse> {
    return this.http.put<RecurringSlotResponse>(`${this.baseUrl}/recurring-slots/${id}`, request,
      {params: new HttpParams().set('from', from)});
  }

  /** Removes a class from the recurring week from a day: booked classes are cancelled, the others deleted. */
  deleteRecurringSlot(id: number, from: string): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/recurring-slots/${id}`, {params: new HttpParams().set('from', from)});
  }

  getSettings(gymId: number): Observable<PlanningSettingsResponse> {
    return this.http.get<PlanningSettingsResponse>(`${this.baseUrl}/gyms/${gymId}/settings`);
  }

  updateSettings(gymId: number, request: PlanningSettingsRequest): Observable<PlanningSettingsResponse> {
    return this.http.put<PlanningSettingsResponse>(`${this.baseUrl}/gyms/${gymId}/settings`, request);
  }
}
