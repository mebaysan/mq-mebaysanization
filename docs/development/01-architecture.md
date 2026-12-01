# Architecture

> How the code is organised, and the one doctrine behind it: **results must not lie**. Read this before
> adding an operation or a provider.

> **At a glance**
> - One Spring Boot app; the React UI is compiled **into the same JAR**.
> - Two **fail-fast provider seams** (connection factory, destination lister) — everything above them never
>   branches on `Provider`. **Kafka bypasses both** (it is not JMS).
> - Per-provider differences are expressed in **types** (`BrowseResult.truncated`, `DepthOutcome.exact`,
>   `PurgeOutcome.stopReason`, `DestinationListing.availability`), not hidden.
> - Provider-only operations are `default` methods that **refuse or degrade honestly**.
> - Guard rails are tests (`ImportGuardTest`), not conventions.

## Results must not lie

The brokers genuinely differ, and this codebase refuses to paper over it. **A result never reads like
success when it is not, and a number is never presented as exact when it is a floor.** When you add an
operation, decide what it *cannot* know and put that in the return type — do not simplify it away.

| Type | What it refuses to claim |
|---|---|
| `BrowseResult.truncated` | That the list is everything |
| `DepthOutcome.exact` | That a count is exact when it is a floor (`N+`) |
| `PurgeOutcome.stopReason` | That a capped purge emptied the queue |
| `DestinationListing.availability` | That an empty list means "nothing there" |

### Unreachable vs. declined

The sharpest instance is destination listing:

- The broker **could not be reached** → **throw**; the error translators turn it into the standard `ApiError`
  (502 / 401 / …).
- The broker **answered but would not answer *this*** (advisories off, ACL denies, command server stopped) →
  **200** with `availability=UNAVAILABLE` and a reason code. Broker policy is an answer, not a fault.

So an empty destination list means "genuinely nothing" **only** when `availability == COMPLETE`. Clients
branch on availability first. `ConnectionTestResult` follows the same doctrine: a failed connection test is a
successful HTTP call.

## Layout

```
src/main/java/com/baysansoft/mqmanager/
  config/       properties, SPA resource handler, optional connection seeder
  domain/       Provider (+ capabilities), ConnectionProfile, SavedDestination, SavedRequest, repositories
  jms/          JMS operations, ConnectionFactoryBuilder/Registry, DestinationLister/Registry, error translation
    provider/   one builder + one lister per JMS provider
  kafka/        Kafka operations, client factory, topic admin, error translation  (no JMS here)
  messaging/    MessagingOperations interface, the provider router, shared model types
  security/     AES-GCM CryptoService, encryption key provider
  service/      connection profile, saved-destination and saved-request services
  web/          REST controllers, DTOs, ApiError, exception handling, BrowserLauncher, health
  logs/         in-memory LogBuffer and its logback appender
src/main/resources/db/migration/   Flyway: V1 connection_profile, V2 kafka, V3 saved_destination, V4 saved_request
frontend/       React 19 + Vite + Tailwind v4 + React Query v5 + React Router 8
```

## Two provider seams

Everything above these is written once and **never branches on `Provider`**.

| Seam | Interface | Registry | Implementations |
|---|---|---|---|
| Opening a connection | `jms/ConnectionFactoryBuilder` | `ConnectionFactoryRegistry` | `jms/provider/*ConnectionFactoryBuilder` |
| Listing destinations | `jms/DestinationLister` | `DestinationListerRegistry` | `jms/provider/*DestinationLister` |

Both registries **refuse to start** if a JMS provider has no implementation, so a provider added to the enum
but never wired fails at boot, not at click time. `MessagingOperationsRouter` (`@Primary`) does the same for
`MessagingOperations` across all four providers. Controllers inject the interfaces only.

### Kafka bypasses both

Kafka has no `jakarta.jms` API, no connection factory and no lister. `KafkaMessagingOperations` implements
`MessagingOperations` directly over `kafka-clients`, getting its clients from `KafkaClientFactory`, which
returns **interfaces** — so tests hand back `MockConsumer` / `MockProducer` / a Mockito `Admin`.

### Capabilities, not enum checks

`Provider` carries an `EnumSet<Capability>` with named accessors rather than positional booleans. **Add a
capability there rather than branching on the enum constant.** (e.g. check `SUPPORTS_TARGET_CLIENT`, don't
name `IBM_MQ`.)

## Provider-specific operations

A **`default` method on `MessagingOperations`** is how an operation only some providers can honour is added.
It either refuses or degrades honestly — never lies:

- **`createTopic(CreateTopicCommand) → CreateTopicOutcome`** is a `default` that **throws**
  `OPERATION_NOT_SUPPORTED` (501). Only Kafka overrides it. The JMS brokers create a queue on first send
  (ActiveMQ, Artemis) or not at all (IBM MQ) — neither is an explicit create, so the caller gets an honest
  refusal. `CreateTopicOutcome` echoes what the broker *actually* accepted.
