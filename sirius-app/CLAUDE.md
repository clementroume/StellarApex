# Sirius (Angular frontend)

Angular 22 standalone app, zoneless-friendly signals, Tailwind 4 + spartan/ui, ngx-translate, ng-icons,
Vitest (jsdom) through `ng test`. Commands: `npm test`, `npm run build`, `npm start` (see root `CLAUDE.md`;
the dev proxy targets the local Traefik `https://localhost` with `Host: stellar.apex`, and `/grafana` with
`Host: monitor.stellar.apex` (Grafana with the :4200 admin session), Docker stack required).

## Layout

- `src/app/api/<service>/{models,services}`: one Angular service per backend resource, DTO interfaces
  mirroring the backend (`antares` = auth/users/gyms/memberships, `aldebaran` = muscles/movements/WODs/
  scores/sessions, `rigel` = planning).
  URLs built from `environment.authUrl` (`/antares`) / `environment.trainingUrl` (`/aldebaran`) / `environment.planningUrl` (`/rigel`).
- `src/app/core`: guards, interceptors, layout (navbar, bottom-nav, space-nav, `spaces.service`, main-layout,
  support banner), cross-cutting
  services, shared models (`Slice<T>`, `ProblemDetail`).
- `src/app/features/<feature>`: `<x>-list`, `<x>-detail`, `<x>-form` + `<feature>.routes.ts`, lazy-loaded
  from `app.routes.ts` under the authenticated `MainLayoutComponent`.
- `src/app/shared/component`: reusable `list-*`, `detail-*`, `search-input`, `movement-combobox`
  (driven by the usual names, `usualNameOf` finds a line's name), `variant-picker` (chips by type, `toggleVariant` applies `exclusiveTechniqueSets`), `body-map` (front / back SVG by region,
  paths from MIT `react-native-body-highlighter`, licence in `src/assets/licenses`; `heat` mode = parts shaded 0 to 5 in the
  primary colour or the inherited `--heat-colour`, a picture without clicks; used by the weekly balance),
  `gym-selector` components (inline templates).
- `src/app/shared/ui`: spartan/ui helm code (styles copied from the spartan CLI, ours to edit), imported as
  `@spartan-ng/helm/<name>` (`tsconfig.json` paths) on top of `@spartan-ng/brain` (pinned version).
  A brain bump (also inside a Dependabot group PR) can break the copies (1.9.0: `BrnAvatar` lost `_image`):
  diff the copies against `libs/helm/<name>/src/lib` of the spartan repo at that tag and fix them in the same PR.
  Keep the local fixes then: `accordion-trigger` puts its chevron visibility classes on a `span` (ng-icon's unlayered
  host style beats a layered `hidden`, both chevrons showed).

## UI primitives (D42: spartan/ui)

- New interactive widgets (combobox, select, dialog, sheet/drawer, menu, tabs, toast, date picker...)
  use spartan brain + helm, wrapped in `shared/component`; never hand-write ARIA/keyboard handling.
- No DaisyUI any more. The spartan preset is NOT imported: `src/spartan.css` keeps its state variants
  and maps every Tailwind colour and spartan token to the palette variables (`--sa-*`). Brand colours
  keep the app meaning (`primary`, `secondary` = records/PR, `accent` = third chart colour, the three distinct in every palette, with
  `*-content` for text on them); in helm code, spartan's subtle `secondary`/`accent` are `muted`.
- App pieces: `app-page` (page template, `[pageTitleAside]` slot next to the title), `app-form-field` (label + input group + error),
  `appNativeSelect` (native select keeping `ngValue`), `app-section-divider`,
  `app-coming-soon` / `SpacePlaceholderComponent` (route data), `choice-track`, `hero-card` and `switch` CSS
  utilities. Toggle filters are buttons with `aria-pressed`; dialogs trap focus (CDK), close on Escape
  and give focus back.
- Add a component: `npm i -D @spartan-ng/cli@<brain version>`, `npx ng g @spartan-ng/cli:ui <name>`
  (reads `components.json`), then `npm uninstall @spartan-ng/cli` (it pulls Nx and audit warnings) and
  check the diff: the CLI rewrites `tsconfig.json` (restore its header comment),
  installs lucide icons (keep `@ng-icons/lucide` on the `@ng-icons/core` major) and leaves `.nx/` (ignored).

## Theme and palettes

- `ThemeService` sets `data-theme` (light/dark) and `data-palette` (`ocean` default, `chalk`, `volt`,
  `rig`; Antares preference `palette`) on `<html>`. Colours live only in `src/palettes.css` as
  `--sa-*` variables, read by `spartan.css`. The Lagon tokens (`track`, `sunken`, `thumb`, `selected`,
  `selected-content`, `chrono`, `chrono-content`, `nav-thumb`, `nav-pill`, shadows `card` / `lift` / `thumb` / `hero`)
  are set by Ocean (`--sa-track`...) and derived from the palette colours for the others. Never hard-code a colour: use the theme utilities
  (`bg-card`, `bg-background`, `text-muted-foreground`, `border`, `text-primary`, `bg-secondary/15`...).

