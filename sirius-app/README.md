# Sirius (Frontend)

Angular frontend of the StellarApex platform: navigation by spaces (Today, My training, My box,
Catalogue, Admin), daily sessions (week planning, staff session form, "Séance faite", journal), the class planning
of the boxes (bookings, attendance, recurring week),
movement and muscle catalog, WODs (list, detail, form), scores, account pages,
box/prog memberships and management, and the admin pages (boxes & programs, support). Mobile first, installable (PWA), available in French and English.

## Tech Stack

* **Framework**: Angular 22 (standalone components, signals, OnPush)
* **UI**: Tailwind CSS 4, spartan/ui (`@spartan-ng/brain` primitives + helm styles copied in
  `src/app/shared/ui`, on Angular CDK), ng-icons (Heroicons, Huge Icons, Lucide for helm)
* **PWA**: Angular service worker (production build), `public/manifest.webmanifest`
* **i18n**: ngx-translate (`src/assets/i18n/fr.json`, `en.json`)
* **Tests**: Vitest (jsdom) through `ng test`
* **Serving**: nginx (multi-stage `Dockerfile`, `nginx.conf`)

## Prerequisites

* Node.js 26
* The StellarApex Docker stack running, for local development against the real APIs

## Commands

```bash
npm ci              # install dependencies
npm start           # dev server on http://localhost:4200
npm test            # unit tests (single run)
npm run build       # production build (dist/sirius-app)
npm run e2e         # Playwright end-to-end journeys (local stack, see below)
npm run e2e:clean   # delete the data left by the e2e journeys (local database)
```

`npm start` proxies `/antares`, `/aldebaran` and `/rigel` to the local Traefik (`https://localhost` with
`Host: stellar.apex`, `proxy.conf.json`; the Docker stack must run) and rewrites the session cookies
for `localhost`, so the app on `http://localhost:4200` works with the dev seed accounts. It also proxies
`/grafana` (`Host: monitor.stellar.apex`): signed in on `:4200` with a platform admin,
`http://localhost:4200/grafana/` opens Grafana (Antares checks the admin session as on `monitor.stellar.apex`).

## Project Structure

```
src/app/
├── api/
│   ├── antares/      # models + services for auth, users, gyms, memberships
│   ├── aldebaran/    # models + services for muscles, movements, WODs, scores, sessions
│   └── rigel/        # models + services for the planning: tracks, recurring week, classes, bookings
├── core/             # guards, interceptors, layout, cross-cutting services
├── features/         # one folder per feature (list / detail / form + routes), lazy-loaded
├── shared/component/ # app components: page template, form field, list group/item/state, detail, movement
│                     # combobox, box/prog selector, palette picker, native select, coming soon...
└── shared/ui/        # spartan helm code (imported as @spartan-ng/helm/<name>)
src/palettes.css      # colour palettes × light/dark (--sa-* variables)
src/spartan.css       # spartan tokens and Tailwind colours mapped to the palettes
```

## Navigation

* **Spaces** (`core/layout/spaces.service.ts`): Today (`/today`, home) · My training (`/training`:
  journal of the sessions done and of the scores, personal sessions, records, review to come) ·
  My box (`/box`, members only: sessions, planning of a physical box, records board; programming balance for staff of any role; members and
  settings for staff holding `MANAGE_MEMBERSHIPS` / `MANAGE_SETTINGS`) · Catalogue (`/wods`, `/movements`, `/muscles`) · Admin (`/admin`, admins).
  Desktop: spaces in the top bar, the space's pages as tabs below it. Mobile: bottom tab bar.
* **Notifications** (lot G): a bell in the top bar (desktop and mobile) with the unread count (asked every minute
  while the tab is visible) opens the list: place obtained from a waitlist, class cancelled, place freed. A click
  marks it read and opens the class; "Mark all as read". Antares keeps them 90 days and also mails them unless
  My account › Settings › "Planning e-mails" is off.
