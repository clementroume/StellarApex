import {inject, Injectable} from '@angular/core';
import {HttpClient, HttpContext} from '@angular/common/http';
import {Observable} from 'rxjs';
import {environment} from '../../../../environments/environment';
import {MemberPlanRequest, MemberPlanResponse, MyPlanResponse, PlanRequest, PlanResponse} from '../models/planning.model';

/**
 * Plans of a physical box and plans given to its members (Rigel, lot G, D294-D295). Every member reads the
 * plans; MANAGE_SETTINGS writes them, MANAGE_MEMBERSHIPS gives them (Rigel decides).
 */
@Injectable({providedIn: 'root'})
export class PlanService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = environment.planningUrl;

  getPlans(gymId: number, context?: HttpContext): Observable<PlanResponse[]> {
    return this.http.get<PlanResponse[]>(`${this.baseUrl}/gyms/${gymId}/plans`, {context});
  }

  createPlan(gymId: number, request: PlanRequest): Observable<PlanResponse> {
    return this.http.post<PlanResponse>(`${this.baseUrl}/gyms/${gymId}/plans`, request);
  }

  updatePlan(id: number, request: PlanRequest): Observable<PlanResponse> {
    return this.http.put<PlanResponse>(`${this.baseUrl}/plans/${id}`, request);
  }

  /** Deletes a plan never given, archives one given (the members keep it). */
  deletePlan(id: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/plans/${id}`);
  }

  /** The plans holding today in a box (staff). */
  getCurrentMemberPlans(gymId: number, context?: HttpContext): Observable<MemberPlanResponse[]> {
    return this.http.get<MemberPlanResponse[]>(`${this.baseUrl}/gyms/${gymId}/member-plans`, {context});
  }

  /** A member's plans in a box, latest first (the member, staff). */
  getMemberPlans(gymId: number, userId: number): Observable<MemberPlanResponse[]> {
    return this.http.get<MemberPlanResponse[]>(`${this.baseUrl}/gyms/${gymId}/members/${userId}/plans`);
  }

  give(gymId: number, userId: number, request: MemberPlanRequest): Observable<MemberPlanResponse> {
    return this.http.post<MemberPlanResponse>(`${this.baseUrl}/gyms/${gymId}/members/${userId}/plans`, request);
  }

  /** New days of a plan given (closing it = its last day). */
  changeDays(id: number, request: MemberPlanRequest): Observable<MemberPlanResponse> {
    return this.http.put<MemberPlanResponse>(`${this.baseUrl}/member-plans/${id}`, request);
  }

  deleteMemberPlan(id: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/member-plans/${id}`);
  }

  /** The caller's plans, every box, with what they used of today's period. */
  getMyPlans(context?: HttpContext): Observable<MyPlanResponse[]> {
    return this.http.get<MyPlanResponse[]>(`${this.baseUrl}/me/plans`, {context});
  }
}