- **`browse(..., MessageQuery)`** is a `default` that **degrades**: it ignores the query and returns a plain
  first-N browse, so a provider that cannot scan server-side never claims to have searched. Only Kafka
  overrides it to seek by timestamp (`sinceEpochMs`) and scan for a substring (`contains`, `caseSensitive`).
  `MessageQuery.NONE` is the no-search sentinel; `isSearch()` tells a real query from a plain browse.
- **`TargetClient`** (`messaging/model`) is the pattern for a provider-specific send option: it controls the
  IBM MQ MQRFH2 header, is threaded through `OutboundMessage`, applied in `IbmMqConnectionFactoryBuilder`,
  and is **rejected for Kafka** rather than silently ignored.

## Constraints that will bite you

| Constraint | Why |
|---|---|
| **Queue names are query parameters, never path segments.** | `DEV.QUEUE.1` is an ordinary name, and `SpaResourceConfig` treats a dotted last segment as a static-file request. |
| **Ambiguous simple names are written fully qualified, inline, never imported.** | Classic and Artemis both ship `ActiveMQConnectionFactory`, `ActiveMQConnection`, `ActiveMQQueue`, `ActiveMQTopic`, `ActiveMQDestination`; `MQQueueManager` exists twice inside the IBM Jakarta client. Importing either compiles cleanly and fails at runtime. **`ImportGuardTest` fails the build on it.** |
| **`org.apache.kafka` stays inside `kafka`; `jakarta.jms` stays out of it; `com.ibm.mq.headers` (PCF) stays inside `jms/provider`.** | Keeps the seams clean. Also guarded by `ImportGuardTest`, which additionally forbids `react-router-dom` in the frontend (gone in React Router 8). |
| **Flyway owns the schema; `ddl-auto=validate`.** | Generate migrations from Hibernate's own export, never hand-write them — `Instant` maps to `TIMESTAMP(6) WITH TIME ZONE`, and a plausible `TIMESTAMP(6)` fails validation at start-up. `V1__connection_profile.sql` explains the procedure. **Never edit an applied migration.** |
| **`LogBuffer` may not log.** | It runs inside the logging pipeline; one log statement recurses until the stack overflows. It is created by `LogBufferInstaller` *before* the Spring context (which is why Flyway output is captured) and handed over by `MqManagerApplication#logBuffer()`. |
| **`BrowserLauncher` opens a browser only when `mqmanager.open-browser` is on.** | Off by default, so a server or `spring-boot:run` never opens a window. It reads the port from `WebServerInitializedEvent` (not `server.port`, which may be `0`) and opens on `ApplicationReadyEvent`; a browser that will not launch is logged and swallowed, never fatal. |
| **Never add a dependency without re-running `verify-portability.sh`.** | It proves the JAR needs nothing from the host. See [Testing](03-testing.md#the-portability-gate). |

## Frontend

React 19 + Vite + Tailwind v4 + React Query v5 + React Router 8.

- Pages import **hooks**, never `api` directly. One file per resource under `src/api/`, each owning its
  `invalidateQueries`. `src/api/keys.ts` holds hierarchical keys so prefix invalidation cascades.
- **`PROVIDER_CAVEATS`** (`features/queue/`) and **`PROVIDER_FIELDS`** (`features/connections/`) are
  exhaustive `Record<Provider, …>`. Adding a provider is a **compile error** until every per-provider string
  is filled in. `ManualPage.tsx` renders provider facts *from* these, so the in-app manual cannot go stale.
- **No frontend test runner** (no vitest, no jsdom). `tsc --noEmit` inside `npm run build` is the only
  automated gate — which is why the exhaustive `Record`s matter. Do not add a runner as a drive-by.
- **No `localStorage` anywhere.** State worth keeping is in the URL (`?queue=`) or server-side in H2.
- `refetchOnWindowFocus` is off globally: a focus refetch would fire real broker connections.
- `CommandPalette` (built on `cmdk`) is mounted once globally and opens on ⌘K / Ctrl-K or a
  `command-palette:open` window event. Cross-component "open this overlay" is a window `CustomEvent`, not a
  store — consistent with the no-`localStorage`, no-global-state rule.

## Design decisions with long shadows

- **No authentication** → no H2 console, no JMX, `ObjectMessage` never deserialized. See
  [Security model](../guide/05-security.md).
- **A client per operation** (Kafka) rather than long-lived consumers → no `spring-kafka`.
- **In-memory log buffer** rather than a log file → see [The Logs page](../guide/06-logs-page.md).
- **Comments explain *why***, and several are marked `LOAD-BEARING`; deleting them loses information the code
  cannot express. A change that invalidates a comment must update it.

> For AI coding agents, the same guidance lives in [`CLAUDE.md`](../../CLAUDE.md) at the repository root.

---

[← Limitations](../reference/03-limitations.md) · [Book index](../README.md) · [Next: Development workflow →](02-dev-workflow.md)
