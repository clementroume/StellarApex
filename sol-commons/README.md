# Sol (sol-commons)

Library shared by the StellarApex Java backends (D273, D283): the contracts every service must read or
write the same way. A plain jar, never a running service; no domain code, no dependency on a service, no
Lombok. Package `apex.stellar.sol`.

| Package    | Content                                                                                       | Used by            |
|------------|-----------------------------------------------------------------------------------------------|--------------------|
| `identity` | `IdentityHeaders` (the `X-Auth-*` forward-auth headers), `MembershipsCodec` (`gymId:ROLE:PERM+PERM`), `GymRole`, `Permission`, `GymAccess`, `StellarPrincipal`, `ForwardedAuthFilter` (secret check + principal from the headers, extendable) | Antares writes, Aldebaran reads |
| `internal` | `InternalSecret` (constant-time, blank secret refuses all), `InternalSecretFilter` (internal API, 404 otherwise) | Antares, Aldebaran |
| `problem`  | `ResourceNotFoundException`, `DataConflictException`, `BaseExceptionHandler` (404, 409, 403, 500 as localized `ProblemDetail`; each service extends it) | Antares, Aldebaran |
| `time`     | `SolClockAutoConfiguration`: UTC `Clock` bean unless the service or a test defines one          | Antares, Aldebaran |

A new identity header goes in `IdentityHeaders`, in Antares `GatewayIdentityService` and in Traefik's
`authResponseHeaders` (`dynamic/routes.yml`) together.

## Build

Module of the root Maven reactor: from the project root,

```bash
./mvnw -pl sol-commons verify    # its own unit tests
./mvnw verify                    # every backend, since they all depend on it
```

A change here runs every backend job in CI.
