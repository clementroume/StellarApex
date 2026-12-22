# Antares Auth API

This is the authentication backend service for the StellarApex platform, responsible for user
authentication, session management, user profiles, gyms and memberships. It is also the Forward Auth
server Traefik calls before every Aldebaran request. It is a secure, stateless Spring
Boot application designed to run as a containerized microservice.

## Tech Stack

* **Framework**: Spring Boot 4.1
* **Language**: Java 25
* **Security**: Spring Security 7 (stateless), OAuth2 Resource Server (JWT)
* **Authentication**: HttpOnly Cookies (Access + Refresh Tokens)
* **CSRF Protection**: Double-Submit Cookie (stable `XSRF-TOKEN`; rejection = 403 `CSRF_INVALID`, `GET /auth/csrf` re-issues a missing cookie)
* **Database**: PostgreSQL (managed by Flyway migrations)
* **Cache**: Redis (for secure refresh token storage)
* **Tooling**: MapStruct (DTO mapping), Lombok (boilerplate reduction)
* **API Docs**: Springdoc 3.1 (OpenAPI, aggregated by Bellatrix)
* **Tests**: JUnit 5, Mockito, Testcontainers (PostgreSQL, Redis)

## Prerequisites

* JDK 25
* Docker & Docker Compose
* A configured `.env` file in the project root (see the root `README.md`).

## How to Build

The Java backends share one Maven reactor: run the Maven Wrapper (`mvnw`) from the project root, it
downloads the right Maven version. `-pl <module> -am` builds this service with the modules it depends on
(`sol-commons`, the shared library).

### Build the JAR

To build the executable JAR and run all tests:

```bash
./mvnw -pl antares-auth -am verify
```

*This command runs all unit tests (`*Test.java`) and integration tests (`*IT.java`). Integration
tests start PostgreSQL and Redis with Testcontainers: Docker must be running. All ITs share one container pair and one Spring context; tables are
truncated before each test.*

To build the JAR *without* running tests:

```bash
./mvnw -pl antares-auth -am clean package -DskipTests
```

### Build the Docker Image

This project uses a multi-stage `Dockerfile` to create a minimal, non-root, distroless JRE image.

The image is built as part of the root `docker-compose.yml`.

```bash
# From the project root
docker compose build antares-auth
```

## How to Run

This service is designed to be run as part of the full StellarApex stack using Docker Compose. This
ensures all dependencies (Database, Redis, Traefik) are correctly networked and configured.

### Run with Full Stack (via Root Docker Compose)

To run the entire platform (Traefik, Frontend, API, Admin, DB, and Cache), use the
`docker-compose.yml` in the project root.

1. **Build and start the services:**
   ```bash
   docker compose up --build -d
   ```

2. **Access the API:** The API will be available through the Traefik proxy at:

- https://stellar.apex/antares (Public API)
- https://docs.stellar.apex (Swagger UI through Bellatrix - Requires Admin Access). The raw OpenAPI
  document is served at `/antares-docs`.

3. **Logs:** To follow the logs for this specific service:

```Bash
docker compose logs -f antares-auth
```

## API Endpoints

### Authentication (`/antares/auth`)

* `POST /register`: Register a new user (e-mail not verified yet: a verification link is mailed).
  Optional `locale` (language shown at sign-up, `en` by default) for the account and its e-mails.
  At most 10 registrations per client IP per sliding hour (429 + `Retry-After`).
* `POST /password/forgot` (`{email}`): mails a single-use reset link (30 min). Always 202, whether
  or not the account exists; 5 requests per client IP per hour (429), 3 mails per address per hour
  (extra requests silently ignored).
* `POST /password/reset` (`{token, newPassword, confirmationPassword}`): sets the new password,
  deletes the refresh token, refuses access tokens issued before (`users.password_changed_at`),
  unlocks the login and marks the address verified. 400 for an unknown, used or expired token.
* `POST /email/verify` (`{token}`): confirms the address (link valid 48 h, works signed out).
* `POST /login`: Authenticate and receive HttpOnly session cookies.
* `POST /logout`: Invalidate session, end any active support session and clear cookies. With an expired
  access token the user is found through the refresh token; always 200, cookies cleared.
* `POST /refresh-token`: Use the refresh token (cookie) to get a new access token. The refresh token is replaced;
  the replaced one still gets an access token for 30 s, but no refresh cookie (parallel tabs), as long as the session
  lives: a logout, a password change or reset or a new sign-in ends it at once. 404 when it opens no session.