* **Weekly balance** (`features/review`, lot D): My training › Balance shows the selected week and the 3 before
  (arrows, "current" badge): muscles worked in two tabs (moving / holding, each on its own scale, drawing shaded per
  zone, 7 region bars, each opening its muscles right under it), volume of 8 weeks, metcon minutes per time domain,
  strength share per lift with the lifts done close to the record, and the three modalities. One "?" next to the
  title explains it all in plain words. Facts only: no alert, no ratio. Data from Aldebaran `GET /balance/me`.
* **Programming balance** (`features/programming`, lot D'): My box › Programming balance, for the staff of any role
  (`AccessService.staffGyms`, guard `gymPermissionGuard('STAFF')`). The coach picks a cycle (Monday, 4 to 8 weeks), RX or
  the official Scaled versions and the optional blocks; the page shows the full week (radar of the movement patterns,
  each axis opening its details, regions, unusual sessions, axes concentrated on few days), the attendance profiles of
  3, 4 and 5 days in alert, and a profile picked or composed with day chips, drawn against the full week. An unusual
  session on a competition day carries a "Competition" badge and says the volume is expected. Notes tell
  when the cycle is only partly programmed, when no official Scaled version exists (Scaled is then disabled) and why a
  profile size is missing (a 4-day box has no 4-day profile: it is the full week). Rules and thresholds live in Aldebaran (`GET /programming/gyms/{gymId}/balance`); athletes never see it.
  Writers open **Propose an order** (`/box/programming/order`): the mode (WOD only, whole sessions, WOD and Skills), the
  strength-day option and pins, then each week before and after with the moves in words; the weeks kept are applied
  after a confirmation.
* **Records** (`features/records`, lot C): My training › Records is the user's records board: one tile
  per lift or named variant (1RM, else the estimated 1RM, with "+5" or "PR" for a record of the last 30 days), family
  chips, the CrossFit Total with its three lifts, and the lifts not tested yet. A tile opens the lift
  (`/training/records/:id`, also on the movement page): RM table (estimates muted), % table of the
  1RM, variants, 1RM progression (`GET /aldebaran/records/me/progress`) and the canonical tests. A record
  proved by another variant (a Power Clean for the Clean) names its source.
  My box › Leaderboards is the records board of the box (`GET /aldebaran/records/gyms/{id}`): lift
  chips, RM segments, folded division / age group filters, podium, the user's line pinned with the
  gap to the athlete above, names from Antares. WOD leaderboards also filter by age group (CrossFit Open
  brackets). A line prescribed as a percentage (`percentOfRm`, written in the quick editor's For Load
  lines) shows the user's load as a pill ("96 kg", dashed "≈ 94 kg" from the estimated 1RM) with its
  source under the line ("80% of your 1RM (120 kg, 12 Oct)"), rounded to 1 kg / 2.5 lb, or a link to
  log the RM.
* **Displayed box/prog** (`core/services/display-gym.service.ts`): selector in the top bar when the
  user has several usable memberships; one box/prog or all, remembered on the device. A display
  filter only (Today, journal): never sent to the APIs, rights stay per resource.
* **Today**: today's sessions of the displayed box/prog and personal ones (`GET /aldebaran/sessions`
  for today: WOD of the day, specialties of the week) with "Séance faite", then the latest scores and
  PRs from `GET /aldebaran/scores/me`.
