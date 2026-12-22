# Antares (auth API)

Spring Boot 4.1 / Java 25 service, base path `/antares`, schema `antares` (Flyway), Redis for refresh
tokens and rate limiting. Owns users, gyms, memberships and authentication (JWT access/refresh tokens in
HttpOnly cookies, XSRF cookie `XSRF-TOKEN`). `./mvnw -pl antares-auth -am verify` (from the root)
runs unit tests and `*IT` (Testcontainers, Docker required). Shared contracts come from `sol-commons`
(`apex.stellar.sol`): `GymRole` / `Permission`, `IdentityHeaders` + `MembershipsCodec` (forward-auth headers),
`InternalSecretFilter`, `ResourceNotFoundException` / `DataConflictException` and `BaseExceptionHandler`, the UTC `Clock`.

## Responsibilities to keep in mind

- Forward-auth for Aldebaran: `AuthenticationController.verifyApi` (`GET /antares/auth/verify/api`)
  delegates to `service/GatewayIdentityService`, which builds the `X-Auth-*` headers (contract in the
  root `CLAUDE.md`). Any header change must be mirrored in `dynamic/routes.yml` and in `sol-commons`
  (`IdentityHeaders`, `ForwardedAuthFilter`).
- Effective permissions: `model/Membership.effectivePermissions()` is the single rule; inside Antares
  only an ACTIVE membership grants them (`activePermissions()`, used by
  `AntaresSecurityService.hasAccess` and `MembershipSummary.permissions`). `Membership.isUsable()`
  decides which memberships are sent to Aldebaran (`MembershipSummary.usable`).
- Membership management: `MembershipService.capabilities` is the single rule (sent as
  `MembershipResponse.capabilities`, enforced by `updateMembership` / `removeMembership`). Leaving or
  removing sets INACTIVE (never delete a member with history); a refused or withdrawn PENDING request
  is deleted; `joinGym` reactivates an INACTIVE row; BANNED blocks joining. Wrong enrollment codes go
  through `EnrollmentAttemptService` (per-user Redis sliding window, 429 `TooManyAttemptsException`
  with `Retry-After`); never reset it on success.
- Gym-scoped endpoint security: `@PreAuthorize("@security.hasGymPermission(#gymId, 'MANAGE_SETTINGS')")`
  / `canManageMembership(...)` in `service/AntaresSecurityService` (platform ADMIN always passes).
- Support sessions (admin acts as a real user): `service/SupportSessionService` + cookie
  `support_token`, resolved in `config/JwtAuthenticationFilter` into a
  `SupportSessionAuthentication` (principal = target, `getActor()` = admin). Never fall back to the
  admin identity: an unusable session is a 401 `SUPPORT_SESSION_EXPIRED`, hence a cookie
  outliving the session (D332; cleared at sign-in and logout). Sensitive operations are
  listed in `JwtAuthenticationFilter.FORBIDDEN_DURING_SUPPORT` (403 `SUPPORT_SESSION_FORBIDDEN`).
  Every endpoint returning the current user goes through `UserController.withSupportSession`
  (Sirius replaces its user with the response).
- Internal API `/antares/internal/**` (`controller/InternalController`): service-to-service only,
  separate `SecurityFilterChain` (`@Order(1)`) with `sol-commons` `InternalSecretFilter` (shared
  `X-Internal-Secret`, constant-time, 404 otherwise), excluded from the Traefik route. Never expose
  user data there beyond what a caller needs to enforce its own rule.
  Callers: Aldebaran and Rigel (gym type and time zone, member role, division, member ids).
