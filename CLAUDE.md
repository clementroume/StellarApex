# StellarApex

Web app for CrossFit athletes and gyms (WODs, movements, muscles, scores, gym memberships).
Monorepo: one folder per service. The Java backends are modules of one root Maven reactor (`pom.xml`,
one `mvnw` at the root, D274): same versions everywhere, each service still built, shipped and run on its
own. Sirius has its own npm build. Service-specific guidance lives in the `CLAUDE.md` of each service folder.

| Folder               | Name      | Role                                                          | Stack                                  |
|----------------------|-----------|---------------------------------------------------------------|----------------------------------------|
| `sol-commons`        | Sol       | Library shared by the Java backends: identity headers, internal secret, ProblemDetail base, clock, events (outbox + RabbitMQ) | Java 25, Spring (no Lombok) |
| `antares-auth`       | Antares   | Auth (JWT in HttpOnly cookies), users, gyms, memberships; Traefik forward-auth | Java 25, Spring Boot 4.1, PostgreSQL, Redis |
| `aldebaran-training` | Aldebaran | Sport domain: muscles, movements, WODs, scores               | Java 25, Spring Boot 4.1, PostgreSQL   |
| `rigel-planning`     | Rigel     | Planning of the physical boxes: tracks, recurring week, classes, bookings, attendance (lot F) | Java 25, Spring Boot 4.1, PostgreSQL |
| `bellatrix-swagger`  | Bellatrix | Swagger/OpenAPI aggregator                                    | Spring Boot                            |
| `sirius-app`         | Sirius    | Frontend                                                      | Angular 22, Tailwind 4, spartan/ui, Vitest |
| `dynamic/`           | Altair    | Traefik dynamic config (routers, middlewares, forward-auth)   | Traefik 3                              |

Infra: `docker-compose.yml` (Traefik `altair-proxy`, `castor-db` PostgreSQL 19, `pollux-cache` Redis 8,
`mira-broker` RabbitMQ 4: events between services, `MIRA_USER` / `MIRA_PASSWORD` in `.env`),
`docker-compose.observability.yml` (Vega: Alloy, Loki, Tempo, Prometheus, Grafana; included by `docker-compose.yml`,
config in `monitoring/`, lot 11 bis): backends log ECS JSON on stdout (read from Docker by Alloy, `trace_id` as Loki
structured metadata), send traces and metrics over OTLP when `OTLP_ENABLED`; a trace starts at Traefik. Outgoing HTTP
calls use the injected `RestClient.Builder` (instrumented), never `RestClient.create()` / `builder()`, or the call
leaves the trace. Public host: `https://stellar.apex`
(`/antares`, `/aldebaran`, `/rigel`), docs on `docs.stellar.apex`. Human docs: one `README.md` per service plus
the root one; keep them in sync with code changes.

## Commands

```bash
cd sirius-app && npm test          # Vitest via ng test (non-watch)
cd sirius-app && npm run build     # production build (CI runs this)
cd sirius-app && npm run e2e       # Playwright journeys on :4200 against the local Docker stack (optional, not in CI; see Sirius README)
cd sirius-app && npm start         # dev server on :4200, proxies /antares, /aldebaran, /rigel to the local Traefik (Host: stellar.apex), /grafana (Host: monitor.stellar.apex: Grafana with the :4200 admin session)
./mvnw -pl antares-auth -am verify        # from the root: unit tests + *IT (Failsafe, Testcontainers: Docker must run)
./mvnw -pl aldebaran-training -am verify  # -am also builds (and tests) sol-commons
./mvnw -pl rigel-planning -am verify      # Testcontainers PostgreSQL + Redis + RabbitMQ in every backend
./mvnw verify                             # every backend module
```

CI (`.github/workflows/ci.yml`) runs `npm test` + production build for Sirius and `./mvnw -B -pl <service> -am verify`
per backend, filtered by changed paths (a change to the root `pom.xml`, the wrapper or `sol-commons` runs every
backend). Backend images build from the root context (`docker-compose.yml`, root `.dockerignore`). Always run the relevant suite before calling work done.

## Rights model (most important cross-service contract)

Rules are enforced by the backends; Sirius only adapts the UI to what the backend sends. Never
re-implement a backend rule in the frontend when the backend can expose it.

