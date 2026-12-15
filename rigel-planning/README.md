# Rigel Planning API

Planning backend of StellarApex (lot F): the classes of the physical boxes. A box describes its
**tracks** ("WOD", "Haltéro"...) and its **recurring week**; Rigel writes the dated **classes** over a
sliding horizon, its members **book** them, and staff take **attendance**. A stateless Spring Boot
service behind Traefik, like Aldebaran.

## Tech Stack

* **Framework**: Spring Boot 4.1, Java 25
* **Security**: Spring Security 7 (stateless), identity received from Antares via Traefik Forward Auth
  (sol-commons `ForwardedAuthFilter`)
* **Database**: PostgreSQL (schema `rigel`, Flyway)
* **Cache**: Redis (a box's type and time zone read from Antares, 10 min)
* **Events**: RabbitMQ (`mira-broker`) through the sol-commons outbox
* **API Docs**: Springdoc (`/rigel-docs`, aggregated by Bellatrix)
* **Tests**: JUnit 5, Mockito, Testcontainers (PostgreSQL, Redis, RabbitMQ)

## How to Build

From the project root (root Maven reactor):

```bash
./mvnw -pl rigel-planning -am verify
```

Unit tests (`*Test`) and integration tests (`*IT`, Docker required). All ITs share one context and one
set of containers; tables are emptied before each test, the scheduled tasks are off (tests call them),
Antares is mocked (`BaseIntegrationTest.antaresClient`).

Docker image (root context): `docker compose build rigel-planning`. Port 8082, base path `/rigel`.

## Model (schema `rigel`)

| Table | Content |
|---|---|
| `tracks` | A line of classes of a box: name, session type and discipline (copied from Aldebaran, D263), color, order |
| `recurring_slots` | The recurring week in the box's local time: day, start, duration, capacity, coach, `valid_from` / `valid_until` |
| `slots` | Dated classes: local day and time, instants, capacity, coach, status, note, linked session, `started_at`, `promotion_due_at` (a freed place still owed to the waitlist, D311) |
| `bookings` | One row per member and class (booking again reactivates it): status (`BOOKED`, `WAITLISTED`, `CANCELLED`, `EXPIRED`), cancel reason, source, attendance, `waitlisted_at`, `promoted_at`, `late_cancel`, `excused` |
| `gym_planning_settings` | Booking window (default 14 days, 1-60), cancellation deadline (minutes, 0 = none), promotion margin (default 30 min), missed-class limit (null = off) and period (default 30 days), `plans_required` |
| `plans`, `plan_tracks` | Plans of a box (lot G, D294): name, kind (`UNLIMITED`, `WEEKLY`, `MONTHLY`, `PACK`), classes per period (null for unlimited), tracks opened (none = all), order, `archived_at` |
| `member_plans` | A plan given to a member over local days `valid_from` / `valid_until` (included, null = no end; required for a pack), never two overlapping |
| `session_refs` | Projection of the boxes' Aldebaran sessions, from their events |
| `outbox_events`, `processed_events` | sol-commons events |

Gyms, users and sessions belong to Antares and Aldebaran: ids only, never a foreign key.

## Rules

- **Classes written ahead (D262)**: every write of the recurring week and an hourly task write the
  missing classes up to `booking_window_days + 7` days (idempotent: unique `(recurring_slot_id,
  local_date)`, advisory lock per box). A class already begun is never written.
- **Recurring week "from a day" (D265)**: a change closes the row the day before and opens a new one
  (or changes it in place from its first day). Classes from that day without bookings are written
  again; booked ones keep their members and take the new time, duration, capacity, coach and track
  (on another day of week they stay as one-off classes). Removing a class from the week deletes its
  coming classes, or cancels them when booked.
- **Class**: one-off classes, exceptions (time, duration, capacity before the start; coach and note at
  any time), cancellation before the start (bookings cancelled with it), deletion of a one-off
  only, with no booking, wait or late cancellation (a missed class is never erased, D293).
- **Booking (D265)**: a member of the box (any role) books for themselves from `booking_window_days`
  before the class until it starts, when a place is free and no class of theirs overlaps it (409 with
  `code` `CLASS_FULL`, `BOOKING_NOT_OPEN`, `CLASS_STARTED`, `CLASS_CANCELLED`, `CLASS_OVERLAP`,
  `WAITLIST_PRIORITY`). The
  class row is locked (`SELECT … FOR UPDATE`) and the member serialized (advisory lock). Staff of any
  role add any usable member of the box (checked by Antares), full or started class included (walk-in,
  present), and remove one at any time.
- **Cancellation deadline (D291)**: `cancellation_deadline_minutes` before the start (0-1440, 0 = none).
  Past it the member still cancels, but the cancellation is late (`late_cancel`) and counts as a missed
  class; staff removals are never late. `SlotResponse.cancellationDeadline`, `capabilities.cancelIsLate`.
- **Waitlist (D292)**: a member joins only a full class, with every other check of a booking
  (`CLASS_NOT_FULL` otherwise); order of arrival (`waitlisted_at`, id), no limit, the position is
  computed. A freed place (cancellation, removal, capacity raised, membership ended) goes after the
  commit to the first member still eligible (blocked or overlapping: skipped, keeps their rank), booked
  with source `WAITLIST`; their other overlapping waits are withdrawn (`PROMOTED_ELSEWHERE`). Promotion
  stops `promotion_margin_minutes` before the cancellation deadline (the promoted member can always
  cancel freely); then the place is open to all. Waits left at the start become `EXPIRED`. A task
  catches up every minute (`WaitlistService.promoteAll`).
- **Waitlist priority (D311, amends D292)**: the transaction that frees a place sets `slots.promotion_due_at`
  (`PlaceFreed.mark`); a complete promotion pass clears it, whether someone got the place or not, and a failed
  pass (Antares unavailable) leaves it for the catch-up. Meanwhile, while the promotion runs and someone else
  waits, a member cannot book the place for themselves (409 `WAITLIST_PRIORITY`, `bookingRefusal`) but may join
  the waitlist; staff still add a member.
- **Waitlist entries left (D312)**: `BookingResponse.leftWaitlist` and `MemberClassResponse.leftWaitlist` = cancelled
  while only waiting (left by the member, removed by the box), never a booked place nor a missed class. A place
  booked directly clears `waitlisted_at`.
- **Missed classes (D293)**: an absence marked by staff on a booking, or a late cancellation, not excused
  by staff (`PUT …/excuse`). With `no_show_limit` set, a member with that many missed classes over the
  last `no_show_period_days` cannot book nor wait for themselves (`BOOKING_BLOCKED`, `blockedUntil` in
  the ProblemDetail) until the oldest counted one leaves the period; computed, never stored
  (`PenaltyRules`). Staff can still add them.
- **Plans (D294-D295)**: optional. A member's plan of the class's day opens its tracks (`TRACK_NOT_IN_PLAN`)
  and counts their booked classes of its period (Monday-Sunday week, calendar month, or the whole pack,
  always within the plan's days): at the limit, self-booking and joining the waitlist are refused
  (`QUOTA_REACHED`, 409) and the waitlist skips them. Without a plan a member books freely, unless the box
  sets `plans_required` (`NO_PLAN`); staff of any role are exempt from that rule. Staff still add a member
  beyond the plan (counted). A plan given is archived, not deleted, and its kind no longer changes. A
  membership ended closes the member's plans the same day (coming ones deleted). Pure rules: `PlanRules`.
- **Attendance (D266)**: when a class starts, a task (every minute, one instance at a time) opens it:
  the booked members are presumed present and, if the class is linked, their journal is pushed to
  Aldebaran (`rigel.participation.confirmed`). Staff mark absent (journal withdrawn when the member
  takes part in no other class of the session) or present.
- **Link to a session (D276)**: a class links automatically to the single session of its box with the
  track's type and discipline covering its day; none or several: no link. Staff with `WOD_WRITE` link
  by hand (never undone by the automatic link, only by the session's deletion or a move away from the
  class's day) or give the class back to the automatic link. A started class moving between sessions
  moves its participants' journals. Each change sends Aldebaran the end of the session's last class
  (`rigel.session.slots-changed`: "after" visibility, D271).
- **Time zone (D267)**: the box's zone lives in Antares. The recurring week is in local time, classes
  are instants with their local day and time; a local time skipped by a daylight-saving change moves
  forward, an ambiguous one takes the first occurrence. A zone change moves the coming classes at
  constant local time.
- **Membership ended** (Antares event): the member's coming bookings are cancelled
  (`MEMBERSHIP_ENDED`), they no longer coach coming classes nor the recurring week.
- **Programs**: no planning for a virtual program in v1 (D261, 400 on writes).
- **Attendance (D298-D299)**: computed when read (`AttendanceService`, pure figures in `AttendanceStats`),
  nothing stored, over the classes held (begun, not cancelled): booked = present + absent, present = booked and
  not marked absent (presumed present, D266), fill rate = booked / places, presence rate = present / booked,
  unserved = waits never promoted (`EXPIRED`). Facts only, never an alert.

## Rights (D264)

| Action | Who |
|---|---|
| Read tracks, recurring week, classes (places taken, own booking) | Usable members of the box, admin |
| See who is booked (`GET /slots/{id}` → `bookings`) | Staff of any role (D282), admin |
| Book / cancel / join or leave the waitlist for oneself | Member of the box, any role (cancel: before the start) |
| Add / remove a member, remove from the waitlist, attendance, excuse a missed class | Staff of any role |
| Tracks, recurring week, one-off classes, exceptions, cancellation, settings (`plansRequired` included) | `MANAGE_SCHEDULE` |
| Read the plans of the box | Usable members |
| Create, change, archive plans | `MANAGE_SETTINGS` |
| Give, change, delete a member's plan | `MANAGE_MEMBERSHIPS` |
| Read a member's plans | Staff of any role, the member |
| Attendance of the box, of each member, a member's planning sheet | Staff of any role (D298) |
| Link a class to a session by hand | `WOD_WRITE` |

`SlotResponse.capabilities {canBook, canCancelBooking, canJoinWaitlist, canLeaveWaitlist, cancelIsLate,
canManage, canTakeAttendance, canLink}` (and `bookingRefusal`, the code a booking would get),
`TrackResponse.capabilities {canModify}`, `PlanResponse.capabilities {canModify}`, `MemberPlanResponse.capabilities {canModify}`. A resource that does not exist answers 404, never 403.

## API Endpoints (`/rigel`)

```
GET    /gyms/{gymId}/tracks                        POST (MANAGE_SCHEDULE)
PUT    /tracks/{id}                                DELETE = archive (no recurring class left)
GET    /gyms/{gymId}/recurring-slots               POST (validFrom, today by default)
PUT    /recurring-slots/{id}?from=YYYY-MM-DD       DELETE /recurring-slots/{id}?from=YYYY-MM-DD
GET    /gyms/{gymId}/slots?from&to                 (31 days at most)
GET    /slots/{id}                                 bookings for staff only
POST   /gyms/{gymId}/slots                         one-off class
PATCH  /slots/{id}                                 time, duration, capacity, coach, note
POST   /slots/{id}/cancel                          {note}
DELETE /slots/{id}                                 one-off without booking, wait or late cancellation
PUT    /slots/{id}/session                         {sessionId | null, automatic}
POST   /slots/{id}/bookings                        {} for oneself, {userId} for staff
DELETE /slots/{id}/bookings/{userId}
PUT    /slots/{id}/bookings/{userId}/attendance    {attendance: PRESENT | ABSENT}
PUT    /slots/{id}/bookings/{userId}/excuse        {excused} (staff)
POST   /slots/{id}/waitlist                        join (oneself)
DELETE /slots/{id}/waitlist/{userId}               leave (oneself or staff)
GET    /bookings/me?from&to                        the caller's classes, every box (waits included)
GET    /bookings/me/next                           next booked class, else next wait (204 when none)
GET    /bookings/me/missed                         missed classes and blocking, per box
GET|PUT /gyms/{gymId}/settings                     booking rules (MANAGE_SCHEDULE); zone read-only
GET    /gyms/{gymId}/plans                         POST (MANAGE_SETTINGS)
PUT    /plans/{id}                                 DELETE = archive once given, else delete
GET    /gyms/{gymId}/member-plans                  plans holding today (staff)
GET    /gyms/{gymId}/members/{userId}/plans        POST (MANAGE_MEMBERSHIPS)
PUT    /member-plans/{id}                          new days; DELETE
GET    /me/plans                                   the caller's plan per box, used and period
GET    /gyms/{gymId}/stats?from&to                 attendance (staff, 92 days at most): totals, per track,
                                                   per class time of the week, per week
GET    /gyms/{gymId}/stats/members?from&to         each usable member (Antares list): classes done, absences,
                                                   late cancellations, last class, plan; longest away first
GET    /gyms/{gymId}/members/{userId}/planning     a member's sheet (staff): 8 weeks back, 14 days ahead, missed
GET    /bookings/me/summary?weeks=8                the caller's weeks per box: booked, done, absent, late (1-26)
```

Users are ids: names come from Antares `POST /antares/users/display-names`.

## Events

Consumed (queue `rigel.events`): `aldebaran.session.upserted` / `deleted` (projection `session_refs`,
links recomputed), `antares.membership.ended`, `antares.gym.zone-changed`, `antares.gym.deleted` (D315: the box's
settings, tracks, recurring week, classes with their bookings, plans and session references deleted). Published:
`rigel.session.slots-changed`, `rigel.participation.confirmed` / `revoked` (to Aldebaran), and one notice per
member to Antares (lot G, `MemberNoticeService`, D296): `rigel.booking.promoted` (place obtained from the
waitlist, with the box-local end of the free cancellation and the waitlists withdrawn),
`rigel.slot.cancelled-for-member` (each member booked or waiting when the box cancels a class, with its note),
`rigel.slot.place-freed` (each member still waiting when a place frees after the promotion ended). Mechanism and
contracts: `sol-commons` README.

## Scheduled tasks (safe on several instances, D280)

- Classes written over the horizon: every hour (`application.planning.generate-cron`), locked per box.
- Classes opened at their start (waits expired), then waitlist promotions caught up: every minute
  (`application.planning.open-interval-ms`), one instance at a time (`pg_try_advisory_xact_lock`).
- `application.planning.tasks.enabled=false` turns both off (tests).

## Demo data

Profile `demo`, package `apex.stellar.rigel.demo` (`DemoPlanningSeeder`): the planning of "Spartacus
CrossFit" (tracks WOD and Haltéro; Monday to Friday 7:00, 12:15, 18:00, 19:00, 20:00, 14 places;
Saturday 10:00, 20 places; Haltéro Tuesday and Thursday 19:00, 8 places), three past weeks with bookings
and attendance of the demo athletes, and bookings in the coming days. Box and accounts are read from the
Antares schema; links to the Sparta program and journals come through the events. Seeds once (a box
with tracks is left as is). Lot G complement, once (no settings row yet, so an older base gets it too):
cancellation deadline 2 h, missed-class limit 4 over 30 days, a 12:15 class in two days of one place
with two athletes waiting, a late cancellation last week. Plans, once (no plan yet): Illimité, 3 cours /
semaine, Carte 10 cours, Haltéro (Haltéro track, 2 a week); the athlete holds the pack from today, the
multi-box account the unlimited plan, the hybrid account (a Coach) the Haltéro plan; plans stay optional.
Notices, once (a class cancelled with the demo note, or a notification of the athlete in Antares, marks it): the box cancels its
last coming class with bookings ("Box fermée pour travaux") and the athlete's next booking becomes a place
obtained from the waitlist, both sent to Antares as real notices (the demo bell). Deleting the package retires it.
