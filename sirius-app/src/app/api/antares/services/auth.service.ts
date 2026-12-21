import {HttpClient, HttpErrorResponse} from '@angular/common/http';
import {computed, inject, Injectable, signal} from '@angular/core';
import {Router} from '@angular/router';
import {catchError, finalize, Observable, of, shareReplay, switchMap, tap, throwError} from 'rxjs';
import {environment} from '../../../../environments/environment';
import {UserResponse} from '../models/user.model';
import {
  AuthenticationRequest,
  DemoAccess,
  ForgotPasswordRequest,
  RegisterRequest,
  ResetPasswordRequest,
  TokenRefreshResponse,
  VerifyEmailRequest
} from '../models/auth.model';

@Injectable({providedIn: 'root'})
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);

  private readonly _currentUser = signal<UserResponse | null | undefined>(undefined);
  private refreshInFlight: Observable<TokenRefreshResponse> | null = null;
  public readonly currentUser = this._currentUser.asReadonly();
  public readonly isAuthenticated = computed(() => !!this._currentUser());

  initCurrentUser(): Observable<UserResponse | null> {
    return this.http.get<UserResponse>(this.buildUrl('/users/me')).pipe(
      tap(user => this._currentUser.set(user)),
      catchError(() => {
        this._currentUser.set(null);
        return of(null);
      })
    );
  }

  /**
   * Replaces the current user with a server response (e.g. after a profile update). A response
   * that does not carry `supportSession` keeps the current one: losing it would make the UI think
   * an admin support session ended while the server still runs it.
   */
  updateCurrentUser(user: UserResponse | null | undefined): void {
    const current = this._currentUser();
    if (user && user.supportSession === undefined && current?.id === user.id && current.supportSession) {
      this._currentUser.set({...user, supportSession: current.supportSession});
      return;
    }
    this._currentUser.set(user);
  }

  register(payload: RegisterRequest): Observable<UserResponse> {
    return this.http.post<UserResponse>(this.buildUrl('/auth/register'), payload).pipe(
      tap(user => this._currentUser.set(user))
    );
  }

  /** The shared demo password, or null when this deployment offers no demo accounts. */
  demoAccess(): Observable<DemoAccess | null> {
    return this.http.get<DemoAccess>(this.buildUrl('/auth/demo')).pipe(catchError(() => of(null)));
  }

  login(payload: AuthenticationRequest): Observable<UserResponse> {
    return this.http.post<UserResponse>(this.buildUrl('/auth/login'), payload).pipe(
      tap(user => this._currentUser.set(user))
    );
  }

  logout(): Observable<void> {
    return this.http.post<void>(this.buildUrl('/auth/logout'), null).pipe(
      catchError(() => of(undefined)), // Ensure frontend logout happens even if API fails
      tap(() => {
        this._currentUser.set(null);
        void this.router.navigate(['/auth/login']);
      })
    );
  }

  /** Asks for a reset link; the answer is the same whether or not the account exists. */
  forgotPassword(payload: ForgotPasswordRequest): Observable<void> {
    return this.http.post<void>(this.buildUrl('/auth/password/forgot'), payload);
  }

  /** Sets a new password with a reset token; every session of the account ends. */
  resetPassword(payload: ResetPasswordRequest): Observable<void> {
    return this.http.post<void>(this.buildUrl('/auth/password/reset'), payload);
  }

  /** Confirms the address with the token of a verification link (works signed out). */
  verifyEmail(payload: VerifyEmailRequest): Observable<void> {
    return this.http.post<void>(this.buildUrl('/auth/email/verify'), payload);
  }

  /**
   * Renews the session cookies. One refresh at a time: the requests refused together share it (Antares
   * keeps a single refresh token per user), and a later one starts a new refresh. Never cancelled when
   * its callers go away, or the browser would drop the new cookies. A refused refresh (4xx) signs a known
   * user out, once; an anonymous load has nothing to sign out (authGuard redirects), and an outage
   * (5xx, network) keeps the session: the next request tries again.
   */
  refreshSession(): Observable<TokenRefreshResponse> {
    return this.refreshInFlight ??= this.http.post<TokenRefreshResponse>(this.buildUrl('/auth/refresh-token'), {}).pipe(
      catchError((error: HttpErrorResponse) => this.isAuthenticated() && error.status >= 400 && error.status < 500
        ? this.logout().pipe(switchMap(() => {
          void this.router.navigate(['/auth/login'], {queryParams: {returnUrl: this.router.url}});
          return throwError(() => error);
        }))
        : throwError(() => error)),
      finalize(() => this.refreshInFlight = null),
      shareReplay(1)
    );
  }

  /**
   * Makes Antares set the XSRF-TOKEN cookie when the browser has none (a rejected request is
   * retried once afterwards, see authInterceptor). Never fails: a missing cookie surfaces on the retry.
   */
  ensureCsrfToken(): Observable<void> {
    return this.http.get<void>(this.buildUrl('/auth/csrf')).pipe(catchError(() => of(undefined)));
  }

  private buildUrl(path: string): string {
    return `${environment.authUrl}${path}`;
  }
}