Request flow: browser → Traefik → `forward-auth-api` middleware calls Antares
`GET /antares/auth/verify/api` (`AuthenticationController.verifyApi` → `GatewayIdentityService`) →
Antares returns identity headers → Traefik copies them onto the request to Aldebaran.

Headers Antares → Aldebaran (all listed in `dynamic/routes.yml` `authResponseHeaders`, which also makes
Traefik strip client-forged values; any new header MUST be added there):

- `X-Auth-User-Id`, `X-Auth-User-Locale`, `X-Internal-Secret`
- `X-Auth-User-Role`: platform role only (`ADMIN` | `USER`), never a gym role
- `X-Auth-Memberships`: every usable membership, `gymId:ROLE:PERM+PERM` joined by `,`
  (e.g. `12:COACH:WOD_WRITE+SCORE_VERIFY,15:ATHLETE:`). Usable = membership ACTIVE and
  (gym ACTIVE, or gym PENDING_APPROVAL and role OWNER/PROGRAMMER); `MembershipSummary.usable` tells Sirius
- `X-Auth-User-Division`: `MEN` | `WOMEN` | empty (athlete profile); Aldebaran copies it on each score
  the user logs (`scores.division`); a score staff log for an athlete takes the athlete's division
  from Antares `GET /antares/internal/users/{id}/division`, never the judge's. A division change applies
  to the next scores (older null-division scores are classified at the athlete's next score)
- `X-Auth-User-Birth-Year`: year | empty; Aldebaran never stores it, only the CrossFit Open age group
  of the score's year (`scores.age_group`, same copy rules as the division: the internal division
  endpoint also returns the athlete's `birthYear` for staff-logged scores)
- `X-Auth-Actor-Id`: admin id, only during a support session (the other headers then describe the
  target user)

Effective permissions (single rule, `Membership.effectivePermissions` in Antares): OWNER/PROGRAMMER =
all, COACH = granted ones, ATHLETE = none.

Gym roles by type: physical gym = exactly 1 OWNER + COACH* + ATHLETE*; virtual gym (`isProgramming`)
= exactly 1 PROGRAMMER + ATHLETE*. OWNER/PROGRAMMER change only through
`POST /antares/gyms/{gymId}/transfer-ownership`; only they (or an admin) transfer or delete the gym.

Gym lifecycle (Antares): any user requests a gym (`PENDING_APPROVAL`, one waiting request per user,
admin approves / rejects / suspends). Members join an ACTIVE gym with its code (PENDING, or ACTIVE
with auto-subscription), leave or are removed as INACTIVE (row, history and scores kept; joining
again reactivates it), a refused request is deleted, BANNED blocks new requests. Membership management
rules live in `MembershipService.capabilities` (holder/admin: everything on others; COACH with
`MANAGE_MEMBERSHIPS`: status of athletes, no ban) and reach Sirius as `MembershipResponse.capabilities`.
Permissions: `WOD_WRITE`, `SCORE_VERIFY`, `MANAGE_MEMBERSHIPS`, `MANAGE_SETTINGS`, `MANAGE_SCHEDULE` (planning, lot F).

Rights are evaluated on the gym of the resource (a user can belong to several gyms, e.g. a physical box
and a virtual programming); there is no "active gym" in requests.

- WOD read: public, or WOD gym in the user's gyms, or author. WOD create/update/delete in a gym:
  `WOD_WRITE` on that gym; personal WOD (`gymId = null`): author only. Admin: everything.
- WOD with logged scores is locked (409 on update/delete). Ownership (`gymId`, `authorId`) is ignored
  on update (`WodMapper.updateEntity`).
- Publication: a public WOD is the verified catalog, so only a platform admin sets `isPublic = true` on creation or
  changes it on update (`WodService.checkPublisher`, 403, preview aside); copies and session WODs are never public. Unpublishing is
  refused (409) while a session or a follower WOD outside its owner relies on it.
  Sirius offers the switch on `capabilities.canPublish` (new WOD: `WodReferenceData.canPublish`).
- Score entry (lot S, D140-D155): level RX (no change, 400 otherwise) or SCALED with `score_lines` (lines done otherwise:
  variant, reps, real load); `scaledOfficial` (follows the WOD's official Scaled version `wod_scaled_lines`, the only
  Scaled leaderboard) and the `rxPlus` badge are computed by Aldebaran (`ScoreConformity`); sets name their line; a LOAD
  score = sum of each line's best set. Units: performances stored in kg / m / s, prescriptions in their unit of origin;
  box equivalences and real implement sizes live in Aldebaran (`UnitEquivalence`), Sirius only shows them.
- Scores: self-logging on any readable WOD; a score records the gym where it was performed
  (`score.gymId`: the WOD's gym, else one of the athlete's gyms); correcting/deleting others' scores:
  `SCORE_VERIFY` on that gym. Leaderboards return user IDs; names come from Antares
  `POST /antares/users/display-names` (gym mates, opted-in users, oneself).
  `ScoreResponse.capabilities {canModify, canVerify}`; others' comments hidden from non-moderators.
  Movements/muscles CRUD: `hasRole('ADMIN')`.
- Team WODs (`wods.team_size` 2–6, `team_mode`, per line `team_split` TOTAL/EACH/TOGETHER; never on a
  program, 400): the logger names teammates of the box (`ScoreRequest.teammateIds`, up to `teamSize`
  so an odd athlete mirrors a team; each checked through Antares `isGymMember`, box only, never a
  program), one `score_teams` row and one score per member (counts in each member's PRs), division
  MEN / WOMEN / MIXED (null while a member has none). A correction applies to the whole team; the
  logger, a judge or an admin deletes it for all, a teammate deleting their row leaves the team.
  Leaderboards show one row per team. Sirius lists gym mates with Antares `GET /gyms/{id}/athletes`
  (usable members of that gym, with their division and gym role).
- Competition WODs (`wods.competition`, physical gym WODs only, never public; a virtual programming
  sells its own WODs: no competition, no copies into it, only moderation of aberrant scores), the
  only place scores are
  verified: `SCORE_VERIFY` staff of the gym log scores for its members (logged = verified at once;
  Antares confirms the membership through its internal API, 503 if unavailable, never authorized by
  default) and verify/unverify the scores athletes submitted (`verificationRequested`; others stay plain
  scores; `POST|DELETE /scores/{id}/verify`, queue `GET /scores/verification-queue/{wodId}`), never
  their own. A verified
  score is locked for its athlete, staff included. Leaderboard filters (`gymIds`, `verifiedOnly`)
  apply before each athlete's best score is chosen, so a PR done elsewhere or not verified never
  hides a kept score (Sirius defaults `verifiedOnly` off for judges so they see the scores to
  verify). Logging
  for someone else elsewhere: admin only. `POST /wods/{id}/copy {gymId, competition}` copies a readable
  WOD (e.g. a public Open WOD) into a physical gym (`WOD_WRITE`), private, with `sourceWodId`; scores and
  leaderboards stay per WOD (a copy's scores never reach the public WOD).
- Benchmarks (A12, D320): a private WOD that reads as a public one (`WodSignature`: same skeleton, loads / heights /
  distances within 10 %, time cap, texts and Scaled ignored) is told by `GET /wods/{id}/benchmark` (readers, 204 when
  none) and `WodPreviewResponse.benchmark`; its scores stay on its own WOD. Sirius shows « C'est Fran » and, in a session,
  offers to borrow it.
- Sessions (lot B, Aldebaran `sessions`): a session is dated (WOD session = a day, several slots;
  specialty = a week) and holds ordered blocks: Skill + WOD required for a WOD session, optional
  Warm-up / Cool Down (text), Accessory, Finisher. A scored block owns a WOD (`standalone = false`,
  hidden from WOD lists, edited only through its session) or borrows a standalone WOD (scores join
  its leaderboard). Frame (date, type, discipline, block kinds and themes): members of the gym. Content:
  staff of any role (Owner/Programmer/Coach) always; athletes per the session's policy (`ADVANCE`,
  `DAY_OF`, `AFTER`, `AFTER_PARTICIPANTS`, `PARTICIPANTS_ONLY`; a program only `ADVANCE`/`DAY_OF`;
  default in Aldebaran `gym_session_settings`, gym time zone). Hidden content is null in responses,
  and session WODs and their leaderboards are 403. Admin: lists show only their own gyms (another
  gym on explicit `gymId`), any session by id. Write: `WOD_WRITE`; personal session (`gymId =
  null`): author only. "Séance faite" creates the athlete's journal (`session_logs`, participant: the
  author of a personal session or a member of the box, never an admin reading someone else's, D321);
  the lock is per block (lot B bis): a block with scores in a journal of the session is frozen (kind,
  WOD, removal: 409; a borrowed WOD's scores logged elsewhere do not count); a block checked in a
  journal without score cannot be removed but stays editable (its prescription may change: lot D
  recomputes the muscle balance); free blocks, title, texts, ordering, added blocks and visibility
  stay editable. Once a journal exists the date, the type, the discipline and the deletion of the session are locked
  (409). Competition block (physical box):
  the block's WOD is a box competition WOD (the Open is copied), athletes submit their score to the
  judges. `SessionResponse.capabilities {canModify, canDelete, contentVisible, canLog, participant}`, per block
  `SessionBlockResponse.capabilities {canModify, canDelete, frozen}`.
- Records (lot C, D47-D62): Aldebaran `movement_records` = best load per athlete, movement, variant key
  (equipment + techniques, implied equipment removed) and reps, rebuilt on every score write from every strength line of the individual
  WODs scored `WEIGHT` / `LOAD` / `NONE` (outside complexes, the variant done; lot S, D144): every complete set feeds its N RM, a score without sets on an "N RM" test (`wods.rep_max`) feeds N; every scaling and
  unverified scores count, team scores never. `GET /records/me` (with Epley 1RM estimate, 2-10 reps,
  never stored; `estimates` of the usual 1/2/3/5/10 RM without a record, `previousWeightKg` per record),
  `GET /records/me/progress` (successive bests), `GET /records/lifts` (public N RM tests, competition
  events such as Open 18.2a excluded = lift leaderboards, with `ageGroup` filter),
  `GET /records/gyms/{gymId}` (members of that gym or admin: current usable members' records of a variant, base by default,
  list from Antares `GET /internal/gyms/{id}/member-ids`). Sirius shows `percentOfRm` / `rmReps` loads
  from the record of the line's `display.percentBaseKey` (base + required techniques, else the estimated 1RM), rounded to 1 kg / 2.5 lb.
- Weekly balance (lot D, D81-D130): Aldebaran `GET /balance/me?week=` = the athlete's own muscles (moving /
  holding sets), metcon minutes per time domain, strength sets per lift ("near the record" = 80 % of the 1RM of
  the set's day) and modalities over the week and the 3 before, volume over 8 weeks; computed on first display
  from scores and checked journal blocks, writes only mark weeks stale. Facts only, never an alert or a ratio to
  the athlete; coach alerts belong to lot D' (on the coach's programming). Sirius `/training/review`.
- Programming balance (lot D', D160-D181): staff of any role read `GET /programming/gyms/{gymId}/balance` (profiles of
  3-5 fixed days, pattern gaps, group minimum, information); writers (`WOD_WRITE`, `capabilities.canReorder`) ask for a
  session-order proposal (`POST .../order-proposals`, nothing written; WOD only, whole sessions, or WOD and Skills) and
  apply the weeks kept (`POST .../order`, one transaction, 409 when a session became locked). Past, logged, scored and
  competition days never move. Never shown to athletes. Sirius `/box/programming` and `/box/programming/order`.
- Internal API: Antares `/antares/internal/**` (membership check with the role, gym type and time zone; Aldebaran and
  Rigel → `http://antares-auth:8080`, `X-Internal-Secret`, 404 without it, excluded from the Traefik `/antares` route).
  Each calls it through its `client/AntaresClient` only. The gym's time zone lives in Antares (`gyms.time_zone`,
  `MANAGE_SETTINGS`, D267), cached 10 min by Aldebaran and Rigel.
- Events (lot F, D268 / D281 / D285): sol-commons `events` = outbox table in each service's schema (written in the business
  transaction by `EventPublisher`), relayed every second with publisher confirms to the RabbitMQ topic exchange
  `stellar.events` (routing key = type `<service>.<aggregate>.<fact>`), one quorum queue per consumer (`<service>.events`,
  DLQ after 5 deliveries), deduplicated by `processed_events`; lag in the `sol.outbox.*` gauges (D280, Grafana "Events" and its
  alerts in `monitoring/grafana`). Contracts in `apex.stellar.sol.events.contract`
  (`EventTypes`): `aldebaran.session.upserted|deleted` (box sessions only) → Rigel; `rigel.session.slots-changed`,
  `rigel.participation.confirmed|revoked` → Aldebaran (`sessions.planned_until`, `PLANNING` journals);
  `antares.membership.ended` → Rigel; `antares.gym.zone-changed` → Aldebaran, Rigel; `antares.gym.deleted` → Aldebaran,
  Rigel (D315: the gym's sessions, WODs with their scores, settings and planning deleted; a score done there on a public or
  personal WOD kept without a gym, records rebuilt, weeks marked stale); `rigel.booking.promoted`,
  `rigel.slot.cancelled-for-member`, `rigel.slot.place-freed` → Antares (one per member, lot G). Payloads carry ids and facts,
  never personal data. A new event = a record in `contract`, a constant, an `EventHandler` bean in the consumer.