## UI grammar (lot U, charter "Lagon", D225-D230)

Reference: `docs-private/ui/lot-u-charte-lagon.html` (git-excluded; every block in light and dark). Rules:

- Colour roles, nothing else coloured: `primary` = action (one filled button per zone, links, the underline of the
  current sub-page); the active choice = the thumb (`bg-thumb`, `border-selected`, `text-selected-content`: white
  thumb with blue frame in light, yellow in dark); `chrono` = an imposed time (time cap, duration, window:
  `hlmBadge variant="chrono"`, pale orange); `secondary` filled = highlight (PR, Toi, Nouveau, first place:
  `variant="highlight"`, navy text); `destructive` = danger; charts keep `primary` / `secondary` / `accent`
  separated by 2 px of the card colour, with a dotted legend. Never `text-secondary` or `text-accent` as text.
- Surfaces make the hierarchy: `bg-background` page, `hlmCard` (rounded-3xl, `shadow-card`, no border), `bg-sunken`
  zones inside a card (never a card in a card), `hero-card` for the featured WOD only (one per screen).
- Choices (single choice of 2 to 6 options, segments, formats, tabs): a `choice-track` container holding
  `hlmBtn variant="choice"` buttons with `aria-pressed` (or `aria-selected` / `aria-current`); equal widths
  (`grid grid-cols-N` or `flex-1`), at most 3 per row on a phone, an incomplete row centred. Many options or counts:
  `variant="chip"` pills, left aligned and wrapping. Spartan tabs (`hlmTabsList`) are drawn the same way.
- Choice buttons are chosen on `aria-pressed`, `aria-selected`, `aria-current="page"` or `aria-checked` (`role="radio"` in a
  `radiogroup`); state is always driven by an `aria-*` attribute, never by swapping classes. Radio tiles (units, gym type):
  `rounded-2xl bg-sunken border border-transparent has-checked:border-selected has-checked:bg-thumb has-checked:shadow-thumb`.
- Buttons are pills: default (filled action), `outline` (soft raised: secondary actions), `ghost` (Cancel, row
  actions), `link`, `destructive`; round icon buttons with an accessible label.
- Badges: neutral by default (category, role, permission, Public), `highlight`, `chrono`, `warning` (to check, unverified),
  `destructive`; a badge is a status, never an action. Alerts: default (information, pale primary), `warning` (pale
  orange), `destructive`.
- Lists: rows inside one card (`rounded-3xl bg-card shadow-card divide-y divide-foreground/10`), clickable rows
  `hover:bg-sunken rounded-2xl`, selected row `aria-pressed:bg-primary/10`. Ranks: a `size-7 rounded-full` pastille
  (`bg-secondary text-secondary-content` for the first, `bg-track` for the others); my leaderboard row `bg-primary/10`
  (`aria-current`). Small neutral pills (line pills, codes, volume bars): `bg-track`.
- Data bars: segments `bg-primary` / `bg-secondary` / `bg-accent` with `gap-0.5` on `bg-card`, legend dots
  `size-2.5 rounded-[3px]`.
- The featured WOD: `<app-wod-whiteboard [hero]="true">` (WOD detail only): `hero-card` with the board's own
  zones turned to white alpha.
- Pages: `app-page` (back button in `[pageBack]`: `hlmBtn variant="outline" size="icon"` with `heroChevronLeft`, title, subtitle, actions; `app-detail-header` and the admin forms draw the same); sections = `text-lg font-bold` title +
  optional grey sentence; group labels in small caps (`text-xs font-bold uppercase tracking-wider text-muted-foreground`).
- Font: Manrope (`--font-sans`, self-hosted `@fontsource-variable/manrope`, Latin faces only in `styles.css`, cached by the
  service worker under `/media/**`), numbers `tabular-nums`; key numbers (times, loads, totals) large and bold with the
  unit small and grey.

## Navigation

- Spaces come from `core/layout/spaces.service.ts` (AccessService only): add a space or a space page
  there, plus its lazy routes in `app.routes.ts` / `<feature>.routes.ts`. Staff pages also get
  `gymPermissionGuard(permission)` (UI comfort, the backend decides).
- The displayed box/prog (`DisplayGymService`) filters what a screen shows; never send it to an API.
- Pages use `app-page`; features to come use `SpacePlaceholderComponent` with route data.

## Rights in the UI

- Use `core/services/access.service.ts` for every rights question: `isAdmin()`, `memberships()`,
  `hasGymPermission(gymId, p)`, `gymsWithPermission(p)`. Never test `currentUser().platformRole`
  directly in components.