* `GET /verify/admin`: Forward Auth for admin-only services (e.g., Grafana, Traefik). With no valid access
  token but an administrator's refresh token, it renews the session (new cookies, copied to the browser by
  Traefik's `addAuthCookiesToResponse`); another user's refresh token is never rotated there.
* `GET /verify/api`: Forward Auth for backend API services (e.g., Aldebaran). Sends
  `X-Auth-User-Role` (platform role), `X-Auth-Memberships` (`gymId:ROLE:PERM+PERM,...`, usable
  memberships with effective permissions), `X-Auth-User-Division` (`MEN`, `WOMEN`, empty) and
  `X-Auth-User-Birth-Year` (year or empty: Aldebaran only derives the age group of a score). During a support session these describe the target
  user, plus `X-Auth-Actor-Id` (the admin). See `GatewayIdentityService`.

### User (`/antares/users`)

* `GET /me`: Get the profile of the currently authenticated user.
* `PUT /me/profile`: Update the user's first name, last name, or email (a new email is unverified
  and gets a verification link).
* `POST /me/email/verification`: mails a new verification link (3 per user per hour, 429 beyond;
  no-op when already verified).
* `PUT /me/athlete-profile` (`{division, birthYear, heightCm}`, all optional, null clears): athlete
  profile. The division (`MEN`, `WOMEN`) is shared with Aldebaran and copied on the scores logged
  afterwards; birth year and height are private (returned to their owner only).
* `GET|POST /me/body-weights`, `DELETE /me/body-weights/{id}`: private body weight history (kg, one
  measure per day, a new one replaces it; at most 100 returned, most recent first).
* `PATCH /me/preferences`: Update the user's locale (language), theme and unit system (`unitSystem`:
  `METRIC`, `IMPERIAL`, or null to follow the language). The preferences are replaced as a whole,
  except `publicLeaderboardName` (show the name on public leaderboards, off by default) and `palette`
  (UI colours: `ocean` by default, `chalk`, `volt`, `rig`) and `planningEmails` (mail the planning
  notifications, on by default), kept when omitted. Refused during a support session.
* `POST /display-names` (`{userIds}`, at most 100): "First L." names the caller may see: themselves,
  members of their gyms (usable memberships), users who opted in to public leaderboards; all for
  platform admins. Hidden users are left out (clients show them as anonymous).
  Refused during a support session.
* `PUT /me/password`: Change the user's password (refused during a support session). Other devices
  are signed out (`passwordChangedAt`, refresh token replaced); this session gets fresh cookies.
* `DELETE /me`: Delete the current user's account (refused during a support session).

During a support session `GET /me` returns the target user with
`supportSession {id, actor {id, firstName, lastName}, reason, expiresAt}` (null otherwise).

### Administration (`/antares/admin`, platform ADMIN)

* `GET /users?search=&gymId=&role=&status=&withoutGym=&emailVerified=&page=&size=`: Paginated
  `Slice` (20 per page, max 50) of users matching first name, last name or email (case-insensitive),
  ordered by last name, with their memberships. The optional `gymId`, `role` and `status` must hold
  on the same membership; `withoutGym=true` keeps the users without any ACTIVE membership (the gym
  filters are then ignored); `emailVerified=false|true` keeps unverified / verified addresses.
* `GET /users/lookup?ids=`: User summaries by ids (e.g. WOD authors in the admin WOD filters).
* `GET /support-sessions/recent`: The last 5 users the admin acted as, latest first.
* `POST /support-sessions` `{userId, reason}`: Start a support session (see below). 201
  `{id, actor, target, reason, startedAt, expiresAt}`; 403 admin target, 404 unknown user, 409
  already active.
* `DELETE /support-sessions/current`: End it and clear its cookie. 204, idempotent.

### Gym Management (`/antares/gyms`)

* `POST /` `{name, description, isProgramming}`: Request a gym. Any user; the gym is
  `PENDING_APPROVAL` and the requester becomes its OWNER (box) or PROGRAMMER (program). 409 if the
  name is taken (case-insensitive) or the user already has a request waiting for approval.
* `GET /?search=&type=BOX|PROGRAM&page=&size=`: `Slice` of ACTIVE gyms by name (20 per page, max 50),
  public view `{id, name, description, isProgramming}` only.