- Planning (lot F, Rigel, D260-D282, physical boxes only, nothing for programs in v1): members of the box read tracks,
  the recurring week and classes (places taken, own booking) and book for themselves (window `booking_window_days`,
  capacity, no overlapping class of their own, 409 with a `code`); staff of any role see who is booked (D282), add a
  member (full or started class: walk-in), remove one, take attendance; `MANAGE_SCHEDULE` (new permission, Owner and
  granted Coaches) manages tracks, the recurring week ("from a day"), one-off classes, cancellations and settings;
  linking a class to a session by hand needs `WOD_WRITE` (automatic link: the single session of the track's type and
  discipline covering the day). A booked member is presumed present when the class starts (D266): their journal is
  pushed to Aldebaran, withdrawn on absence. "After" visibility opens at the end of the last linked class (D271).
  Lot G (D290-D307): a cancellation deadline set by the box (past it, a late cancellation counting as a missed
  class), a waitlist (the first eligible member waiting gets a freed place after the commit, until
  `promotion_margin_minutes` before the deadline; the place stays the waitlist's until a promotion pass ran, D311), missed classes (absences + late cancellations, excused by staff)
  blocking self-booking over a sliding period when the box sets a limit (`BOOKING_BLOCKED`).
  Notifications (D296-D307): Antares is the notification centre (`notifications`, facts only, text written by
  Sirius, purged after 90 days; `GET|POST /antares/notifications/me...`, read marks refused in a support session);
  it mails them after commit unless `users.planning_emails` is off, the address unverified or the account a demo.
  Sirius bell in the top bar (`@defer (on idle)`, panel lazy, count every minute while visible).
  Plans (D294-D295): `MANAGE_SETTINGS` defines them (unlimited, N a week / a month, pack; tracks opened),
  `MANAGE_MEMBERSHIPS` gives them over days; a member's plan bounds self-booking and the waitlist (`NO_PLAN`
  when the box requires one, staff exempt; `TRACK_NOT_IN_PLAN`, `QUOTA_REACHED`).
  Attendance (D298-D299): staff of any role read the box's attendance (`GET /rigel/gyms/{id}/stats`, per track, class
  time and week; `.../stats/members`, longest away first; a member's sheet), the athlete their own weeks
  (`GET /rigel/bookings/me/summary`); computed when read from the classes held, facts only.
  `SlotResponse.capabilities {canBook, canCancelBooking, canJoinWaitlist, canLeaveWaitlist, cancelIsLate, canManage,
  canTakeAttendance, canLink}`.