- For a specific resource, rely on backend-computed flags (e.g. `WodResponse.capabilities`,
  `MembershipResponse.capabilities`) instead of recomputing rules. Guard: `adminGuard`.
- `AccessService.memberships()` = memberships with `usable` (computed by Antares). After joining,
  leaving, creating, transferring or deleting a gym, call `UserService.refreshCurrentUser()`.
- Staff pages pick the managed gym with `features/box/staff-gym.ts` (`staffGymSelection(permission)`:
  follows `DisplayGymService` when allowed, `app-staff-gym-picker` when several).
- Redirects after sign-in/sign-up go through `features/auth/return-url.ts` (`resolveReturnUrl`): never
  navigate to a raw `returnUrl`.
- Sensitive actions ask through `shared/component/confirm-dialog` (`app-confirm-dialog`, alert dialog,
  extra fields projected, `confirmDisabled`). Backend errors: `problemDetailOf(err)`.
- Admin support session: `core/services/support-session.service.ts` (start/end/expiry) and
  `core/layout/support-banner`. During a session `currentUser` IS the target (with `supportSession`),
  so rights follow automatically. `auth.interceptor` turns 401 `SUPPORT_SESSION_EXPIRED` into
  `handleExpired()` (ends the session, which clears the cookie, then reloads the admin) and never refreshes it. Any other API 401 (Antares, Aldebaran, Rigel) goes
  through `AuthService.refreshSession()`: one refresh in flight shared by all the refused requests, never cancelled,
  then each is replayed (D329). A refused refresh (4xx, not an outage) logs out once, and only a known user (anonymous load: `authGuard`
  redirects); a failed replay never logs out. A new backend = its URL in `API_URLS` of `auth.interceptor`.

## Code conventions (match existing files)

- Standalone components, `ChangeDetectionStrategy.OnPush`, `inject()` for DI, `input()` /
  `input.required()` and `output()`; route params arrive as inputs (`withComponentInputBinding`).
- Signals for state, `computed` for derived state; reactive forms with `fb.nonNullable.group`.
- Class body sections in this order with these comments: `// --- INJECTIONS ---`,
  `// --- STATE (SIGNALS & VARIABLES) ---`, `// --- COMPUTED STATE ---`, `// --- LIFECYCLE ---`,
  `// --- DATA FETCHING ---`, `// --- ACTIONS & EVENTS ---`, `// --- HELPERS ---`.
- Templates in a separate `.html` (except small shared components), new control flow (`@if`, `@for`),
  spartan helm (`hlmBtn`, `hlmCard`, `hlmBadge`, `hlmInput`, `app-form-field`...). Escape a literal `@` as `&#64;`.
- Dates are shown with `toLocaleDateString` in the language shown (no Angular locale data registered).
- Every visible string goes through `| translate`; add keys to BOTH `src/assets/i18n/fr.json` and
  `en.json` (2-space JSON, keys grouped by feature: `GLOBAL`, `NAVBAR`, `MOVEMENT`, `WOD`, `ADMIN`...).
  Gym roles, statuses and permissions (label + description) are shared under `GYM.*`.
- Icons (D160, initial bundle budget): each component declares the icons it names, including names passed to
  shared components, with `viewProviders: [provideIcons({...})]` (imported from `@ng-icons/heroicons/outline` or
  `@ng-icons/huge-icons`; check the name exists in `node_modules/@ng-icons/heroicons/types`); descendants inherit
  them. `APP_ICONS` (`app.config.ts`) = layout icons only, copied in `core/layout/layout-icons.ts` (checked by its
  spec): importing a single icon from a package in eager code puts the whole package module in `main`.
- Lists: `BYPASS_LOADER` HttpContext to skip the global loader; UI state worth keeping across
  navigation lives in service signals (`savedSearchQuery`...); services expose `refreshNeeded$` +
  `notifyRefresh()` so forms/details can refresh lists.
- Toasts: `NotificationService.showSuccess/showError` (spartan sonner, top centre).
- Errors: show `ProblemDetail.detail` from the backend when present (already localized), else a
  translated fallback; 409 = conflict/locked, 403 = forbidden.
- Wrap every `localStorage` / `sessionStorage` access in try/catch.
- Account e-mail links (`/auth/reset-password`, `/auth/verify-email`) carry the token in the URL
  fragment: read it with `features/auth/auth-token.ts` (`readLinkToken`, also removes it from history).
  Unverified users (`UserResponse.emailVerified`): `app-email-verification-notice` on pages whose
  action Antares refuses with 403 `EMAIL_NOT_VERIFIED`.
- ng-icons styles its host in a cascade layer `ng-icon`, declared first in `styles.css` (`@layer
  ng-icon;` before Tailwind) so `text-*` utilities on an icon win; keep that line first.