- Gym time zone (`gyms.time_zone`, IANA, `GymService` validates it, D267): the single source for Aldebaran and Rigel,
  changed through `PUT /gyms/{id}/settings` (`MANAGE_SETTINGS`). Events (sol-commons outbox, lot F):
  `antares.gym.zone-changed` on a zone change, `antares.membership.ended` when a usable membership stops
  (`MembershipService.publishEnded`, gym deletion in `GymService`), then `antares.gym.deleted` on a gym deletion
  (D315: Aldebaran and Rigel delete the gym's data); ids only, never personal data.
  `Permission.MANAGE_SCHEDULE` (planning, Rigel) is granted like the others (V3 gave it to existing holders).
- Gym holder: exactly one OWNER (physical) / PROGRAMMER (virtual) per gym (`Gym.holderRole`,
  `Gym.allowsRole`, unique index former V4); changed only by `MembershipService.transferOwnership`; transfer
  and gym deletion are `@security.isGymHolder`. Gym creation is open (`PENDING_APPROVAL`, one waiting
  request per user, no creation token); discovery `GET /gyms` returns `GymPublicResponse` only.
- Account e-mails: `AccountTokenService` (Redis, hashed single-use tokens bound to the address) +
  `AccountMailService` (`AccountMail` events sent after commit, `@Async`, Thymeleaf template, texts
  `mail.*`; never log addresses or links). `PasswordResetService` (no account enumeration, throttled,
  sets `passwordChangedAt`: `JwtAuthenticationFilter` refuses older access tokens) and
  `EmailVerificationService.requireVerified` (call it before any action that throwaway accounts could
  abuse: join, gym request). Throttles share `SlidingWindowLimiter`; per-IP ones use
  `ClientIpResolver` (last `X-Forwarded-For` entry). ITs mock `JavaMailSender` (`BaseIntegrationTest`;
  `register()` marks the account verified, `registerUnverified()` does not).
- Notifications (lot G, D307): `NotificationService` is the platform's notification centre, fed by event
  handlers (`config/NotificationEventsConfig`, one per type): `record` writes the row (facts only, `kind` +
  `data`, never text) and publishes a `NotificationMail` (`NotificationMailService`, after commit, `@Async`)
  only for a verified, non-demo user with `planningEmails`. A new kind = enum value + CHECK in a migration +
  `mail.notification.<KIND>.*` texts + Sirius `NOTIFICATIONS.*` texts and `notification.utils.ts`.
- Athlete profile: `AthleteProfileService` (division shared through `X-Auth-User-Division` and the
  internal `GET /internal/users/{id}/division`; birth year, height, `body_weights` private).
- Bootstrap: the admin from `ApplicationConfig.adminUserInitializer`. `demo/DevDataSeeder`
  (profile `demo`) seeds the demo gyms and accounts (`<role>.<box>@demo.test`, `users.demo`, never admin), Aldebaran's
  `demo` seeders rely on their names; the whole `apex.stellar.antares.demo` package (+ its `GET /auth/demo`) is what
  to delete to retire the demo. `e2e/E2eFixtureSeeder` (profile `e2e`) seeds the Playwright fixtures, independent of
  the demo (box, program, reset account; mirrored in `sirius-app/e2e/support/env.ts` and the e2e purge script).

## Code conventions

- Same layering and style as Aldebaran: thin controllers with OpenAPI annotations (`@Operation`,
  `@ApiResponses`), services with business rules, record DTOs with `@Schema`, MapStruct mappers,
  Lombok, Javadoc on public members, Google Java style (2 spaces).
- Errors as localized `ProblemDetail` via `exception/GlobalExceptionHandler` (extends `sol-commons`
  `BaseExceptionHandler`: 404, 409, 403, 500); message keys in
  `messages.properties` + `messages_fr.properties`.
- No valid access token on a protected endpoint → 401 ProblemDetail from
  `config/ProblemDetailAuthenticationEntryPoint` (Sirius refreshes only on 401); authenticated but
  forbidden → 403. Never fall back to Spring's default 403 entry point.
- Refresh tokens (`RefreshTokenService`, D330): one per user, hashes only in Redis. Every write locks the user's row
  first (`UserRepository.lockById`), so parallel refreshes never leave two live tokens and a refresh in flight never
  revives an ended session. A replaced token stays usable 30 s through its successors up to the live token
  (`ROTATION_GRACE`): the response then carries an access cookie but no refresh cookie, so the browser keeps the live
  one in any response order. Dating a password change comes after `deleteTokenForUser` (lock). Logout falls back to the
  refresh token when the access token has expired (D331). Covered by `RefreshTokenRaceIT`.
- CSRF: double-submit cookie (`csrf.spa()`). The `XSRF-TOKEN` must stay stable: `SecurityConfig` sets a
  no-op `sessionAuthenticationStrategy`, because the default one rotates the token on every request
  authenticated by `JwtAuthenticationFilter` (a GET landing during a POST invalidated it). A rejection is
  a 403 ProblemDetail `code=CSRF_INVALID` from `config/ProblemDetailAccessDeniedHandler` (never
  `sendError`: the `/error` dispatch is unauthenticated and became a 401). `GET /auth/csrf` only
  ensures the cookie exists; Sirius (`authInterceptor`) calls it and retries once on `CSRF_INVALID`.
  Identity changes re-issue the token explicitly through `config/CsrfTokenRotator` (login, logout, start/end
  of a support session); never on refresh or ordinary requests. Covered by `CsrfRaceIT`.
- Tests: `*Test` unit tests (Mockito); `*IT` extend `config/BaseIntegrationTest` (one JVM, one container
  pair and one cached context for all ITs, tables truncated before each test, BCrypt cost 4, real CSRF
  repository restored before each test because `csrf()` swaps it). Never add a per-class
  `@MockitoBean` / property (it splits the context cache) and never depend on test order.