- Gym settings: `MANAGE_SETTINGS`; deletion and ownership transfer: holder or admin (`@security.isGymHolder`);
  memberships: `MANAGE_MEMBERSHIPS` (Antares `@security`).
- Aldebaran returns `WodResponse.capabilities {canModify, locked, canJudge, followedScored, followingWodId, canPublish, inProgram}` (computed per request, outside the
  WOD cache) so Sirius shows edit/delete only when allowed. Prefer this per-resource pattern for new
  features (e.g. scores) over replicating rules client-side.

Admin support session: a platform admin acts as a real (non-admin) user from Sirius `/admin/support`
(`POST /antares/admin/support-sessions {userId, reason}`). Antares sets a separate `support_token`
cookie (30-min session, never refreshed; the cookie outlives it so expiry is refused, D332; admin cookies untouched), records it in `support_sessions`, and
resolves requests as the target; writes are allowed and audited (`X-Auth-Actor-Id`). Expiry → 401
ProblemDetail `code=SUPPORT_SESSION_EXPIRED`, never a silent fallback to admin; password change,
account deletion and preference (language/theme/palette/unit system) updates → 403 `SUPPORT_SESSION_FORBIDDEN`
(athlete profile and body weights stay editable, audited);
Sirius keeps the admin's language/theme/palette/unit on screen. `/users/me` carries `supportSession` while active.

