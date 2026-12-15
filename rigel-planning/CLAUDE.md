# Rigel (planning API)

Spring Boot 4.1 / Java 25 service, base path `/rigel` (in each controller's `@RequestMapping`), port 8082, schema
`rigel` (Flyway). Lot F (design `docs-private/planning/lot-f-conception.md`, D260-D285) and lot G
(`lot-g-conception.md`, D290-D307): tracks, recurring week, dated classes, bookings, waitlist, missed classes,
plans and quotas, attendance of physical boxes. Model, rules, rights and endpoints in `README.md`.
Waitlist promotion runs after the commit (`PlaceFreed` → `WaitlistService`, one transaction per
candidate, same lock order as a booking); publish `PlaceFreed.mark(slot, now)` wherever a place frees (it also
sets `slots.promotion_due_at`, the waitlist's priority on the place until a promotion pass ran, D311).
`./mvnw -pl rigel-planning -am verify` (from the root): unit tests and `*IT` (Testcontainers PostgreSQL + Redis +
RabbitMQ, Docker required; `BaseIntegrationTest.as(request, userId, memberships)` sets the identity headers).

## Rules to keep

- Identity from sol-commons `ForwardedAuthFilter` (`StellarPrincipal`, no subclass). Rights in `security/PlanningSecurity`
  (`@planningSecurity` on gym ids) and `security/ResourceSecurity` (`@resourceSecurity` on resource ids: missing
  resource → true, the service answers 404). Self-booking, staff actions and attendance are checked in `BookingService`.
- Facts Rigel cannot know come from Antares (`client/AntaresClient`: gym type and zone, member role; 503 on failure,
  never allowed by default). Zone and type through `GymFactsService` (Redis cache, evicted on `antares.gym.zone-changed`).
  `antares.gym.deleted` → `PlanningEventService.gymDeleted` (D315: the box's planning deleted, past included).
  Every "today" goes through the `Clock` and the box's zone (`GymFactsService.today`).
- Pure rules: `Recurrence` (days, instants, horizon), `BookingRules` (self booking, deadline), `WaitlistRules`, `PenaltyRules` (missed classes, lot G), `AttendanceStats` (attendance figures, computed when read), `PlanRules`
  (plan periods, quota, tracks; `PlanService.checker` for a view of many classes). Linking: `SessionLinkService`
  (`autoTarget`, `relink` moves the participants of a started class). Events out only through `ParticipationService`
  (`confirm` / `revoke` / `slotsChanged`) and `MemberNoticeService` (notices to members through Antares:
  promoted, class cancelled, place freed), in the caller's transaction (`MANDATORY`). Every change of a linked class's
  times, status or link calls `slotsChanged` for the sessions involved.
- Concurrency (D280): bookings lock the class row (`SlotRepository.findByIdForUpdate`) and the member
  (`BookingRepository.lockMember`); writes of the recurring week and generation lock the box
  (`SlotRepository.lockGeneration`); the opening task runs on one instance (`tryLockTask`). Hibernate flushes inserts
  before deletes: flush after deleting classes that are written again.
- `model/enums/SessionType` and `Discipline` copy Aldebaran's (`EnumContractTest` reads Aldebaran's source): change both.
- Demo: package `demo` only (`JdbcTemplate` reads the Antares schema there, nowhere else).
