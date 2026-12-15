# StellarApex Project

StellarApex is a web application for CrossFit athletes and gyms: movement and muscle catalog, WOD
programming, scores and gym memberships. It is built from Spring Boot microservices, an Angular
frontend, and an infrastructure stack with reverse proxy, databases, and monitoring.

## Tech Stack

| Component     | Technology                             |
|---------------|----------------------------------------|
| Backend       | Java 25, Spring Boot 4.1                               |
| Frontend      | Angular 22, TypeScript, Tailwind CSS 4, spartan/ui     |
| Database      | PostgreSQL 19 (Flyway migrations)                      |
| Cache         | Redis 8                                                |
| Reverse Proxy | Traefik 3.8                                            |
| Monitoring    | Grafana, Prometheus, Loki, Tempo, Alloy, cAdvisor      |
| API Docs      | Springdoc OpenAPI 3.1                                  |
| Tests         | JUnit 5, Mockito, Testcontainers, Vitest               |

## Architecture Overview

```
(Browser)
    │
    ├─ https://stellar.apex              → Sirius (Angular Frontend)
    ├─ https://stellar.apex/antares      → Antares (Auth API)
    ├─ https://stellar.apex/aldebaran    → Aldebaran (Training API)
    ├─ https://stellar.apex/rigel        → Rigel (Planning API)
    ├─ https://docs.stellar.apex         → Bellatrix (API Docs)      [ADMIN]
    ├─ https://monitor.stellar.apex/grafana → Vega (Grafana)         [ADMIN]
    └─ https://proxy.stellar.apex        → Altair (Traefik Dashboard) [ADMIN]
```

## Services

### Frontend

- **Sirius** (`sirius-app`): Angular 22 PWA with Tailwind CSS 4 and spartan/ui, mobile first, navigation by spaces (FR/EN)
    - Movements, muscles and WODs (list, detail, form) with UI adapted to the user's rights
    - Admin support page (`/admin/support`) to act as a user

### Backend APIs

- **Antares** (`antares-auth`): Authentication, users, gyms and memberships
    - JWT-based authentication with HttpOnly cookies, XSRF protection
    - Redis-backed refresh tokens and rate limiting
    - Forward Auth for Traefik: identity, platform role and gym memberships sent to Aldebaran
- **Aldebaran** (`aldebaran-training`): Training domain
    - Muscle and movement catalog, WODs, scores and leaderboards
    - Daily sessions (blocks, visibility policies, journal, strength sets, competition blocks)
    - Per-gym authorization evaluated on each resource, WOD capabilities for the UI
    - Shared PostgreSQL instance (own schema) and Redis cache with Antares
- **Rigel** (`rigel-planning`): Planning of the physical boxes (lot F)
    - Tracks, recurring week, dated classes written over a sliding horizon
    - Bookings (window, capacity, no overlapping class), attendance (presumed present at the start)
    - Talks to Aldebaran through events only (sessions in, participations out), to Antares through its
      internal API (zone, member role)

### Infrastructure

- **Bellatrix** (`bellatrix-swagger`): Unified API documentation gateway
- **Altair** (`altair-proxy`): Traefik reverse proxy
    - HTTPS termination
    - Forward authentication
    - Rate limiting
- **Castor** (`castor-db`): PostgreSQL database
- **Pollux** (`pollux-cache`): Redis cache
- **Mira** (`mira-broker`): RabbitMQ, events between the services (outbox in each service's schema,
  relayed by `sol-commons`); admin UI on http://localhost:15672
- **Deneb** (`deneb-mail`): Mailpit, local development only. Catches the account e-mails sent by
  Antares (password reset, e-mail verification); web UI on http://localhost:8025

### Observability (The "Vega" Suite)

- **Vega-Grafana**: Visualization dashboards for metrics, logs, and traces.
- **Vega-Prometheus**: Time-series database for metrics.
- **Vega-Loki**: Log aggregation system.
- **Vega-Tempo**: Distributed tracing backend.
- **Vega-Alloy**: OpenTelemetry collector for telemetry data.
- **Vega-cAdvisor / exporters**: Container, PostgreSQL and Redis metrics.