* `GET /{id}`: Public view of an ACTIVE gym (e.g. invitation link `/join?gym=12&code=ABC`), else 404.
* `PUT /{gymId}` `{name, description}`: [`MANAGE_SETTINGS`] Rename or describe the gym.
* `POST /join` `{gymId, enrollmentCode}`: Join an ACTIVE gym (code compared ignoring case); returns the
  user's `MembershipSummary`, PENDING or ACTIVE (auto-subscription). A former (INACTIVE) member is
  reactivated as ATHLETE on the same membership. 400 wrong code (a malformed request, not a missing
  right), 404 unknown or inactive gym, 409 already a member or BANNED. Wrong codes are throttled per
  user (`EnrollmentAttemptService`, Redis sliding window): after 5 wrong codes within 15 minutes
  (`application.security.enrollment.*`), every join is refused with 429, a `Retry-After` header and
  `retryAfter` (seconds) until the oldest one leaves the window; a successful join does not reset it.
* `DELETE /{gymId}/membership/me`: Leave: ACTIVE becomes INACTIVE (history and scores kept), a PENDING
  request is withdrawn (deleted). 409 for the OWNER/PROGRAMMER (transfer first) and for a banned user.
* `PUT /{id}/status?status=`: [ADMIN] Approve (`ACTIVE`), reject (`REJECTED`) or suspend (`SUSPENDED`).
* `GET /{gymId}/settings`: [`MANAGE_SETTINGS`] Name, description, type, status, enrollment code,
  auto-subscription and time zone.
* `PUT /{gymId}/settings` `{enrollmentCode, isAutoSubscription, timeZone}`: [`MANAGE_SETTINGS`] Update them.
  `timeZone` (IANA, default `Europe/Paris`, D267) places the gym's days and class times for Aldebaran and Rigel;
  a change publishes `antares.gym.zone-changed`.
* `POST /{gymId}/settings/enrollment-code`: [`MANAGE_SETTINGS`] New random code (former invitation
  links stop working).
* `GET /{gymId}/athletes`: [usable member of the gym] Usable members of the gym (`{id, displayName, division, role}`,
  sorted by name), for the staff logging competition scores, the teammates of a team score (the division, shared
  like on the leaderboards, lets Sirius warn when a team does not fit an imposed composition) and the planning (the
  role: only staff may coach a class, members added to a class).
* `POST /{gymId}/transfer-ownership` `{membershipId}`: [gym OWNER/PROGRAMMER] Make an ACTIVE member
  the gym holder; the former holder becomes COACH (physical) or ATHLETE (virtual). Returns both
  memberships.
* `DELETE /{id}`: [gym OWNER/PROGRAMMER] Delete the gym and its memberships (also withdraws a
  rejected request); a coach holding `MANAGE_SETTINGS` cannot.

### Membership Management (`/antares/memberships`)

* `GET /?gymId=&status=`: [`MANAGE_MEMBERSHIPS`] Members of a gym, PENDING first then ACTIVE, INACTIVE,
  BANNED, by name, each with `createdAt` and the caller's `capabilities {canChangeStatus,
  canChangeRole, canChangePermissions, canRemove, canBan, canBecomeHolder}`
  (`MembershipService.capabilities`, the single rule also enforced by the two endpoints below).
* `PUT /{id}` `{status, gymRole, permissions}`: [`MANAGE_MEMBERSHIPS`] Update a member. The
  OWNER/PROGRAMMER and platform admins manage everyone else (roles and permissions on a physical box
  only, bans); a COACH with `MANAGE_MEMBERSHIPS` changes the status of ATHLETES only, never to or from
  BANNED; the holder's own membership never changes here.
* `DELETE /{id}`: [`MANAGE_MEMBERSHIPS`] Refuse a PENDING request (deleted, the user may ask again) or
  remove a member (INACTIVE, history kept). 409 for the OWNER/PROGRAMMER.

A BANNED member keeps the membership row, which blocks any new request until the ban is lifted
(status INACTIVE).

Bracketed permissions are gym permissions; a platform ADMIN always passes.

### Internal API (`/antares/internal`)

Called by Aldebaran and Rigel on the Docker network (`http://antares-auth:8080`), never through Traefik (the
public `/antares` route excludes `/antares/internal`). Every request needs `X-Internal-Secret`
(`INTERNAL_SECRET`, checked in constant time by `config/InternalSecretFilter`, own filter chain);
without it the answer is a bare 404.

* `GET /gyms/{gymId}`: `{programming, timeZone}`, whether the gym is a virtual programming and its time
  zone (404 if unknown).
* `GET /gyms/{gymId}/members/{userId}`: `{member, role}`, whether the user holds a usable membership in the
  gym (ACTIVE, and ACTIVE gym or OWNER/PROGRAMMER), and its role (null when not a member).
