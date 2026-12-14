import {inject, Injectable} from '@angular/core';
import {HttpClient, HttpContext, HttpParams} from '@angular/common/http';
import {Observable} from 'rxjs';
import {environment} from '../../../../environments/environment';
import {BYPASS_LOADER} from '../../../core/interceptors/loading.interceptor';
import {
  NotificationReadRequest,
  NotificationResponse,
  UnreadCountResponse
} from '../models/notification.model';

/** The caller's in-app notifications (Antares notification centre, D307). Never the global loader. */
@Injectable({providedIn: 'root'})
export class NotificationFeedService {
  private readonly http = inject(HttpClient);
  private readonly context = () => new HttpContext().set(BYPASS_LOADER, true);

  /** A page, newest first; `before` = the last id of the previous page. */
  list(before?: number, limit = 20): Observable<NotificationResponse[]> {
    let params = new HttpParams().set('limit', limit);
    if (before != null) {
      params = params.set('before', before);
    }
    return this.http.get<NotificationResponse[]>(this.buildUrl(), {params, context: this.context()});
  }

  unreadCount(): Observable<UnreadCountResponse> {
    return this.http.get<UnreadCountResponse>(this.buildUrl('/unread-count'), {context: this.context()});
  }

  /** Marks some or all read; answers the unread count left. */
  markRead(request: NotificationReadRequest): Observable<UnreadCountResponse> {
    return this.http.post<UnreadCountResponse>(this.buildUrl('/read'), request, {context: this.context()});
  }

  private buildUrl(path: string = ''): string {
    return `${environment.authUrl}/notifications/me${path}`;
  }
}