The observability stack is defined in `docker-compose.observability.yml`, included by
`docker-compose.yml`: it starts with the core. See [Monitoring](#monitoring).

## Prerequisites

- `JDK 25`
- `Node.js 26`
- `Docker`
- `openssl`(usually pre-installed on macOS/Linux)

## Quick Start

### 1. Environment Configuration

Create a `.env` file in the project root:

```txt
# === CASTOR (PostgreSQL) ===
CASTOR_DB=
CASTOR_USERNAME=
CASTOR_PASSWORD=

# === POLLUX (Redis) ===
POLLUX_PASSWORD=

# === ANTARES (Auth Api) ===
# Generate with 'openssl rand -base64 64'
ANTARES_JWT_SECRET=
COOKIE_DOMAIN=

# === ANTARES <-> ALDEBARAN / RIGEL ===
# Shared secret proving that identity headers come from Antares (same value for every service)
INTERNAL_SECRET=

# === MIRA (RabbitMQ, events between the services) ===
MIRA_USER=
MIRA_PASSWORD=

# === ADMIN USER ===
ADMIN_FIRSTNAME=
ADMIN_LASTNAME=
ADMIN_EMAIL=
ADMIN_PASSWORD=

# === MAIL (optional locally: defaults send to the Mailpit container deneb-mail:1025) ===
# Generic SMTP, provider chosen at deployment (an EU-hosted one for the GDPR)
MAIL_HOST=
MAIL_PORT=
MAIL_USERNAME=
MAIL_PASSWORD=
MAIL_SMTP_AUTH=true
MAIL_SMTP_STARTTLS=true
MAIL_FROM="StellarApex <no-reply@your-domain>"
```

### 2. Generate Local Certificates

We need self-signed certificates for Traefik to serve HTTPS locally.

```bash
# Create the certs directory
mkdir -p certs

# Generate the certificate for *.stellar.apex
openssl req -x509 -nodes -days 365 -newkey rsa:2048 \
  -keyout certs/local.key -out certs/local.crt \
  -subj "/CN=*.stellar.apex"
```

### 3. Configure Hosts File

Add to `/etc/hosts` (Linux/macOS) or `C:\Windows\System32\drivers\etc\hosts` (Windows):

```
127.0.0.1 stellar.apex monitor.stellar.apex proxy.stellar.apex docs.stellar.apex
::1 stellar.apex monitor.stellar.apex proxy.stellar.apex docs.stellar.apex
 
```

### 4. Start the Stack

```bash
docker compose up --build -d   # core and observability stack (included)
```

At startup, Antares creates the platform admin defined by the `ADMIN_*` variables. While the
software is in development, the `demo` Spring profile (set in `docker-compose.yml`) also seeds demo
gyms, demo accounts (`*.test` addresses, a known password, never admin), gym WODs and their scores, and
the planning of the demo box; the `demo` sub-packages are removable as a whole (see the Antares, Aldebaran
and Rigel READMEs).

### 5. Access the Application

| Service                | URL                            | Access        |
|------------------------|--------------------------------|---------------|
| Sirius (Frontend)      | https://stellar.apex           | Public        |
| Antares Auth API       | https://stellar.apex/antares   | Public        |
| Aldebaran Training API | https://stellar.apex/aldebaran | Authenticated |
| Rigel Planning API     | https://stellar.apex/rigel     | Authenticated |
| Bellatrix (API Docs)   | https://docs.stellar.apex      | ADMIN only    |
| Vega (Grafana)         | https://monitor.stellar.apex/grafana/ | ADMIN only |
| Altair (Traefik)       | https://proxy.stellar.apex     | ADMIN only    |

**Note**: Your browser will warn about the self-signed certificate. This is expected for local
development.

### Database Access (Local)

Direct access to databases for development:

- **PostgreSQL**: `localhost:5432`
- **Redis**: `localhost:6379`
- **RabbitMQ admin**: http://localhost:15672 (`MIRA_USER` / `MIRA_PASSWORD`)

PostgreSQL major upgrade (done 18 → 19 on 2026-12-15): the image keeps its data under
`/var/lib/postgresql/<major>/docker` and refuses to start on another major's data. Stop the backends, save
`pg_dumpall` and a row count per table, start the new image on a temporary volume, restore the dump, compare the
counts and start the backends; then copy the old volume aside, recreate `castor-data` through Compose
(`docker compose create castor-db`) and copy the new data into it. Bump the Testcontainers images
(`BaseIntegrationTest` of each backend) in the same change.

## Development

| Service   | Tests (unit + integration)        | Build / Run                              |
|-----------|-----------------------------------|------------------------------------------|
| Sirius    | `cd sirius-app && npm test`       | `npm run build`, `npm start` (port 4200) |
| Antares   | `./mvnw -pl antares-auth -am verify` | `docker compose build antares-auth`     |
| Aldebaran | `./mvnw -pl aldebaran-training -am verify` | `docker compose build aldebaran-training` |
| Rigel     | `./mvnw -pl rigel-planning -am verify` | `docker compose build rigel-planning` |
| Bellatrix | `./mvnw -pl bellatrix-swagger -am verify` | `docker compose build bellatrix-swagger` |

The Java backends are modules of one Maven reactor: the root `pom.xml` (parent: Spring Boot, Java and
library versions) and a single `mvnw`, run from the project root. `sol-commons` is the library they share
(identity headers sent by Antares through Traefik, internal secret, ProblemDetail base, clock, events); `-am`
builds it with the service. Each service keeps its own image, built from the root context.

Backend integration tests (`*IT`) start PostgreSQL, Redis and RabbitMQ with Testcontainers, so Docker
must be running. All `*IT` classes of a backend share one JVM, one PostgreSQL + Redis pair and one Spring
context: `BaseIntegrationTest` truncates every table before each test, so a test must create its own
data and never rely on execution order (check with `-Dfailsafe.runOrder=random`). `npm start` proxies `/antares`, `/aldebaran` and `/rigel` to `https://stellar.apex`
(`sirius-app/proxy.conf.json`), so the Docker stack must be up. CI (`.github/workflows/ci.yml`) runs
the same commands for each service whose files changed; its final `ci-ok` job is the single required
check (a skipped service counts as success), and a new push on a pull request cancels its previous run.

## Security

### Authentication Flow

1. User authenticates via Antares Auth API
2. Receives JWT tokens in HttpOnly cookies
3. Traefik validates each request via Forward Auth:
    - `/antares/auth/verify/api` for Aldebaran
    - `/antares/auth/verify/admin` for the admin hosts (platform admins only; an expired access token is
      renewed from the admin's refresh token, the new cookies reaching the browser through Traefik's
      `addAuthCookiesToResponse`, so Grafana keeps the session)
4. Antares returns identity headers that Traefik copies onto the request to Aldebaran:
    - `X-Auth-User-Id`, `X-Auth-User-Locale`
    - `X-Auth-User-Role`: platform role (`ADMIN` or `USER`)
    - `X-Auth-Memberships`: every usable gym membership with its effective permissions
      (`gymId:ROLE:PERM+PERM,...`)
    - `X-Auth-User-Division`: competition division (`MEN`, `WOMEN`, empty when not chosen),
      copied by Aldebaran on each score the user logs
    - `X-Auth-User-Birth-Year`: birth year (empty when not given); Aldebaran only copies the
      CrossFit Open age group of each score's year, never the year
    - `X-Auth-Actor-Id`: the admin's id during a support session
    - `X-Internal-Secret`: proves the headers come from Antares

Traefik only forwards the headers listed in `dynamic/routes.yml`, which also overwrites any value
forged by a client.

### Account e-mails

Antares mails single-use links (token hashed in Redis, sent in the URL fragment `#token=`):
password reset (30 min; the answer never tells whether the account exists; every session ends
after the reset) and e-mail verification (48 h). An unverified account can sign in and log
personal scores, but cannot join or request a box/program. Registrations and reset requests are
throttled per client IP, verification resends per user (429 with `Retry-After`).

### Protected Resources

- **ADMIN only**: `docs.stellar.apex`, `monitor.stellar.apex`, `proxy.stellar.apex`
- **Authenticated**: every Aldebaran and Rigel endpoint and every Antares endpoint except `/antares/auth/**`

### Authorization Model

Rules are enforced by the backends; Sirius only adapts its UI to what they return.

- **Platform roles**: `ADMIN` (every right) and `USER`.
- **Gym roles and effective permissions** (`WOD_WRITE`, `SCORE_VERIFY`, `MANAGE_MEMBERSHIPS`,
  `MANAGE_SETTINGS`): `OWNER` and `PROGRAMMER` hold all of them, a `COACH` holds the ones granted to
  them, an `ATHLETE` holds none.
- **Several gyms**: a user can belong to several gyms (e.g. a physical box and a virtual programming).
  Rights are evaluated on the gym of each resource.
- **WODs**: readable when public, from one of the user's gyms, or authored by the user. Only a platform
  admin makes a WOD public (verified catalog). Gym WODs are
  written with `WOD_WRITE` on that gym; personal WODs only by their author. A WOD with logged scores
  is locked. The API returns `capabilities` (`canModify`, `locked`, `canPublish`) for each WOD.
- **Scores**: athletes log and manage their own scores on the WODs they can read, in one of their
  gyms; `SCORE_VERIFY` on that gym lets staff correct or delete their athletes' scores.
  A score is RX (as prescribed) or Scaled, detailed line by line (movement done, reps, real load);
  only RX and the WOD's official Scaled version (written by its author) are ranked, an Rx+ gets a badge.
  Loads show in kg or lb as boxes load them (135 lb = 60 kg, real kettlebell / dumbbell / medball sizes).
- **Team WODs**: a box WOD (or a public one) done in teams of 2 to 6; one athlete logs the team
  score with teammates of the box, each member gets it (mixed division for mixed teams), and the
  leaderboard shows one row per team. Never on a program.
- **Competitions**: a physical gym's WOD can be flagged "competition" (never public), for instance a
  public Open WOD copied into the gym. A virtual programming sells its own programming: no
  competitions and no copies there; its staff only corrects or deletes aberrant scores. Its judges (`SCORE_VERIFY` in the gym) log scores for the gym's members and
  verify scores; a verified score is locked for its athlete. The competition leaderboard shows
  verified scores by default. Outside competitions scores are never verified.
- **Service-to-service**: Aldebaran and Rigel ask Antares whether a user belongs to a gym (and its
  role, the gym's zone) through an internal API (`/antares/internal`, shared secret, not routed by
  Traefik). Facts that change later travel as events through RabbitMQ (`mira-broker`): an outbox
  table in each service, relayed with publisher confirms, consumed once per service
  (`processed_events`), dead-letter queue after 5 deliveries.
- **Planning** (Rigel, physical boxes only): members read the planning and book for themselves
  (window, capacity, no overlapping class); staff of any role see who is booked, add or remove a
  member and take attendance; `MANAGE_SCHEDULE` manages tracks, the recurring week and classes;
  linking a class to a session by hand needs `WOD_WRITE`.
- **Leaderboards**: per WOD and level, worldwide or narrowed on the user's boxes and/or programs
  ("My box(es)", "My program(s)"); a score on a public WOD is attached to the box or program where
  it was performed (automatic for a single one). Names are shown to
  members of the same gym; elsewhere only if the athlete opted in (My account), else "anonymous". One personal record per athlete
  and WOD (Rx+ > Rx > Scaled > Custom, then performance; a finished time beats a time-capped score).
- **Gym roles by type**: a physical gym has exactly one `OWNER`, any number of `COACH` and
  `ATHLETE`; a virtual (programming) gym has exactly one `PROGRAMMER` and any number of `ATHLETE`.
  The owner/programmer role changes only through an explicit transfer, the only way out for them;
  only they (or an admin) transfer or delete the gym.
- **Boxes and programs**: any user may request one (admin approval, one request waiting at a time)
  and becomes its owner/programmer. Members join an active one with its enrollment code (search by
  name or invitation link), leave it (membership `INACTIVE`, history and scores kept; joining again
  reactivates it) and can be refused (request deleted) or banned (no new request). A coach with
  `MANAGE_MEMBERSHIPS` validates, refuses or removes athletes; roles, permissions and bans stay with
  the owner/programmer. Antares returns per-member `capabilities` so Sirius shows only the allowed
  actions. A suspended or rejected gym opens access to nobody.
- **Admin support session**: from Sirius `/admin/support`, an admin acts as a real user (a gym member
  who reported a bug, a test account) for 30 minutes, with a mandatory reason. Writes are allowed;
  Antares records every session and Aldebaran logs every write with the admin's id. The admin's own
  session is kept, and an expired session never falls back silently to admin rights.

### Rate Limiting

- **Admin endpoints**: 200 req/min (burst: 100)
- **API endpoints**: 100 req/min (burst: 50)

## Monitoring

The "Vega" suite (`docker-compose.observability.yml`, configuration in `monitoring/`) collects the
three signals of every service:

| Signal  | Path                                                                                        |
|---------|---------------------------------------------------------------------------------------------|
| Logs    | JSON on stdout (backends: ECS, `logging.structured.format.console`; Traefik: JSON logs and access logs) → Alloy reads them from Docker (`loki.source.docker`) → Loki |
| Traces  | OTLP from the backends (`spring-boot-starter-opentelemetry`) and Traefik → Alloy → Tempo    |
| Metrics | OTLP from the backends → Alloy → Prometheus; infrastructure (Traefik, PostgreSQL, Redis, RabbitMQ, cAdvisor, the stack itself) scraped by Alloy |

- A request gets one trace from Traefik on: the forward-auth call to Antares, the backend, its calls
  to the Antares internal API. Each log line written during the request carries its `traceId`, kept
  by Alloy as structured metadata `trace_id` (never a label).
- Grafana (https://monitor.stellar.apex/grafana/, platform admins only, through Traefik and Antares'
  auth proxy headers, trusted from Traefik's address alone: network `vega-admin`, 172.31.250.0/29,
  `GF_AUTH_PROXY_WHITELIST`; own rate limit `rate-limit-monitor`, a page loads 100+ requests) is served under
  `/grafana` so that the Sirius dev server can proxy it too: http://localhost:4200/grafana/ with the admin
  session of :4200 (`sirius-app/proxy.conf.json`). It is provisioned from `monitoring/grafana`:
  Prometheus, Loki and Tempo with their links (a log opens its trace, a span its logs, an exemplar its
  trace). Dashboards are JSON files in `monitoring/grafana/dashboards` (UI edits are not saved: export
  and commit them), folder "StellarApex":

  | Dashboard            | Shows                                                                                   |
  |----------------------|-----------------------------------------------------------------------------------------|
  | Services             | Per backend: requests, 5xx, latency p95, heap, database pool, RabbitMQ queues, logs     |
  | Events               | Outbox lag per producer (`sol.outbox.*`, D280), consumer queues, DLQs, `stellar.unrouted`, handlers |
  | Infrastructure       | Traefik, PostgreSQL, Redis, RabbitMQ, CPU / memory / network per container (cAdvisor)    |
  | JVM and Spring       | CPU, heap, GC, threads, Hikari, caches, repositories, Lettuce, outgoing HTTP calls, warnings and errors |
  | Observability stack  | Alloy ingestion (logs, OTLP), Loki, Tempo, Prometheus, targets down, parsing errors     |

- Alerts (`monitoring/grafana/provisioning/alerting/alerts.yaml`, read-only in the UI): outbox not relayed
  for 2 min, an event dead-lettered, events in `stellar.unrouted`, an event queue without consumer, a backend
  that stopped sending metrics, an infrastructure target down, more than 5 % of 5xx through Traefik. They are
  mailed through the SMTP server Antares uses (`MAIL_*`; local: Mailpit http://localhost:8025) to
  `GRAFANA_ALERT_EMAIL` (default `ops@stellar.apex`), from `GRAFANA_ALERT_FROM`.
- The admin session is Antares' access token (15 min): past it, Grafana sends back to the sign-in page;
  on :4200, open Sirius once (it refreshes the session) and come back.
- Backends: `OTLP_ENABLED` (true in `docker-compose.yml`, false otherwise, so tests and a backend run
  alone export nothing), `OTLP_ENDPOINT` (default `http://vega-alloy:4318`),
  `TRACING_SAMPLING_PROBABILITY` (default 1.0: every request; lower it in production).
- Local debug, bound to 127.0.0.1: Prometheus http://localhost:9090, Loki API http://localhost:3100,
  Tempo API http://localhost:3200, Alloy UI http://localhost:12345.
- Retention: logs 7 days (Loki), traces 3 days (Tempo), metrics 15 days (Prometheus).

Find the logs of a request in Grafana › Explore › Loki:
`{service_name="aldebaran-training"} | trace_id="<trace id>"`, or open its trace from the log line.

## Production Considerations

1. **Replace self-signed certificates** with valid SSL certificates
2. **Configure secure JWT secrets** (min 256 bits)
3. **Use strong database passwords**
4. **Enable HTTPS-only cookies** in production
5. **Configure appropriate rate limits**
6. **Configure the SMTP provider** (`MAIL_*` in `.env`), disable link and open tracking on its side,
   and remove the `deneb-mail` (Mailpit) service
7. **Size the observability stack**: retention, `TRACING_SAMPLING_PROBABILITY`, storage of Loki /
   Tempo / Prometheus (local disk today); set `GRAFANA_ALERT_EMAIL` to a watched address
8. **Implement backup strategy** for databases
9. **Use secrets management** (Vault, AWS Secrets Manager)

## Project Structure

```
stellarapex/
├── antares-auth/          # Authentication API
├── aldebaran-training/    # Training API
├── rigel-planning/        # Planning API (classes, bookings, attendance)
├── sol-commons/           # Library shared by the Java backends
├── bellatrix-swagger/     # API Documentation Gateway
├── sirius-app/            # Angular Frontend
├── monitoring/            # Observability stack configuration (Grafana, Prometheus, etc.)
├── dynamic/               # Traefik dynamic configuration
│   ├── routes.yml         # Routing rules, middlewares, Forward Auth headers
│   └── tls.yaml           # TLS certificates and options (TLS 1.3, post-quantum X25519MLKEM768 only)
├── .github/workflows/     # CI (tests and builds per service) and CodeQL
├── .claude/               # Claude Code project settings
├── certs/                 # SSL certificates (gitignored)
├── .env                   # Environment variables (gitignored)
├── docker-compose.yml     # Service orchestration
├── docker-compose.observability.yml  # Vega observability stack
├── CLAUDE.md              # Context for Claude Code (one per service as well)
└── README.md
```

## Troubleshooting

### Services won't start

- Check Docker logs: `docker compose logs <service-name>`
- Verify `.env` file configuration
- Ensure ports 80, 443, 5432, 6379 are available

### Database connection errors

- Wait for health checks: `docker compose ps`
- Verify credentials in `.env`
- Check network connectivity: `docker network inspect stellar-net`

### SSL certificate warnings

- Normal for self-signed certificates
- Proceed past the warning or import `certs/local.crt` as trusted
- A handshake failure from an old client or tool: Traefik only accepts TLS 1.3 with the post-quantum
  X25519MLKEM768 exchange (`dynamic/tls.yaml`, D314); use a current browser, Node or OpenSSL 3.5+

### Forward Auth fails

- Ensure Antares Auth is running
- Check the `/antares/auth/verify/api` and `/antares/auth/verify/admin` endpoints
- Verify that `INTERNAL_SECRET` is the same for Antares, Aldebaran and Rigel
- A header added to the Forward Auth response must also be listed in `dynamic/routes.yml`