* **Sessions** (`features/sessions`): My box › Sessions is the week of the displayed box/prog (one
  row per day, specialties apart; frames with block themes; Owner/Programmer/Coach with `WOD_WRITE`
  get "New session"). The session page shows the frame, then the content when its visibility policy
  opens it (`SessionResponse.capabilities`): "Séance faite" (journal, every block ticked, untick what
  was skipped), per-block scores (score form with sets and "Submit for verification" on a competition
  block), the judge's queue of submitted scores, and for staff edit (also once logged: scored blocks are read-only with an explanation, checked blocks
  cannot be removed, date and type are fixed), delete (until someone logged it)
  and the visibility dialog. The session form (staff and personal) stays light: type and day,
  visibility on one line, title and coach's word folded; Skill and WOD blocks from the start (not
  removable in a WOD session), warm-up always first, cool down always last (text only), accessory /
  finisher optional; blocks are lettered A, B, C from their order and carry a theme shown in advance.
  Each block's WOD is written with the WOD editor or borrowed (a standalone WOD; "Program in a
  session" on a WOD page prefills it, as a competition block for an official one). The default
  policy sits in My box › Settings, next to the box's time zone (Antares, used by sessions and the planning).
* **Planning** (`features/planning`, lot F, Rigel; physical boxes only): My box › Planning (`/box/schedule`) shows
  the classes of a box day by day (week navigation, a choice of the 7 days) with "Book" / "Cancel", full classes,
  the day booking opens and cancelled classes (struck, with the box's note), and "My bookings" (upcoming ones, then
  past ones with attendance; classes of every box, two weeks back and ahead). A class page (`/box/schedule/classes/:id`)
  shows time, duration, coach, places and the linked session; staff of any role see who is booked, add a member
  (also a full or started class), remove one and take attendance once the class started (Present / Absent, no choice
  = presumed present); `MANAGE_SCHEDULE` changes time, duration, capacity and coach, cancels the class with a note or
  deletes a one-off class without booking; `WOD_WRITE` links another session of the day or gives the class back to
  the automatic link. My box › Planning › Recurring week (`/box/schedule/manage`, `MANAGE_SCHEDULE`): tracks (name,
  session type and discipline of the automatic link, colour), the week (one day at a time on a phone, seven columns
  on a desktop) changed "from a day" (booked classes keep their members), one-off classes and the booking window.
  Every button follows `SlotResponse.capabilities`; Rigel answers refusals (full, overlap, not open...) as localized
  ProblemDetails. The session form says when "after" opens from the planning (`plannedUntil`).
  Lot G: a full class offers "Join the waitlist" (position shown, leave at any time; a freed place is given by Rigel
  and shows as "Place obtained from the waitlist"), the free-cancellation deadline shows on the class and a late
  cancellation asks for confirmation; "My bookings" lists missed classes and a blocking per box; staff see the
  waitlist, remove from it and excuse a missed class; the settings add the cancellation deadline, the promotion margin
  and the missed-class rule. Today shows a "Next class" card (`features/planning/next-class`).
  Plans (lot G, `features/planning/plans`): My box › Settings lists the box's plans (`MANAGE_SETTINGS`: unlimited, per
  week, per month, pack, tracks opened), My box › Members gives one to a member over days ("Plan", `MANAGE_MEMBERSHIPS`),
  "My bookings" shows the caller's plan and what they used, and a refused class says why (plan needed, not in the plan,
  plan used up). The recurring week settings add "Plan required to book".
  Attendance (lot G, `features/planning/attendance`, staff of any role): My box › Planning › Attendance
  (`/box/schedule/stats`, 4 or 12 weeks) shows the fill and presence rates, per week (booked / present bars), per
  track, per class time (least filled first), then the members, the longest away first; a member opens their
  planning sheet (`/box/schedule/members/:userId?gym=`: plan, missed classes, coming and past classes). "My
  bookings" shows the athlete's last 8 weeks (booked / done) per box.