- Loads, distances and heights are shown through `core/services/unit.service.ts` (`formatLoad`,
  `formatDistance`: user's metric/imperial choice, men/women pairs "43/29 kg"); never print a stored unit.
  Lifted loads in scores use `formatScoreLoad` / `convertScoreLoad` (0.5 kg / 1 lb precision).
  Men/women pairs: `loadPair` / `distancePair` (`MeasurePair.mine` = the user's division, no longer highlighted on the whiteboard);
  body weights / heights of the athlete profile: `bodyWeightFromKg` / `heightFromCm` and back.
- Competition WODs: `WodResponse.capabilities.canJudge` decides the athlete selector of the score form
  (`GymService.getAthletes`), and so does the teammates list of a team WOD (boxes only, never a program);
  per-score buttons follow `ScoreCapabilities.canModify/canVerify`;
  `WodScoresStore.setVerified`. A WOD page offers "Program in a session" (`/box/sessions/new?borrow=`).
- Scores on the WOD detail: `features/wods/scores` (`WodScoresStore` provided by the detail, shared by
  `score-best`, `score-history`, `score-form`; `formatScore` in `score.utils.ts`). Each session block
  provides its own store with `sessionLogId` and `sessionBlockId` (new scores join the journal and the block; the form then hides day
  and gym) and `sessionId` (history and the folded "session leaderboard" keep that session's scores).
- Score entry (lot S): the form has a level RX / official Scaled (when the WOD has one, lines prefilled) / own Scaled, one
  row per WOD line (`score-form/score-lines.utils.ts`: counted "max" lines, set lines, cardio substitution from
  `ScoreReferenceData.cardio`); a changed line sends `ScoreRequest.lines` (only what differs), strength sets name their
  line (`sets[].wodMovementId`). Aldebaran decides RX / Rx+ / official, told while typing by `ScoreService.previewLevel`
  (debounced, nothing saved; send the primitives `timeCapped` / `verificationRequested`) and shown with `levelKey`, `isRanked`, `formatScoreLine` in
  `score.utils.ts`); the leaderboard has a Scaled tab only for a WOD with an official version. WOD forms write the
  official Scaled version with `features/wods/scaled-line` (switch + block per line; a line changed to another movement asks
  and sends only the quantities that movement's sheet takes, `scaledMeasures`); the whiteboard switches RX / Scaled.
  Lot E model in the form (phase 6): one time per round or relay group (`timesMode`, `roundTimes`, the time being their
  sum), the block reached of a tiers WOD (`blockReached`), "without the carried load", each member's value of a
  computed team score (`memberValues`); a woman's rounds + reps use `rules.repsPerRoundFemale` (both set by Aldebaran; the editor sends the stored values back, kept only for a round that counts a distance or a time).
  Phase 7 (mockup v2, audit 9): the WOD folded at the top (`app-wod-whiteboard`), the capped box only with a time cap or
  a cut-off (`canBeCapped`), tiers when capped too, independent AMRAP windows (`windowCount`, `windowReps`), the ROUNDS
  label by format, sets only on lines taking a load, a changed line typed in what the movement done counts
  (`lineFields`, from `UsualNameOption.quantities` / `loadable`), short distance units, the 18.2a score blocked until
  the 18.2 one (`capabilities.followedScored`; the WOD page then offers `followingWodId`), a warning when the team does
  not fit an imposed composition (`GymAthlete.division`). The WOD editor offers only the score options the WOD takes
  (`format-profile.ts` `scoreOptions`, sent through `wodRulesRequest`); the whiteboard writes how a WOD is ranked when it
  is not the usual way (`scoreRules`).
  Phase 8 (rest of the audit): Aldebaran's preview advisories join the editor's points to check (`advisoryWarning`), a
  line's distance keeps its unit (selector, also the distance per rep; the Scaled line and the vest show the real unit),
  a % of 1RM / N RM (`rmReps`), durations typed m:ss (`setDuration`), wall ball targets (`ImplementSizes.target*`),
  WEIGHT dropped for sets of several movements, team splits by mode (`teamSplitChoices`), titles "AMRAP 20 ...", the
  whiteboard writes "3 x 0:30", rest between sets and a strength window; the 18.2a form recalls the 18.2 score and the
  time it left (`followedReminder`). Also: a shuttle's course length (technique SHUTTLE), loads per bell ("2 ×" on the
  board from `display.implementCount`), "done by" only with a mixed imposed team, calories / distance scores only when a
  line counts them, the Scaled format fields of the format only (`scaledFields`). Decisions of 2026-12-05: distances per
  round (line option `DISTANCE_SCHEME`, distance lines of a format with rounds, `distanceRoundsOf`), the WOD standard (WOD
  text `standard`) and the line's Scaled standard (Scaled tab), both written on the whiteboard (`wodStandard`,
  `lineStandard`); an EMOM in rotation (`rotating`, board "Min 1 / Min 2", `rotationSlot`); the linked WOD search asks
  scope `LINKABLE` with the WOD's box (editor input `gymId`, unset = the initial WOD's).
  Prescribed loads and box heights are shown from `WodMovementResponse.equivalents` (`UnitService.lineLoadPair`,
  `lineHeightPair`, `lineLoadFor`: box values, never converted here); implement sizes come from
  `WodReferenceData.implementSizes`; the editor keeps each line's unit of origin.