Account (lot H): Antares mails single-use links (password reset 30 min, e-mail verification 48 h;
hashed tokens in Redis, sent in the URL fragment) over generic SMTP (`MAIL_*` env vars, local Mailpit
`deneb-mail`, UI http://localhost:8025). An unverified address cannot join or request a gym (403
`EMAIL_NOT_VERIFIED`); registrations and reset requests are throttled per client IP (last
`X-Forwarded-For` entry, set by Traefik). A password reset ends every session (refresh token deleted,
older access tokens refused). Athlete profile (division, birth year, height, body weights): only the
division and the age group derived from the birth year are shared; the rest is private to its owner,
never on a leaderboard.

Demo data: Spring profile `demo` (set in `docker-compose.yml`, together with `e2e` for Antares), code in a
`demo` sub-package of each service (`apex.stellar.antares.demo`: seeder, `GET /antares/auth/demo`;
`apex.stellar.aldebaran.demo` + resource `demo/programs.json`: the demo programs of Spartacus (balanced, 12 weeks) and Zeus
(unbalanced, 6 days), centered on the seed day, with journals and scores; `apex.stellar.rigel.demo`: the planning of
Spartacus, tracks WOD and Haltéro, recurring week, three past weeks with bookings and attendance), so that retiring the demo = deleting those
packages (+ the Sirius sign-in section, see the Antares README). Gyms "Spartacus CrossFit" (physical), "Zeus
Programming" (virtual), "Pending Box" and their accounts (`DevDataSeeder`; `free@demo.test` shows its name on
public leaderboards). The accounts are **demo accounts** (D68): `users.demo`, addresses `<role>.<box>@demo.test`
(the whole `.test` TLD is refused at registration), a known password from configuration
(`application.demo.password`, `application-demo.properties` for the profile, `APPLICATION_DEMO_PASSWORD`
elsewhere; empty = nothing seeded; public on purpose, never the admin's), kept in production one day. The sign-in
page offers one-click persona buttons (password from `GET /antares/auth/demo`, 404 when none);
`UserResponse.demo` flags the account. **A demo account can never be a platform administrator**, enforced by
Antares (`User` refuses it, `getPlatformRole()` reports USER, database CHECK `chk_users_demo_not_admin`): never
work around it, and keep that rule (core, not in the `demo` package) until a migration drops `users.demo`. To
design before production: blocking password / e-mail / deletion changes on demo accounts and resetting their data.
Playwright fixtures are separate: profile `e2e`, package `apex.stellar.antares.e2e` (`E2eFixtureSeeder`: box "E2E Box"
without auto-subscription, its Owner, judge and two athletes; virtual program "E2E Prog", its Programmer and athlete; an
account without gym for the password reset journey; `*@e2e.test`, ordinary non-demo users, password
`application.e2e.password`), so the journeys depend on no demo data.

## Working on a roadmap lot

Rules common to every lot session (the brief of a lot only lists what is specific to it):

- Create `feature/<topic>` before the first change; never switch to another branch. One lot writes at
  a time, in the main folder (no worktree).
- Code, comments and commits in English; visible text in FR + EN (skill `i18n-pair`). Rights live in the
  backends, Sirius follows `capabilities`. Schema changes only through Flyway (skill `flyway-migration`).
- No Claude attribution line (`Co-Authored-By`, "Generated with") in commits or PRs (the
  `.claude/hooks` hook blocks it). Commit only on the user's yes, proposing a commit at the end of
  each phase.
- Tests: targeted while working, the full suite of each touched service before proposing a commit
  (skill `run-tests`). ITs share one database: never depend on order or on another test's data.
- Run `/code-review medium` on the branch before opening a PR and fix the confirmed findings.
- Browser checks on the local stack only: `http://localhost:4200` with the demo accounts
  (`docs-private/comptes-test/comptes-demo.md`, password = `application.demo.password`, never repeated in chat).
  Claude never types credentials on the `*.stellar.apex` hosts. Never an admin account, except D308: one platform
  admin account dedicated to Claude, a real account (never a demo account, D68), created, promoted and signed in by
  the user (Claude never types its password), used only on the local stack (`http://localhost:4200` and the
  fictitious `*.stellar.apex` hosts, which resolve to 127.0.0.1); deleted, and this exception removed, as soon as
  the app's final name is chosen and applied (at the latest before pre-production, roadmap §6).
- Anything outside the brief is reported to the steering session in one line at once; a big addition
  goes in its own PR.
- Handover note in `docs-private/roadmap/lot<x>-passation-<theme>.md`, project notes in
  `docs-private/<theme>/` (French kebab-case, git-excluded, never committed).
- CI: the single required check is `ci-ok`. Merge only on the user's explicit OK; auto-merge only if
  the user asks (Dependabot minor/patch PRs are auto-merged by workflow once `ci-ok` is required).

## Conventions

- Backends (Antares, Aldebaran), decided at lot D (2026-11-15):
  - Packages by layer, flat: `controller` → `service` → `repository`, `model/entities`, `model/enums`, `dto`,
    `mapper`. No feature sub-package except `demo` / `e2e` (deleted in one go) and the technical split of
    `repository` (`jpa` / `redis` in Antares). If `service` grows too much, the whole service is reorganized
    at once (architecture audit of lot I), never one lot at a time.
  - Every table has an entity in `model/entities` and a Spring Data repository (`ddl-auto=validate` then checks
    its schema at startup); upserts and bulk marks are `@Modifying` queries (native `ON CONFLICT` if needed).
    `JdbcTemplate` only in `demo` (reads another schema).
  - Pure rules (`CatalogRules`, `BalanceCalculator`...): `final` classes with static methods, flat in `service`,
    no Spring nor database, unit tested; their internal objects are package-private, and what leaves them for a
    DTO is a record (or the service converts it).
  - Dependencies: `dto` and `model` never depend on `service`, `controller` or `repository`; domain enums live
    in `model/enums`.
  - Sirius keeps its own layout by feature (`sirius-app/CLAUDE.md`); shared with the backends: the direction of
    dependencies and rights decided by the backend.
- Backend code, comments, Javadoc and commit messages in English. User-facing text is translated
  (FR + EN) on both sides: `messages*.properties` in backends, `sirius-app/src/assets/i18n/{fr,en}.json`.
- Lombok is limited to its current uses (`@RequiredArgsConstructor`, `@Slf4j`, `@Getter` / `@Setter` /
  `@Builder` on entities); never `@Data`, `@EqualsAndHashCode` or `@Value` on a JPA entity, and keep
  relations out of `@ToString`. New DTOs are Java records. MapStruct stays. A gradual exit from Lombok
  is to be considered at lot I.
- Schema changes go through new Flyway migrations (`src/main/resources/db/migration`, schemas
  `antares` / `aldebaran`, `ddl-auto=validate`); never edit an applied migration. **Temporary exception
  (D67):** while there is no real database, the history is folded into `V1__Baseline.sql` per service
  (done at lot N, schema checked equal with `pg_dump --schema-only`); it is folded once more at the end
  of the roadmap, before the first production release, then the rule applies without exception.
- Default branch `main`; dependabot opens most PRs. Branch before committing; commit only when asked.
- Frontend DTOs in `sirius-app/src/app/api/**/models` mirror backend DTOs: change both together.
- Muscle 3D model: `muscles.code` (frozen, derived once from the medical name, never `medical_name`) links a muscle to
  the Sirius model. The table, the pipeline and the procedure to add a muscle are in `sirius-app/tools/muscle-model`.
- Catalog: a movement variant is the `equipment` / `techniques` of the movement and of the WOD movement
  (Aldebaran rejects values the movement does not allow), never a new movement or a note. Lot M model:
  one "counts for" rule per technique type, chained and "either" movements, role adjustments per
  technique, usual names with no identity of their own, records read through what counts for them. Muscles have
  one functional group level (`parent`, same region). Never use a movement name absent from the catalog.
  A WOD line (lot E, phase 5 ter): its usual name fixes its identity (load position, reception, amplitude, rotations),
  one equipment per slot, load techniques need a load they take (one arm / alternating with bells, weighted never
  with an implement, weightlifting receptions and starts with a bar or dumbbells, unless a usual name fixes the
  combination; a burpee's bar or dumbbell is an obstacle, never a load, unless the burpee lifts it: Burpee Deadlift), the implied equipment is never written, the box
  is equipment (no BOX technique), and the movement's prescription sheet (`quantities`, `height_kind` BOX / TARGET / DEFICIT / PLATFORM, each but TARGET only with its box or technique,
  `advancing`, derived `loadable`) bounds what it prescribes;
  Aldebaran checks it all (400), Sirius only offers what fits.
- WODs: `wodType` = category of format (`FOR_TIME`, `AMRAP`, `EMOM`, `TABATA`, `FOR_LOAD`, `FOR_QUALITY`)
  with a sub-category `structure` (For Time: `ROUNDS`, `SINGLE`, `SCHEME` = Fran 21-15-9, `CHIPPER`,
  `LADDER` = rungs / pyramid; AMRAP `ROUNDS` / `LADDER` / `MAX_REPS`; EMOM `EVERY_MINUTE` / `EVERY_X` /
  `INTERVALS` / `DEATH_BY`; Tabata `CLASSIC` / `CUSTOM`; For Load `SETS` / `SCHEME` / `MAX` / `COMPLEX`
  with `WodMovement.complexGroup`; For Quality `PRACTICE`), optional `category` (Girls, Hero, Open...),
  structure in fields, not in a free scheme: `rounds` (Helen = For Time + 3 rounds), `restSeconds`,
  `workSeconds` (intervals, Tabata), `ladderStart`/`ladderStep` (ascending ladder, Death by), `repScheme`
  for a descending ladder or strength sets, carried load `carriedLoad(Female)` (vest / backpack, lot E rules in `WodRequest.rules`, blocks, relay groups), buy-in / buy-out lines
  (`WodMovement.segment`);
  `scoreType` as officially scored (EMOM such as Chelsea = `ROUNDS`, 1RM = `WEIGHT`, every AMRAP =
  `REPS` stored as total reps, shown/entered as rounds + reps when the WOD has `repsPerRound`),
  optional official tiebreak text (`tiebreakEn/Fr`); a score's tiebreak is always optional.
  WOD texts are FR/EN pairs (`*En` / `*Fr`); men/women pairs for load (`weight`/`weightFemale`), calories and
  box/target height, a shuttle `length` (between the two lines, one rep = out and back), stored in the prescribed unit and converted only for display (user preference
  `unitSystem` in Antares, Sirius `UnitService`). Put a measurable prescription in these fields, not in
  the notes. Format profiles (Aldebaran `FormatProfiles`, `WodReferenceData.formatProfiles`) say what each
  format / sub-category takes: Aldebaran refuses the rest (400), Sirius shows only those fields
  (`wod-editor/format-profile.ts`). The family (`category`) is set by admins only (D200).

## Gotchas

- Wording: CrossFit French keeps English jargon. Physical gym = "box" (FR/EN), virtual gym = "prog"
  (FR) / "program" (EN), roles Owner / Programmer / Coach / Athlète; code keeps `gym`.
- `.env` (secrets) is git-ignored: never print or commit it.
- The catalog (muscles, movements, catalog WODs) never enters git: it is frozen by
  `aldebaran-training/tools/catalog/generate_catalog.py` into private repeatable migrations
  (`aldebaran-training/src/main/resources/db/catalog/R__*.sql`, git-ignored; upsert by stable code, never a
  deletion; see the Aldebaran README). Never commit them, and never push an image built with them to a
  public registry. Older local `*.csv` backups stay git-ignored too.
