import {HttpErrorResponse, HttpHandlerFn, HttpInterceptorFn, HttpRequest} from '@angular/common/http';
import {inject, Injector} from '@angular/core';
import {catchError, switchMap, throwError} from 'rxjs';
import {environment} from '../../../environments/environment';
import {AuthService} from '../../api/antares/services/auth.service';
import {SUPPORT_SESSION_EXPIRED} from '../../api/antares/models/support.model';
import {SupportSessionService} from '../services/support-session.service';

const CSRF_INVALID = 'CSRF_INVALID';

const isSupportSessionExpired = (error: HttpErrorResponse): boolean =>
  error.status === 401 && error.error?.code === SUPPORT_SESSION_EXPIRED;

const API_URLS = [environment.authUrl, environment.trainingUrl, environment.planningUrl];
const isApiUrl = (url: string): boolean => API_URLS.some(api => url.startsWith(api));
const isAuthUrl = (url: string): boolean => url.startsWith(`${environment.authUrl}/auth/`);

export const authInterceptor: HttpInterceptorFn = (req: HttpRequest<unknown>, next: HttpHandlerFn) => {
  const authService = inject(AuthService);
  // Resolved lazily: SupportSessionService depends on TranslateService, whose translation loading
  // goes through this interceptor (eager injection is a circular dependency, NG0200).
  const injector = inject(Injector);

  // Clone the request to add 'withCredentials: true' if it targets the API.
  const authorizedReq = isApiUrl(req.url)
    ? req.clone({withCredentials: true})
    : req;

  // An expired support session must never be refreshed into the admin identity: reset instead. Also
  // checked on a retried request: the access token of the admin may expire together with the session.
  const send = () => next(authorizedReq).pipe(
    catchError((error: HttpErrorResponse) => {
      if (isSupportSessionExpired(error)) injector.get(SupportSessionService).handleExpired();
      return throwError(() => error);
    })
  );

  return send().pipe(
    catchError((error: HttpErrorResponse) => {
      // Rejected XSRF token (stale or missing cookie): fetch one and retry once. Never a logout.
      if (error.status === 403 && error.error?.code === CSRF_INVALID && req.url.startsWith(environment.authUrl)) {
        // The retry is not caught here again: a second rejection goes to the caller.
        return authService.ensureCsrfToken().pipe(switchMap(send));
      }
      // Only a 401 on a protected API route is worth a refresh.
      if (error.status !== 401 || isSupportSessionExpired(error) || !isApiUrl(req.url) || isAuthUrl(req.url)) {
        return throwError(() => error);
      }

      // Shared by all the requests refused together; the retry then carries the new cookies. Signing out
      // when the refresh fails is up to AuthService: an error of the retried request is not a logout.
      return authService.refreshSession().pipe(switchMap(send));
    })
  );
};