- WOD prescription display: `features/wods/wod-whiteboard` (WOD detail and session blocks; lot E mockup v4): format
  line (after the optional `heading`, the session block's WOD title, hidden when the board already says each of its
  words, i.e. a generated title; For Load › Max lines read "5RM Thruster") + orange time pastille (only the time is orange), yellow badges (team and composition, relay, a split shared by
  every line, partition, carried load), then framed lines (`frames()`: linked WOD first, fetched by `followsWodId`;
  buy-in; one frame per block "Block N" + rounds / time window, else per relay group with H/F pastilles, else one frame
  with the scheme as header; cash-out), texts between frames (rest, Then, time gained, repeat). Men/women values
  "95/65 lb", no division highlighted. Line pastilles in CrossFit English (`linePills`). The RX / Scaled switch
  (`board()`) applies the Scaled format and the `scaledRemoved` / `scaledOnly` lines. Movement
  names are written in CrossFit English whatever the language (`features/wods/movement-board-name.ts`:
  usual name and remaining words from `WodMovementResponse.display`, variants built into the name, plural for reps: "9 Hang Power Cleans", "Bar Muscle-Ups"), partner carry. Every WOD is
  written with `features/wods/wod-editor` (lot E, D198: `initial`, `defaultFormat`, `submitLabel`, `busy`, `(submitted)`
  hands the `WodRequest` back), a tabbed editor (spartan tabs, sticky tab bar and footer, save from any tab): WOD
  (category / sub-category chips `CATEGORIES`, `STRUCTURES`, structure fields, title, family, `<ng-content
  select="[publication]">`, notes, other texts folded), Movements (lines with up / down, block and group selects,
  `line-options` folded per line: women's reps, increments, cut-off, unbroken, bodyweight ratio, standard...), Team
  (`editor-team`: size, mode, composition, relay groups) (never for a program: `inProgram`, from the `gymId` input or the initial WOD's gym, the user's memberships or
  `capabilities.inProgram` for an admin who is not a member), Scaled (`scaled-line` + Scaled format), Advanced
  (`editor-advanced`: blocks, carried load, partition, time gained, linked WOD search, score mode), Preview (the
  whiteboard, and the points to check `editorWarnings()`, a red dot on their tab, never blocking). Format profiles
  (`format-profile.ts`: `profileOf`, `allows`, `measuresOf`, `fitProfile` cuts the request to the format) decide the
  fields, tabs, measures and score types shown; the preview tab asks `WodService.previewWod` and shows Aldebaran's
  refusal; a title equal to the generated one is cleared on load so it keeps following the format; the family select
  is admin only. Form groups and
  request builders live in `wod-editor.form.ts`; whatever the editor does not show (WOD rules, line length, notes,
  complex group, position values, ownership) is kept from `initial` and sent back unchanged. Scheme / sets parsing in
  `wod-editor.utils.ts`; kettlebell / dumbbell / medball weights and the three box heights are picked from the real
  sizes sent by Aldebaran (`loadPresets`, `implementSizes`), a line follows its movement (`wod-editor/movement-line.ts`,
  phase 5 ter): the usual name fixes its identity (load position, reception, amplitude, rotations: another name in the
  list; a name that fixes none, such as Lunge, lets the line pick one), one implement chip among the loads its
  techniques take (`implementChoices`, `defaultImplement`; none by default and unpickable when the movement implies no
  load, `implementOptional`), refinements filtered by Aldebaran's load limits and exclusions (`fitsImplement`), a required
  apparatus never unpicked (Muscle-up), the board name shown live under the line (`liveNameOf`: Back Squat + Box reads
  "Box Squat"), equipment and refinements always shown (no folds), line options as "+" chips (`line-options`, the
  standard in the user's language only), measures, load, height from the movement sheet
  (`lineMeasures`, `takesLoad`, `heightKind` shown only when `heightApplies`, `advancing`; a burpee's bar is an obstacle unless it lifts it,
  `holdsLoad`), % of 1RM only on a loaded line in reps (`percentOf`), line options once the movement is picked; the WOD
  tab writes sets and schemes in dedicated fields (`setsMode`: sets × reps, cells of reps with models, N RM, sets of a
  complex whose reps stay on each line; a sub-category starts from its own default), every tab in rounded cards, notes,
  description and tie-break in the user's language only and opened by "+" chips, a line card in titled zones
  (prescription, implement and variant, options; an empty zone hidden), men / women reps by a checkbox, `tidyLines`
  (tab, format or line change: empty options close, a new format clears what it no longer takes), a sticky tab band, buy-in / cash-out lines come from their own buttons (`addRow(segment)`; `BUY_OUT` in code is
  shown "Cash-out"); structure in fields, never a free scheme. `wod-form` (`/wods/new`, `/wods/:id/edit`) wraps it
  with the publication section (gym, public, competition) and saves. Lines pick movements with `app-movement-combobox`.
- Records (`features/records`, lot C): `RecordService` (`api/aldebaran`) caches `getMyRecords` per user
  until `invalidate()` (called by `WodScoresStore` after any score change) and the canonical lifts;
  `record.utils.ts` (`percentBase`: the line's `display.percentBaseKey`, real N RM else estimated 1RM; families, tile
  summary, RM rows, CrossFit Total, `sourceLabel` of an inherited record); `my-records` (`/training/records`: a tile
  for the base version, each variant with its own tests and, without a base, each named variant; families, gain of a
  record of the last 30 days), `lift-records` (`/training/records/:movementId?variant=` with route data `page`, and the
  movement page: RM table with muted estimates, % table, variants, 1RM progression bars, tests) and
  `box-records` (`/box/leaderboards`: lift chips, RM segments, folded filters, podium, own line pinned off
  the podium). `RecordService.version` is bumped on every score change: screens deriving data from the
  records read it to reload. The whiteboard loads the records only for a WOD with a `percentOfRm` line,
  shows the load as a pill (dashed when estimated) and its source, rounded with
  `UnitService.formatPercentLoad` (1 kg / 2.5 lb). Tailwind utilities are global CSS (initial bundle):
  reuse the opacities already used (`bg-secondary/10|15|20`). Age groups: `AGE_GROUPS` / `AGE_GROUP.*` keys.
- Weekly balance (`features/review`, lot D, `/training/review`): `BalanceService.getMyBalance(monday)` (the
  current week = Monday of the device's local day, never decided by the server); page `weekly-review` + one
  component per section (`review-muscles`, `-volume`, `-metcons`, `-force`, `-modalities`, each under the 4 kB style
  budget) framed by `review-section` (inputs `heading` / `headingId`, never `title` / `id`: a host attribute would
  show a raw key as a tooltip or duplicate the id). All explanations in one spartan dialog (`REVIEW.HELP.*`) opened by the
  "?" next to the page title, in plain words for leisure athletes. The drawing is a picture (no click); the region
  bars are a spartan accordion that opens each region's muscles right under it. Muscle → drawing zone table by
  `Muscle.code` in `muscle-zones.ts` (D123, an unknown code = not drawn, still in its region bar); shades and sums in
  `review.utils.ts`. Few numbers (metcon minutes only), facts only, no alert. Colours: the three theme colours for the
  modalities (G / H / M = primary / secondary / accent); the strength ring the three colours, then primary and secondary half transparent; the holding tab of the
  muscles uses the accent (`--heat-colour` read by `body-map`).
  Line texts (D121): the WOD form asks `BalanceService.readableTexts` (debounced, blank texts not asked) and warns
  under the field, never blocks; admins see every uncounted line on `/admin/balance` (`getUncountedLines`) and validate
  one as an exclusion with a note (`excludeLine` / `includeLine`, folded "Validated exclusions" section; counters
  count only the lines to check).
- Programming balance (`features/programming`, lot D', `/box/programming`, staff of any role: `AccessService.staffGyms()`,
  `staffGymSelection('STAFF')`, `gymPermissionGuard('STAFF')`): `ProgrammingService.getBalance` (cycle start = Monday of the
  device's week, 4-8 weeks, RX / Scaled, optional blocks, profile days); `pattern-radar` (SVG drawn with the theme variables
  `var(--color-*)`, no new Tailwind utility; axis buttons open the details), `programming.utils.ts` (axes order =
  Aldebaran's `MovementPattern.Axis`, `PATTERN_AXES` in `movement.model.ts`). Reuses `review-metcons` (always shown, `emptyKey`
  explains that a For Time without time cap gives no minute) and `review-modalities`. Desktop: two independent stacks
  (radar + regions | profiles + metcons + modalities) that dissolve on a phone (`contents` + `order`). Notes for a
  partial cycle (`programmedWeeks`), no official Scaled (`scaledLines` = 0: Scaled disabled) and missing profile sizes.
  Alerts and thresholds come from Aldebaran only. `session-order` (`/box/programming/order`, `gymPermissionGuard('WOD_WRITE')`,
  opened from the balance with its cycle and switches as query parameters): mode, strength-day option, pins (block ids,
  never stored), weeks before / after, weeks kept, application after an alert dialog (`ProgrammingService.applyOrder`).
- Benchmarks (A12): `features/wods/benchmark-note` (« C'est Fran », `WodService.getBenchmark`, nothing on a failure) under
  the whiteboard of a private WOD and of a session block's own WOD; the editor's preview tells it from
  `WodPreviewResponse.benchmark` (link, or « Emprunter » with `offerBorrow`: the session form, never a competition block).
- WOD catalogue (`/wods`) = public WODs only: family chips with counts (`WodFacets.categoryCounts`),
  format then sub-category chips, rows with a movement preview, competitions grouped by edition
  (`editionYear`, latest first, `sort=title,desc`), numbered pagination (`GET /wods/count`; page and
  filters kept in `WodService` signals); personal WODs in `features/training/my-wods`.
- Sessions (`features/sessions`, lazy routes in `box.routes.ts` and `training.routes.ts`, personal
  ones flagged by route data `personal`): `session-week`, `session-detail`, `session-block`,
  `session-form`, `session-card` (frame), `session-journal`, `session-settings` card; dates helpers
  in `session.utils.ts` (local yyyy-MM-dd, Monday of a week). Content visibility, delete and "Séance
  faite" come from `SessionResponse.capabilities`, the per-block lock (frozen / checked) from
  `SessionBlockResponse.capabilities` (a frozen block sends its WOD by `wodId`, never inline); the policy list for a program is restricted in
  the UI only for comfort (Aldebaran refuses the others).
- Planning (`features/planning`, lot F, physical boxes only: `planningGymSelection(permission?)` in `planning-gym.ts`,
  `planningBoxes`): `schedule` (`/box/schedule`, day choice + "My bookings"), `slot-detail` (`/box/schedule/classes/:id`:
  booked list and attendance for staff, changes for `MANAGE_SCHEDULE`, session link for `WOD_WRITE`), `schedule-manage`
  (`/box/schedule/manage`, `gymPermissionGuard('MANAGE_SCHEDULE')`: tracks, recurring week "from a day", one-off class,
  booking window). Buttons follow `SlotResponse.capabilities`; names through `MemberNames` (provided per component,
  Antares display names); coaches = `GymAthlete.role` not ATHLETE (Rigel refuses the others). Times are the box's local
  times sent by Rigel (`date`, `startTime`), never converted; track colours are theme utilities (`trackDotClass`).
  Lot G: waitlist, cancellation deadline and missed classes follow `SlotResponse.capabilities` / `bookingRefusal`,
  `next-class` (Today card, `GET /bookings/me/next`). A place freed for the waitlist comes as `bookingRefusal`
  `WAITLIST_PRIORITY` with `canJoinWaitlist` (D311); a waitlist entry left or removed is `leftWaitlist` (D312), never
  shown as a booking cancelled by the box. Plans (`features/planning/plans`): `plans-card` (My box ›
  Settings, physical box), `member-plan-editor` (My box › Members, "Plan" action), the caller's plan in
  "My bookings" (`GET /me/plans`); plan refusals shown from `bookingRefusal` (`planRefusal`).
  Attendance (`features/planning/attendance`, D298-D299, `AttendanceService`): `attendance-stats` (`/box/schedule/stats`,
  `gymPermissionGuard('STAFF')`, `planningGymSelection('STAFF')`), `member-sheet` (`/box/schedule/members/:userId?gym=`),
  `my-attendance` (in "My bookings"); figures come from Rigel, facts only. Specs share `planning.testing.ts`.
- Notifications (lot G, D296-D307, Antares centre): `core/layout/notification-bell` (in the navbar under
  `@defer (on idle)`, its icon in its own `viewProviders`, `data-slot="notification-bell"`; the panel is a second
  lazy chunk opened on click: Escape / outside click close it), `core/services/unread-notifications.service.ts`
  (count at start, after a navigation at most every 10 s, every minute while visible),
  `api/antares/services/notification-feed.service.ts` (never the global loader). Text written from `kind` + `data`
  in `notification.utils.ts` (`NOTIFICATIONS.*`; box-local day and time, never converted); nothing marked read
  during a support session. "Planning e-mails" switch in My account › Settings (`planningEmails`).

## Muscle model (3D)

- `features/muscles/muscle-scene` (image, then the model; fallbacks), `muscle-viewer` (three.js, imported ONLY inside the
  scene's `@defer`, otherwise three.js leaves its lazy chunk: render on demand, stops off screen, frees WebGL on destroy),
  `muscle-model/muscle-model.ts` (`muscleModelEntry(code)`, images per theme), `muscle-credit` (short credit, required wherever the model or its images show: under the square of `muscle-scene`, under the rows of a search and under tiles of a muscle absent from the model; sources and changes are in `LICENSE.txt`).
- The home shows the scene of the region picked (`region` input of `muscle-scene`, `catalog.regions`, built from the `region` field of the top-level rows of the table), so three.js loads there too. Tile links use `replaceUrl`; the detail keeps the scene mounted between muscles (skeleton only on the first load).
- `Muscle.code` (Aldebaran, frozen) is the key of `muscle-model/catalog.json`, generated by `tools/muscle-model` from
  `muscles.json` (README there: regenerate, add a muscle). Never edit the catalog, the GLB or the images by hand. A
  muscle missing from the catalog is a normal state, not an error.
- three.js is pinned to one exact version (Dependabot ignores it); the Draco decoder comes from it through `angular.json`.
  The service worker never prefetches its chunk (`namedChunks` + `!/*muscle-viewer*.js` in `ngsw-config.json`): cached on first use.
- Jsdom has no WebGL: specs cover the fallbacks; the 3D itself is checked by hand.

## Tests

- One `*.spec.ts` next to each file. Component specs: `TestBed` with `provideRouter([])`,
  `provideIcons(APP_ICONS)`, `provideTranslateService()` (no translations loaded, so templates render
  the raw keys, which tests can assert), dependencies mocked with `{provide: X, useValue: mock}` built
  from `vi.fn().mockName('X.method')` and `signal(...)` for reactive state.
- HTTP services and interceptors: `provideHttpClient(withXhr(), ...)` + `provideHttpClientTesting()`,
  `HttpTestingController.expectOne(url)` and `verify()` in `afterEach`.
- Debounced code: `vi.useFakeTimers()` + `vi.advanceTimersByTime`, restore in `afterEach`.

## End-to-end tests (Playwright, outside CI)

- `npm run e2e` (config `playwright.config.ts`, journeys `e2e/tests/*.spec.ts`, helpers `e2e/support`): Chromium,
  `desktop` + `mobile` (375 px) projects, `webServer` = `npm start` (reused when already running), local Docker
  stack required. The journeys depend on no demo data: they sign in with the fixtures of Antares' `e2e` profile (`e2e/support/env.ts`:
  box "E2E Box", Owner, judge, two athletes; program "E2E Prog", Programmer, athlete; a reset-only account; password from Antares' `application-e2e.properties` or `E2E_PASSWORD`), sessions per
  role in git-ignored `e2e/.auth/` (global setup).
- Journeys create their own data (timestamp in names), never depend on order, never log in through the UI except the
  sign-in journey. Selectors: roles and labels through `t('KEY')` (`support/i18n.ts`, matches FR and EN from the
  i18n files); `data-slot` / ids only where no accessible name exists. Use `asRole(browser, role)` for extra contexts.
- Traefik rate-limits the API per IP (100 req/min on Aldebaran) and one registration per run (desktop only, the account is deleted from its settings at the end; the
  local `docker-compose.yml` raises Antares' per-IP registration limit to 100 per hour): `support/fixtures.ts` retries
  the 429s of Aldebaran and Rigel calls.
- Data: titles start with "E2E "; `global-setup` and `global-teardown` purge the E2E WODs, sessions, scores and registered accounts through
  `e2e/cleanup/purge-e2e-data.sh` (psql in `castor-db`, local only, double-keyed on title "E2E " + demo-account author;
  dry run unless `--apply`; `E2E_KEEP_DATA=1` skips; `npm run e2e:clean`).
  Only Aldebaran and Rigel responses are re-served for the 429 retry: re-serving Antares ones garbled its cookies.
- Type-check with `npx tsc -p e2e`.

## Known state

- Initial bundle budget (`angular.json`): warning at 600 kB (raised from 500 kB in lot 0): ~598.9 kB after the 3D muscle page (three.js stays out of it), ~597.9 kB after lot C, ~599.3 kB after lot S, ~593 kB after lot U (Manrope included), ~547 kB
  on 2026-12-22 (Angular 22.3.3; Tailwind scans `src` only, without the unused helm folders). Measure after `npm ci`: outdated local packages hide the real size
  (140 kB transferred after brain 1.9.0; 520 kB before lot 0). New screens stay lazy (sessions: own chunks). Tailwind generates the utilities of every helm file
  it scans, used or not (~108 kB of CSS): `@source not` in `styles.css` lists the helm folders nothing uses, which therefore have no
  style; take a component out of the list before using it (`unused-helm.spec.ts` fails otherwise) and helm in the shell brings `tailwind-merge` (~37 kB). Keep heavy brain modules out of the shell
  (sonner is loaded on first toast and its toaster is `@defer (on idle)`).
  `@spartan-ng/helm/utils` must not re-export `provideSpartanHlm` (it drags `@angular/cdk/overlay` in).
  The shell (navbar, bottom nav, layout) uses no overlay-based helm (select, dropdown, dialog, tooltip):
  native controls or `@defer`, or the CDK overlay and brain modules land in the initial bundle (~+175 kB).
