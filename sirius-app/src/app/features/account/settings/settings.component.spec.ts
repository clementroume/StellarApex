import type {MockedObject} from "vitest";
import {vi} from 'vitest';
import {ComponentFixture, TestBed} from '@angular/core/testing';
import {SettingsComponent} from './settings.component';
import {HttpErrorResponse, provideHttpClient, withXhr} from '@angular/common/http';
import {provideHttpClientTesting} from '@angular/common/http/testing';
import {provideRouter} from '@angular/router';
import {provideTranslateService, TranslateService} from '@ngx-translate/core';
import {AuthService} from '../../../api/antares/services/auth.service';
import {UserService} from '../../../api/antares/services/user.service';
import {NotificationService} from '../../../core/services/notification.service';
import {of, throwError} from 'rxjs';
import {signal, WritableSignal} from '@angular/core';
import {UserResponse} from '../../../api/antares/models/user.model';
import {provideIcons} from '@ng-icons/core';
import {APP_ICONS} from '../../../app.config';

describe('SettingsComponent', () => {
  let component: SettingsComponent;
  let fixture: ComponentFixture<SettingsComponent>;
  let translateService: TranslateService;
  let authServiceSpy: MockedObject<AuthService>;
  let userServiceSpy: MockedObject<UserService>;
  let notificationServiceSpy: MockedObject<NotificationService>;

  beforeEach(async () => {
    TestBed.resetTestingModule();

    authServiceSpy = {
      currentUser: signal<UserResponse | null>({theme: 'light', locale: 'en'} as UserResponse)
    } as any;

    userServiceSpy = {
      changePassword: vi.fn().mockName("UserService.changePassword"),
      updatePreferences: vi.fn().mockName("UserService.updatePreferences"),
      deleteAccount: vi.fn().mockName("UserService.deleteAccount")
    } as any;

    notificationServiceSpy = {
      showSuccess: vi.fn().mockName("NotificationService.showSuccess"),
      showError: vi.fn().mockName("NotificationService.showError")
    } as any;

    await TestBed.configureTestingModule({
      imports: [
        SettingsComponent
      ],
      providers: [
        provideHttpClient(withXhr()),
        provideHttpClientTesting(),
        provideRouter([]),
        provideIcons(APP_ICONS),
        provideTranslateService(),
        {provide: AuthService, useValue: authServiceSpy},
        {provide: UserService, useValue: userServiceSpy},
        {provide: NotificationService, useValue: notificationServiceSpy}
      ]
    }).compileComponents();

    fixture = TestBed.createComponent(SettingsComponent);
    component = fixture.componentInstance;
    translateService = TestBed.inject(TranslateService);

    translateService.setFallbackLang('en');
    translateService.use('en');

    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  describe('Password Form', () => {
    it('should initialize the password form', () => {
      expect(component.passwordForm).toBeDefined();
      expect(component.passwordForm.valid).toBe(false);
    });

    it('should have a password mismatch error if passwords do not match', () => {
      const form = component.passwordForm;
      form.controls['currentPassword'].setValue('12345678');
      form.controls['newPassword'].setValue('newPassword123');
      form.controls['confirmationPassword'].setValue('wrongPassword123');
      expect(form.hasError('passwordsMismatch')).toBe(true);
    });

    it('should be valid if all password fields are correct', () => {
      const form = component.passwordForm;
      form.controls['currentPassword'].setValue('12345678');
      form.controls['newPassword'].setValue('newPassword123');
      form.controls['confirmationPassword'].setValue('newPassword123');
      expect(form.valid).toBe(true);
    });

    it('should call authService.changePassword on submit', () => {
      const form = component.passwordForm;
      form.controls['currentPassword'].setValue('oldPassword123');
      form.controls['newPassword'].setValue('newPassword123A');
      form.controls['confirmationPassword'].setValue('newPassword123A');

      userServiceSpy.changePassword.mockReturnValue(of(void 0));

      component.onSubmit();

      expect(userServiceSpy.changePassword).toHaveBeenCalled();
      expect(notificationServiceSpy.showSuccess).toHaveBeenCalled();
      expect(form.pristine).toBe(true);
    });
  });

  describe('Delete Account', () => {
    it('should open the confirmation modal', () => {
      component.openDeleteConfirmation();
      expect(component.deleteDialogState()).toBe('open');
    });

    it('should call deleteAccount service on confirmation and close modal on success', () => {
      userServiceSpy.deleteAccount.mockReturnValue(of(void 0));

      component.confirmDeleteAccount();

      expect(userServiceSpy.deleteAccount).toHaveBeenCalled();
      expect(component.deleteDialogState()).toBe('closed');
      expect(notificationServiceSpy.showSuccess).toHaveBeenCalledWith('SETTINGS.SUCCESS_DELETE');
    });

    it('should show error notification if deletion fails', () => {
      const errorResponse = new HttpErrorResponse({
        error: {detail: 'Deletion failed'},
        status: 500
      });
      userServiceSpy.deleteAccount.mockReturnValue(throwError(() => errorResponse));

      component.confirmDeleteAccount();

      expect(component.deleteDialogState()).toBe('closed');
      expect(notificationServiceSpy.showError).toHaveBeenCalledWith('Deletion failed');
    });
  });

  it('should hide the password and deletion forms during a support session', () => {
    (authServiceSpy.currentUser as unknown as WritableSignal<UserResponse | null>).set({
      theme: 'light', locale: 'en',
      supportSession: {id: 1, actor: {id: 1, firstName: 'Ad', lastName: 'Min'}, reason: 'Bug', expiresAt: ''}
    } as UserResponse);
    fixture.detectChanges();

    expect(component.isSupportSession()).toBe(true);
    expect(fixture.nativeElement.querySelector('#currentPassword')).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('SETTINGS.DELETE_ACCOUNT_BTN');
    expect(fixture.nativeElement.textContent).toContain('ADMIN.SUPPORT.ACCOUNT_LOCKED');
  });

  it('should switch the language only on screen during a support session', () => {
    (authServiceSpy.currentUser as unknown as WritableSignal<UserResponse | null>).set({
      theme: 'light', locale: 'en',
      supportSession: {id: 1, actor: {id: 1, firstName: 'Ad', lastName: 'Min'}, reason: 'Bug', expiresAt: ''}
    } as UserResponse);

    component.changeLanguage('fr');

    expect(translateService.currentLang()).toBe('fr');
    expect(userServiceSpy.updatePreferences).not.toHaveBeenCalled();
  });

  it('should save the language outside a support session', () => {
    userServiceSpy.updatePreferences.mockReturnValue(of({} as UserResponse));

    component.changeLanguage('fr');

    expect(userServiceSpy.updatePreferences).toHaveBeenCalledWith({locale: 'fr', theme: 'light', unitSystem: null});
  });

  it('should save the leaderboard name consent', () => {
    userServiceSpy.updatePreferences.mockReturnValue(of({} as UserResponse));

    component.changePublicLeaderboardName(true);

    expect(component.publicLeaderboardName()).toBe(true);
    expect(userServiceSpy.updatePreferences).toHaveBeenCalledWith(
      {locale: 'en', theme: 'light', unitSystem: null, publicLeaderboardName: true});
  });

  it('should revert the leaderboard name switch when saving fails', () => {
    userServiceSpy.updatePreferences.mockReturnValue(throwError(() => new HttpErrorResponse({status: 500})));

    component.changePublicLeaderboardName(true);

    expect(component.publicLeaderboardName()).toBe(false);
    expect(notificationServiceSpy.showError).toHaveBeenCalledWith('SETTINGS.PRIVACY_ERROR');
  });

  it('should save the planning e-mails choice, on by default', () => {
    expect(component.planningEmails()).toBe(true);
    userServiceSpy.updatePreferences.mockReturnValue(of({} as UserResponse));

    component.changePlanningEmails(false);

    expect(component.planningEmails()).toBe(false);
    expect(userServiceSpy.updatePreferences).toHaveBeenCalledWith(
      {locale: 'en', theme: 'light', unitSystem: null, planningEmails: false});
  });

  it('should revert the planning e-mails switch when saving fails', () => {
    userServiceSpy.updatePreferences.mockReturnValue(throwError(() => new HttpErrorResponse({status: 500})));

    component.changePlanningEmails(false);

    expect(component.planningEmails()).toBe(true);
    expect(notificationServiceSpy.showError).toHaveBeenCalledWith('SETTINGS.PRIVACY_ERROR');
  });
});
