---
name: run-tests
description: Run StellarApex tests - targeted tests while working, the full suite of every touched service before proposing a commit. Use whenever code was changed and must be verified. Returns only failures and timings.
context: fork
allowed-tools: Bash(cd *) Bash(./mvnw *) Bash(npm test*) Bash(npm run build*) Bash(npm run e2e*) Bash(npx ng test *) Bash(git status*) Bash(git diff *)
---

# Run the tests of StellarApex

Argument: what to run (a service, a test class or method, or nothing = every touched service).
Backend ITs need Docker (Testcontainers): check `docker info` first and say so if it is down.

## While working: targeted tests

Backends are modules of the root Maven reactor: run `./mvnw` from the project root, never from a service folder.
`-am` also builds `sol-commons`, hence `-Dsurefire.failIfNoSpecifiedTests=false` on targeted runs.

- Antares / Aldebaran / Rigel / sol-commons unit tests: `./mvnw -B -pl <module> -am test -Dtest=ClassName -Dsurefire.failIfNoSpecifiedTests=false` (or `ClassName#method`).
- Backend ITs only: `./mvnw -B -pl <module> -am verify -Dtest=NoSuch -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ClassName -Dfailsafe.failIfNoSpecifiedTests=false`.
- Sirius: `cd sirius-app && npm test -- --include='src/app/path/to/file.spec.ts'`.

## Before proposing a commit: the full suite of each touched service

Find the touched services with `git status --short` (folders `sol-commons`, `antares-auth`, `aldebaran-training`, `rigel-planning`,
`bellatrix-swagger`, `sirius-app`, root `pom.xml`), then run:

- Backends: `./mvnw -B -pl <service> -am verify` from the root (about 30 s to 1 min each). A change to `sol-commons`
  or the root `pom.xml` touches every backend: `./mvnw -B verify`.
- Sirius: `cd sirius-app && npm test && npm run build`.

ITs share one JVM, one database and one Spring context: a test that passes alone and fails in the
suite (or the opposite) is order coupling. Re-run with `-Dfailsafe.runOrder=random` to confirm.

## Optional: end-to-end journeys

Before a PR that touches a user journey (sign-in, boxes, WODs, scores, sessions), and only with the Docker stack up
and `sirius-app/e2e/local.env` filled in: `cd sirius-app && npm run e2e` (about 1 min, desktop + mobile). Not in CI,
not required for a commit. Each run registers (then deletes) one account: the local Antares limit is 100 registrations per hour per IP.

## Report (and nothing else)

- Per service: command, result (green/red), duration.
- For each failure: test name, one-line assertion or exception, file:line of the first relevant frame.
- Never paste full logs. Do not fix anything; the caller decides.
