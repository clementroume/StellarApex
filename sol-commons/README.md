# Sol (sol-commons)

Library shared by the StellarApex Java backends (D273, D283): the contracts every service must read or
write the same way. A plain jar, never a running service; no domain code, no dependency on a service, no
Lombok. Package `apex.stellar.sol`.

| Package    | Content                                                                                       | Used by            |
|------------|-----------------------------------------------------------------------------------------------|--------------------|
| `identity` | `IdentityHeaders` (the `X-Auth-*` forward-auth headers), `MembershipsCodec` (`gymId:ROLE:PERM+PERM`), `GymRole`, `Permission`, `GymAccess`, `StellarPrincipal`, `ForwardedAuthFilter` (secret check + principal from the headers, extendable) | Antares writes, Aldebaran and Rigel read |
| `internal` | `InternalSecret` (constant-time, blank secret refuses all), `InternalSecretFilter` (internal API, 404 otherwise) | Antares, Aldebaran, Rigel |
| `problem`  | `ResourceNotFoundException`, `DataConflictException`, `BaseExceptionHandler` (404, 409, 403, 500 as localized `ProblemDetail`; each service extends it) | Antares, Aldebaran, Rigel |
| `time`     | `SolClockAutoConfiguration`: UTC `Clock` bean unless the service or a test defines one          | Antares, Aldebaran, Rigel |
| `events`   | Outbox and RabbitMQ (D268, D281, D285): `EventPublisher`, `OutboxRelay`, `OutboxMetrics`, `EventDispatcher`, `EventHandler`, `EventTopology`, entities `OutboxEvent` / `ProcessedEvent`; `events.contract`: `EventTypes` and the payload records | Antares, Aldebaran, Rigel |

A new identity header goes in `IdentityHeaders`, in Antares `GatewayIdentityService` and in Traefik's
`authResponseHeaders` (`dynamic/routes.yml`) together.

## Events (`events`)

On when `sol.events.enabled=true` (`SolEventsAutoConfiguration`; the service names itself with
`sol.events.producer`). Each service owns two tables in its schema, created by its own migration:
`outbox_events` (`id` UUID, `type`, `version`, `payload` jsonb, `created_at`, `published_at`, `attempts`) and
`processed_events` (`event_id`, `type`, `processed_at`).

- **Publish**: `EventPublisher.publish(type, payload)` inside the business transaction (`MANDATORY`): the event
  is written to the outbox, never sent directly.
- **Relay** (`OutboxRelay`): every second (`sol.events.relay-interval-ms`), under a PostgreSQL advisory lock per
  producer (one instance relays), oldest first, batches of 100. Each event goes to the topic exchange
  `stellar.events` (routing key = type, persistent, `mandatory`) and is marked published only on the broker's
  confirm (`spring.rabbitmq.publisher-confirm-type=correlated`, checked at startup); the first failure stops the
  batch (order kept) and counts an attempt. Published rows are purged after 7 days, processed ids after 30.
- **Consume**: each `EventHandler` bean (`EventHandler.of(type, consumer)`) declares interest in one type. The
  service gets one quorum queue `<producer>.events` bound to those types; `EventDispatcher` runs the handler and
  records `processed_events` in one transaction (a duplicate is acknowledged and skipped), then acknowledges.
  A failure is redelivered; after 5 deliveries the message goes to `<queue>.dlq` (logged at ERROR). An unknown
  type is logged and acknowledged; an unreadable message goes to the DLQ at once.
- **Topology**: declared by each service at startup (idempotent): `stellar.events` (alternate exchange
  `stellar.unrouted` → queue `stellar.unrouted`), `stellar.dead-letters`, the service's queue and DLQ.
- **Contracts** (`events.contract`): type `<service>.<aggregate>.<fact>`, payloads of ids and facts only, never
  personal data (no name, no e-mail). A new event = a record, a constant in `EventTypes`, a handler bean in the
  consumer; a breaking change = a new `version`.
- **Lag** (`OutboxMetrics`, D280, with Micrometer on the classpath): gauges `sol.outbox.pending` (unpublished
  events) and `sol.outbox.oldest.age` (seconds since the oldest was written, 0 when none), tagged `producer`, read
  every 15 s (`sol.events.metrics-interval-ms`) in a read-only transaction. Every instance reads the same table:
  take the maximum across instances. Grafana dashboard "Events" and alerts in `monitoring/grafana`.

## Build

Module of the root Maven reactor: from the project root,

```bash
./mvnw -pl sol-commons verify    # its own unit tests
./mvnw verify                    # every backend, since they all depend on it
```

A change here runs every backend job in CI.