* `GET /users/{userId}/division`: `{division, birthYear}` only (404 if unknown), for a score staff log
  for an athlete (the athlete's division and age group, never the judge's).
* `GET /gyms/{gymId}/member-ids`: IDs of the gym's usable members (empty for an unknown gym), for the
  records board of a box.

## Account E-mails

`AccountMailService` sends HTML + text mails (Thymeleaf `templates/mail/account-action.html`, texts
`mail.*` in `messages*.properties`, in the user's language) after commit and asynchronously, so an
SMTP failure never fails a request (logged without address or link; the mail health check is off).
SMTP comes from `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_SMTP_AUTH`,
`MAIL_SMTP_STARTTLS`, `MAIL_FROM`; the defaults target the local Mailpit (`deneb-mail:1025`, UI on
http://localhost:8025). Tokens (`AccountTokenService`): 256 random bits, SHA-256 hash in Redis with
a TTL, single use (`GETDEL`), one per user and purpose, bound to the address they were sent to.

An unverified account can sign in, log personal scores and edit its profile, but joining a gym or
requesting one answers 403 `code=EMAIL_NOT_VERIFIED`. Accounts created before the former V8 migration (and the
dev seed accounts) are verified. Per-IP throttles read the last `X-Forwarded-For` entry, appended by
Traefik (`ClientIpResolver`).

## Roles and Permissions

* **Platform role** (`USER`, `ADMIN`) on the user.
* **Gym role** (`OWNER`, `PROGRAMMER`, `COACH`, `ATHLETE`) and granted permissions on each membership.
* **Effective permissions** (`Membership.effectivePermissions()`, the single rule used for endpoint
  security, Forward Auth headers and `MembershipSummary.permissions` in `GET /users/me`):
  OWNER and PROGRAMMER hold every permission, a COACH holds the granted ones, an ATHLETE holds none.
* Roles by gym type: a physical gym has exactly one OWNER plus coaches and athletes; a virtual
  (programming) gym has exactly one PROGRAMMER plus athletes. `PUT /memberships/{id}` never assigns
  or removes OWNER/PROGRAMMER (400); only `transfer-ownership` does. A partial unique index (former V4)
  enforces one holder per gym.
* A membership is sent to Aldebaran only when it is usable: status ACTIVE and gym ACTIVE (or role
  OWNER/PROGRAMMER while the gym is pending approval); a suspended or rejected gym opens access to
  nobody. `MembershipSummary.usable` tells Sirius which ones these are.
* Inside Antares a membership grants its effective permissions only while ACTIVE
  (`Membership.activePermissions()`): an INACTIVE coach manages nothing.
* Permissions: `WOD_WRITE`, `SCORE_VERIFY`, `MANAGE_MEMBERSHIPS`, `MANAGE_SETTINGS`, `MANAGE_SCHEDULE` (planning of
  the box in Rigel, lot F; existing OWNER / PROGRAMMER rows were granted it by V3).

## Events

sol-commons outbox (`outbox_events` / `processed_events` in the `antares` schema, RabbitMQ `mira-broker`):
`antares.membership.ended` (`{gymId, userId, status}`) when a usable membership stops (left, removed, banned,
deleted with the gym), `antares.gym.zone-changed` (`{gymId, timeZone}`) and `antares.gym.deleted` (`{gymId}`, after
the members' `membership.ended`: Aldebaran and Rigel delete the gym's data, D315). Ids only, never a name or an e-mail.

Consumed (queue `antares.events`, lot G): Rigel's notices to its members, `rigel.booking.promoted`,
`rigel.slot.cancelled-for-member`, `rigel.slot.place-freed` (`NotificationEventsConfig`), each turned into a
notification.

## Notifications (`/antares/notifications`, lot G, D296-D307)

Antares is the notification centre of the platform: one row per recipient in `notifications` (`kind`
`BOOKING_PROMOTED` | `SLOT_CANCELLED` | `PLACE_FREED`, `gym_id`, `data` jsonb = the event's facts, `link` = the
Sirius path, `read_at`, `source_event_id` unique). No text is stored: Sirius writes it in the language shown, the
box name is read when listed. Purged after 90 days (daily, one instance: advisory lock;
`application.notifications.purge-cron`). The e-mail (`NotificationMailService`, template
`templates/mail/notification.html`, texts `mail.notification.*`, box-local day and time as sent) goes after the
commit, asynchronously, only to a verified address, never to a demo account, and only while `users.planning_emails`
is on; the in-app copy is always written. A user deleted since the fact gets nothing.

* `GET /me?before=&limit=`: the caller's notifications, newest first (`limit` 1-50, default 20; `before` = the last
  id of the previous page), with `gymName`.
* `GET /me/unread-count`: `{unread}` (the bell).
* `POST /me/read` (`{ids}` the caller's only, at most 100, or `{all: true}`): answers `{unread}`. Refused during a
  support session (403 `SUPPORT_SESSION_FORBIDDEN`): the marks belong to the user.

## Support Sessions

An admin can act as a real (non-admin) user, e.g. to reproduce a bug a gym reports:

* The session lasts 30 minutes and is never refreshed. Its signed JWT (`sub` target, `act` admin,
  `sid` session, `typ=support`) is in the HttpOnly, SameSite=Strict cookie `support_token`; the
  admin's own cookies are kept.
* It is honoured only with a valid access token of that same admin. Expired, ended or mismatched
  sessions get 401 ProblemDetail `code = SUPPORT_SESSION_EXPIRED` and the cookie is cleared: never a
  silent fallback to admin rights. The cookie outlives the session (its 30 min plus the refresh token lifetime), so
  that the browser still sends it at expiry; a sign-in clears it.
* `PUT /users/me/password`, `DELETE /users/me` and starting another session get 403
  `code = SUPPORT_SESSION_FORBIDDEN`.
* `/antares/auth/**` (except `/verify/api`) and `DELETE /admin/support-sessions/current` ignore the
  cookie.
* Every session is stored in `support_sessions` and logged at INFO on start and end.

## Bootstrap Data

At startup, the platform admin defined by the `ADMIN_*` environment variables is created if no
admin exists (`ApplicationConfig`).

**Demo accounts (roadmap D68), package `apex.stellar.antares.demo`:** with the `demo` profile
(`SPRING_PROFILES_ACTIVE: demo,e2e` in the root `docker-compose.yml`), `demo/DevDataSeeder` creates the demo gyms (Spartacus CrossFit, Zeus Programming,
Pending Box) and accounts (`owner.sparta@demo.test`, `coach.sparta@demo.test`, `programmer.zeus@demo.test`, ... see
its Javadoc). They are flagged `users.demo`, have a verified address in the reserved `.test` domain
(no mail can leave) and share a **known password**, the property `application.demo.password` (in `application-demo.properties` for the
`demo` profile, `APPLICATION_DEMO_PASSWORD` in another deployment; empty = nothing seeded): it is
public on purpose (the repository is public, the accounts are meant to stay in production) and has
nothing to do with `application.admin.default-password`, which only the admin uses.
`free@demo.test` shows its name on public leaderboards. Some get a division (set only while empty)
for the division leaderboards. Aldebaran's dev seeders (WODs, scores) rely on these names.

`GET /antares/auth/demo` (public, 404 without the property) returns the shared password for the Sirius sign-in
page, which offers one button per persona; `UserResponse.demo` tells a client the account is a demo account.
The reserved `.test` domain is refused at registration (400 `error.email.reserved.domain`), so a demo
address cannot be taken before the seeder, and the seeder refuses to adopt an existing non-demo account.

**A demo account can never be a platform administrator**, whoever asks (four layers):
`users.demo` + the database CHECK `chk_users_demo_not_admin`; `User.setPlatformRole` / `setDemo` and
the JPA lifecycle refuse the combination (`DemoAccountException`, 403 `error.demo.account.admin`);
`User.getPlatformRole()` reports USER for a demo account whatever is stored, so `verify/api` never
sends `ADMIN` and `verify/admin` answers 403; no request can set the flag or a role (`DemoAccountIT`).
Writes are refused (loud failure), reads degrade to USER (the account stays usable, never elevated).
Not done yet (to design before production): blocking password, e-mail and deletion changes on demo
accounts, and resetting their data.

## Database Migrations

Flyway manages database schema changes (schema `antares`, `ddl-auto=validate`). SQL migration scripts are located in
`src/main/resources/db/migration`.

Flyway runs automatically on application startup to apply any pending migrations.

**Temporary rule (roadmap D67):** there is no real database yet, so the former V1-V9 were condensed
into `V1__Baseline.sql` (schema checked equal to the old one with `pg_dump --schema-only`) and the
local database was wiped. The history is condensed once more at the end of the roadmap, before the
first production release; from then on, "never edit an applied migration" applies again. `V2` adds
`users.demo`.