* **WOD editor** (`features/wods/wod-editor`, every WOD: WOD pages, session blocks and My training › My WODs):
  six tabs (WOD, Movements, Team, Scaled, Advanced, Preview), saved from any tab. WOD: two rows of chips, the
  category (For Time, AMRAP, EMOM, Tabata, For Load, For Quality) then its sub-category (For Time: Rounds, Once,
  Scheme, Chipper, Ladder; For Load: Sets, Scheme, Max, Complex...), with the usual score type (changeable) and only
  the structure fields of the sub-category; no free rep scheme; title (generated when empty, and it keeps following
  the format until written by hand), family (admins only), notes and the other texts folded. Every field follows
  the format profile sent by Aldebaran (For Load › Max: no measure, reps, load or % RM). Movements: each line has a measure picked from the movement (run → distance, rower → calories,
  plank → time), the load / height its category needs, buy-in / cash-out lines, block and group, and folded options
  (women's reps, increments, cut-off, unbroken, bodyweight ratio, standard). Team: size, mode, composition, relay
  groups. Scaled: the official Scaled version (a line changed to another movement asks that movement's quantities:
  a run scaled to a row keeps its distance, to burpees only reps) and its format. Advanced: blocks, carried load (vest / backpack),
  partition, time gained, linked WOD, score mode. Preview: the whiteboard and the points to check (red dot on
  their tab, never blocking). The WOD page adds the publication (gym, public, competition; the public switch only
  with Aldebaran's `canPublish`).
* **PWA**: installable (manifest, icons, service worker in production builds); API calls are never
  cached; a toast offers to reload when a new version is ready.

## Rights in the UI

The backends enforce every rule; Sirius only adapts what it shows:

* `core/services/access.service.ts` answers every rights question (admin, memberships, gym
  permissions) from `GET /antares/users/me`.
* Resource-level flags come from the API, e.g. `WodResponse.capabilities` (`canModify`, `locked`).
* **My boxes & programs** (`/my-account/gyms`): memberships with role, status and permissions (each
  explained in one sentence), former memberships, leave / withdraw a request; join a box or program
  (`gyms/join`: search by name and type, enrollment code; the invitation link `/join?gym=&code=`
  pre-fills both, after sign-in or sign-up if needed); request a new one (`gyms/new`, admin approval).
* **Account e-mails** (`features/auth`): "forgot password" (`/auth/forgot-password`, same answer
  for any address), reset (`/auth/reset-password#token=...`, then sign in again: every session ended)
  and verification (`/auth/verify-email#token=...`, works signed out). Mailed links carry the token
  in the URL fragment, read and removed from the address bar by `auth-token.ts`. An unverified
  address (`UserResponse.emailVerified`) shows a badge and a resend button in My information and a
  notice on the join / request pages (`shared/component/email-verification-notice`).
* **Athlete profile** (`/my-account/athlete`): division (men/women), birth year, height, body weight
  history, typed and shown in the user's unit system (stored in cm / kg); only the division is
  shared. WOD detail: in a men/women pair, the value of the user's division is underlined and the
  other muted (`UnitService.loadPair` / `distancePair`). Leaderboards: All / Men / Women filter
  (all by default, as scores logged before a division was chosen have none).
* **Sign-in / sign-up `returnUrl`**: kept between the two pages and checked by
  `features/auth/return-url.ts` (app paths, or http(s) URLs on the current host and its subdomains for
  the admin tools behind Traefik); anything else goes to `/today` (no open redirect).
* **My box › Members / Settings** (staff with `MANAGE_MEMBERSHIPS` / `MANAGE_SETTINGS`): the managed
  box/prog follows the displayed one when allowed (picker when several). Members: pending requests
  first, status and role filters, validate / refuse / remove / ban / role and permissions as
  `MembershipResponse.capabilities` allow. Settings: name and description, enrollment code (copy,
  edit, regenerate), invitation link, auto-subscription; the owner/programmer also gets the danger
  zone (transfer to a member Antares marks `canBecomeHolder`, deletion after typing the name).
* **Admin › Boxes & programs** (`/admin/gyms`): approval queue by default, search, approve, reject,
  suspend, reactivate, with the requester and the active member count.
* **WOD catalogue** (`/wods`): public WODs only (Girls, Hero, CrossFit benchmarks, Open...), category
  and format filters from `GET /aldebaran/wods/facets`; admins create them. Personal WODs live in My
  training › My WODs (`/training/wods`, quick editor).
* **Admin › Balance control** (`/admin/balance`, lot D): the WOD lines that count nothing in the weekly balance
  (text not recognized, or no value of one set for its unit in the catalog), filtered by reason, with a link to the
  WOD. The WOD form warns under a line text the balance cannot read, without blocking (Aldebaran decides).
* **Admin support session** (`/admin/support`, admins only): search a user (2 characters minimum),
  filter by gym, role and membership status, or by account (no box or program, e-mail not
  verified, badge on each row), page through results, or pick one of the 5 accounts
  recently acted as; give a reason and act as them for 30 minutes
  (`core/services/support-session.service.ts`). A banner shows the target and
  the remaining time; password change and account deletion are hidden; language, theme and palette stay those of the admin's
  screen and are never saved to the user's account; when the session expires the
  app reloads the admin identity instead of refreshing tokens.

## Catalog Screens

* **Muscle page**: a square scene with the image of the muscle, then the 3D model (three.js, `@defer`) takes over: drag to
  rotate, pinch or Ctrl + wheel to zoom, one finger still scrolls the page vertically. The image stays without WebGL, in
  data saver mode or if the model fails; a muscle absent from the model shows its `imageUrl` or the "no image" icon. Under the
  scene, centred tiles for the group and its muscles, on the page of the group and of each muscle: the camera flies to the
  muscle picked without reloading the scene. Beside it, one box with the description and the movements using the muscle. The medical name follows the title when it differs. Short credit Z-Anatomy / BodyParts3D
  under the scene (CC BY-SA 4.0, sources and changes in `public/muscle-model/LICENSE.txt`). The model, its table and the procedure to add a muscle are in
  [tools/muscle-model](tools/muscle-model/README.md).
* **Benchmarks** (A12): under the whiteboard of a private WOD (box, personal, session block) that reads as a public one,
  « C'est Fran » links the public WOD (same structure, loads / heights / distances within 10 %, time cap ignored); its
  scores stay on its own WOD. The WOD editor's preview says it too, and in a session form offers « Emprunter Fran »
  (the block borrows the public WOD and joins its leaderboard), never for a competition block.
* **WOD detail**: the title, then two boxes that never repeat an information. Left: visibility,
  category, modalities and locked badges, score type, "My best score" (the PR with its level and rank, or a
  "Log my score" button), description and notes. Right, the gym whiteboard: the format with its duration ("AMRAP 20 minutes",
  "EMOM 10 minutes", or "For Time" with the time cap as a badge), the rep scheme, then one line per
  movement: quantity (reps omitted when they repeat the rep scheme, "14/12 cal", distance), name,
  variants and the men/women load and height ("61/43 kg", "60/50 cm"). Texts show in the user's
  language, falling back on the other one. The list shows "category / format" and filters on both.
  Below the boxes, "Leaderboard" ranks each athlete's PR by level, worldwide or, with the
  "My box(es)" / "My program(s)" boxes, in the user's boxes and/or programs only (names from Antares, others anonymous); the score form only
  asks the gym of a public WOD score to members of several gyms, and "My scores on this WOD" lists the user's scores (level, PR badge, notes) with
  edit/delete when the backend allows it, and opens the log/edit form: fields follow the score type
  (time or reps at the time cap, rounds on the minute for an EMOM, load in the user's unit, calories,
  distance). AMRAP scores are total reps; when the WOD has reps per round they are shown as
  "312 reps · 10 rounds + 12 reps" and can be typed either way (live conversion). The WOD form
  suggests the reps per round from the movements. WODs with an official tiebreak (Open) show it and offer an optional,
  collapsed tiebreak time. The WOD form proposes the usual score type of the chosen format.
* **Competitions**: the WOD form has a "Competition" toggle for physical gym WODs (never for a virtual
  programming, `MembershipSummary.gymProgramming`; a competition WOD is never public); the copy
  targets are physical gyms only. A WOD page offers "Program in a session" to users who program a box or
  a program (an Open WOD becomes a competition block of the box, copied by Aldebaran). A copy shows its
  gym next to its title and a link to its original on the right. On a competition WOD the judge
  (`capabilities.canJudge`) picks the athlete when logging a score (gym members from Antares); the
  leaderboard shows every score to judges (to verify them) and verified scores only to the others by
  default, with a "Verified" badge and Verify / Withdraw / edit / delete buttons when the backend
  allows them; the history shows "Verified by" / "Logged by".
* **Palettes**: My account → Settings → Appearance offers four colour palettes (Ocean by default,
  Chalk and iron, Volt, Rig red), each in light and dark, saved in the account (`palette`). Defined in
  `src/palettes.css` (`data-palette` + `data-theme` on `<html>`, `core/services/theme.service.ts`).
  `primary`, `secondary` and `accent` stay distinct in every palette: the weekly balance draws its three
  modalities with them (lot D, D88 bis).
* **Units**: a "Units" tab in My account (metric or imperial, `core/services/unit.service.ts`), saved
  in the account (`unitSystem`); without a choice it follows the language (French: metric). Values are
  converted for display only, rounded as gyms write them: loads (95 lb = 43 kg), heights (24/20 in =
  60/50 cm, 10/9 ft = 3/2.7 m) and distances (metric converts every imperial distance; imperial keeps
  runs and rows in m/km and converts only distances under 100 m to feet).

* **WOD form**: the movement is picked in a combobox listing the catalog's usual names
  (`GET /aldebaran/movements/usual-names`: "Power Clean" selects the Clean with its POWER technique); each
  movement can prescribe a number of sets (shown as "5 x 5" on the whiteboard).
  The movement's allowed equipment and techniques then appear as toggle chips grouped by type, one value per
  exclusive type (loaded from `GET /aldebaran/movements/{id}`); changing the movement clears them. Aldebaran
  rejects any other value.
* **Catalog homes**: Movements shows discipline buttons, family chips and cards (image or icon, simple variants or
  what a chain / either movement is made of, number of variants, the user's record); the search spans the whole catalog.
  Muscles shows region chips, the 3D model with the region in red and its groups and standalone muscles; the search spans every muscle.
* **Movements**: the search also finds usual names and their search terms. A movement page picks a variant
  (chips or usual-name shortcuts) and shows its name, description and adjusted roles
  (`GET /aldebaran/movements/{id}/variant`), its composition and its records. The admin form has tabs for the
  identity, variants, muscles and role adjustments, usual names, and chain components.
* **Muscles**: the list groups muscles by region, each functional group followed by its muscles; the
  form picks the group among the top-level muscles of the same region; a movement detail explains a
  group (its muscles) or a member (its group) in a tooltip. A muscle page lists the movements using it by
  role, with what brings the role (`GET /aldebaran/muscles/{id}/movements`). Coaching cues keep their line breaks.

## End-to-end tests

Playwright journeys that drive the real app on `http://localhost:4200` against the local Docker stack.
They are **not run in CI yet**.

Prerequisites:

* The Docker stack running (`docker compose up -d`: Traefik, Antares, Aldebaran, Rigel, RabbitMQ, PostgreSQL, Redis and Mailpit
  `deneb-mail` on http://localhost:8025, used to read the verification e-mail).
* The Playwright **fixtures** of Antares' `e2e` profile (`E2eFixtureSeeder`, active in the local `docker-compose.yml`):
  the box "E2E Box" (code `E2EBOX`, no auto-subscription) with its Owner, a judge (COACH with `WOD_WRITE` +
  `SCORE_VERIFY`) and two athletes, the virtual program "E2E Prog" (code `E2EPROG`) with its Programmer and an
  athlete, and an account without gym for the password reset journey (`e2e.*@e2e.test`, see `e2e/support/env.ts`).
  The journeys depend on no demo data.
  The password is read from Antares' `application-e2e.properties`; on another stack, activate the `e2e` profile there
  and set `E2E_PASSWORD`. The journeys create WODs, sessions and scores (purged at the end): never run them on a
  deployment that must stay clean.
* The Chromium binary: `npx playwright install chromium` (once).
```bash
npm run e2e                                   # every journey, desktop + mobile (375 px)
npx playwright test --project=desktop         # one project
npx playwright test competition               # one journey
npx playwright show-report                    # HTML report of the last run
npx tsc -p e2e                                # type-check the e2e code
```

`npm start` is launched by Playwright when nothing listens on :4200. Each journey creates its own data with a
timestamp in the names and the whole suite takes about a minute. Scored WODs and sessions with a journal cannot be
deleted from the UI (409), so every run purges the E2E data at its start (leftovers of a failed run) and at its end
(`e2e/cleanup/purge-e2e-data.sh` + `.sql`, through `docker exec` on the local `castor-db` container only: it refuses
to run otherwise). Filter: title starting with "E2E " **and** author among the demo accounts of the journeys, with their
scores, journals and blocks, the planning tracks named "E2E " of "E2E Box" with their classes and bookings, plus the
accounts `e2e+<timestamp>@test.local`; one transaction, row counts printed.
`E2E_KEEP_DATA=1` skips it; `bash e2e/cleanup/purge-e2e-data.sh` is a dry run (rollback), `npm run e2e:clean` applies it. Without it the week list (20 sessions at most) would hide the new sessions.
The registration journey runs on the desktop project only and deletes its account at the end (Account → Security).
Antares throttles registrations per IP (10 per hour by default; the local `docker-compose.yml` sets
`APPLICATION_SECURITY_REGISTRATION_MAX_PER_IP=100`, and the password reset limits to 100, for the `password-reset` journey,
desktop only too; recreate the container with `docker compose up -d antares-auth`),
and Traefik rate-limits the API per IP: runs retry 429s on their own.

| Journey | What it covers |
|---------|----------------|
| `sign-in` | protected deep link, sign-in, back to the `returnUrl`, sign-out |
| `register-and-join` | registration, unverified refusal, e-mail verification (Mailpit), join "E2E Box", its Owner validates |
| `wod-score-leaderboard` | box WOD, two scores, leaderboard order, locked WOD |
| `session-journal-lock` | Owner session (written + borrowed WOD), Athlete journal and score, per-block lock |
| `competition-verification` | competition block, score submitted, judge queue, verified score locked |
| `planning-booking` | Owner track and one-off class, athlete booking and "My bookings", Coach removes / adds the athlete, cancellation |
| `planning-waitlist` | Class of one place held by the Coach, athlete joins the waitlist, Coach cancels, athlete gets the place and finds it in the bell (opens the class) |
| `planning-attendance` | Coach opens the attendance from the schedule, finds the athlete among the members, opens their sheet |
| `planning-plan-quota` | Owner creates a one-class pack and gives it to the athlete over two days, athlete books the first class, the second is refused |
| `team-wod` | Owner writes a WOD for teams of 2, the athlete logs it with the second athlete, one team row on the leaderboard |
| `invitation-link` | Owner's invitation link, signed out → registration (desktop only) → verification → box pre-filled → request pending |
| `password-reset` | forgotten password, link by e-mail (Mailpit), new password, single-use link, sign-in (reset account only) |
| `language` | French in the settings, kept after a reload, back to English (second athlete) |
| `session-visibility` | session of tomorrow in "the day of" then "after": content hidden from the athlete, shown to the staff |
| `programmer` | virtual program: WOD and session without team or competition offered, read by its athlete |

## Docker

The image is built as part of the root `docker-compose.yml`:

```bash
# From the project root
docker compose build sirius-app
```
