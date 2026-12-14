import {inject, Injectable} from '@angular/core';
import {HttpClient, HttpContext, HttpParams} from '@angular/common/http';
import {Observable, Subject} from 'rxjs';
import {environment} from '../../../../environments/environment';
import {
  Attendance, SessionLinkRequest, SlotDetailResponse, SlotRequest, SlotResponse, SlotUpdateRequest
} from '../models/planning.model';

/** Dated classes and bookings of the boxes (Rigel, lot F). Rigel decides every right. */
@Injectable({providedIn: 'root'})
export class SlotService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = environment.planningUrl;
  private readonly refresh = new Subject<void>();
  /** Emits after a booking or class change, so lists reload. */
  readonly refreshNeeded$ = this.refresh.asObservable();

  notifyRefresh(): void {
    this.refresh.next();
  }

  /** Classes of a box over local days (31 days at most). */
  getSlots(gymId: number, from: string, to: string, context?: HttpContext): Observable<SlotResponse[]> {
    return this.http.get<SlotResponse[]>(`${this.baseUrl}/gyms/${gymId}/slots`,
      {params: new HttpParams().set('from', from).set('to', to), context});
  }

  /** A class; `bookings` lists who is booked for staff only. */
  getSlot(id: number, context?: HttpContext): Observable<SlotDetailResponse> {
    return this.http.get<SlotDetailResponse>(`${this.baseUrl}/slots/${id}`, {context});
  }

  /** Adds a one-off class (MANAGE_SCHEDULE). */
  createSlot(gymId: number, request: SlotRequest): Observable<SlotResponse> {
    return this.http.post<SlotResponse>(`${this.baseUrl}/gyms/${gymId}/slots`, request);
  }

  updateSlot(id: number, request: SlotUpdateRequest): Observable<SlotResponse> {
    return this.http.patch<SlotResponse>(`${this.baseUrl}/slots/${id}`, request);
  }

  /** Cancels a class before it starts; its bookings are cancelled with it. */
  cancelSlot(id: number, note: string | null): Observable<SlotResponse> {
    return this.http.post<SlotResponse>(`${this.baseUrl}/slots/${id}/cancel`, {note});
  }

  /** Deletes a one-off class without booking. */
  deleteSlot(id: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/slots/${id}`);
  }

  /** Links a class to a session by hand (WOD_WRITE), or gives it back to the automatic link. */
  linkSession(id: number, request: SessionLinkRequest): Observable<SlotResponse> {
    return this.http.put<SlotResponse>(`${this.baseUrl}/slots/${id}/session`, request);
  }

  /** Books a class: for oneself without `userId`, for a member when staff. */
  book(id: number, userId?: number): Observable<SlotDetailResponse> {
    return this.http.post<SlotDetailResponse>(`${this.baseUrl}/slots/${id}/bookings`, userId ? {userId} : {});
  }

  cancelBooking(id: number, userId: number): Observable<SlotDetailResponse> {
    return this.http.delete<SlotDetailResponse>(`${this.baseUrl}/slots/${id}/bookings/${userId}`);
  }

  setAttendance(id: number, userId: number, attendance: Attendance): Observable<SlotDetailResponse> {
    return this.http.put<SlotDetailResponse>(`${this.baseUrl}/slots/${id}/bookings/${userId}/attendance`, {attendance});
  }

  /** The caller's classes over local days (31 days at most), every box. */
  getMyBookings(from: string, to: string, context?: HttpContext): Observable<SlotResponse[]> {
    return this.http.get<SlotResponse[]>(`${this.baseUrl}/bookings/me`,
      {params: new HttpParams().set('from', from).set('to', to), context});
  }
}
