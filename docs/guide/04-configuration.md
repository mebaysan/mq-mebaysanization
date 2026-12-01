# 4. Configuration

> Four environment variables cover almost everything; the rest lives in `application.yml`.

> **At a glance**
> - Environment variables: `MQMANAGER_PORT`, `MQMANAGER_DATA_DIR`, `MQMANAGER_ENCRYPTION_KEY`,
>   `MQMANAGER_LOG_PAYLOADS` — plus `MQMANAGER_OPEN_BROWSER` and `SERVER_ADDRESS`.
> - Limits, timeouts and per-provider knobs are in `application.yml` under `mqmanager.*`, each commented
>   in place with *why* it is set where it is.
> - ⚠️ By default the server **binds to all interfaces**. Set `SERVER_ADDRESS=127.0.0.1` on a shared network.

## Environment variables

| Variable | Default | Purpose |
|---|---|---|
| `MQMANAGER_PORT` | `48080` | HTTP port for both the UI and the API |
| `SERVER_ADDRESS` | *(all interfaces)* | Standard Spring Boot `server.address`. Set to `127.0.0.1` to listen on localhost only |
| `MQMANAGER_DATA_DIR` | `./data` | Holds the H2 database and the encryption key |
| `MQMANAGER_ENCRYPTION_KEY` | *(generated)* | Base64-encoded 32-byte AES key. When unset, one is generated into the data directory on first run |
| `MQMANAGER_LOG_PAYLOADS` | `true` | Permits message bodies to be written to the log at DEBUG. See below |
| `MQMANAGER_OPEN_BROWSER` | `false` | Open the default browser once the server is up. Off so `spring-boot:run` and tests stay silent; the Windows launcher turns it on |

> **Why the default port is 48080.** It is derived from 8080 but uncommon, so it does not clash with the
> usual local development ports (8080, 3000, 5173, 9000).

> ⚠️ **`MQMANAGER_LOG_PAYLOADS` ships enabled**, so the only thing keeping message bodies out of the log
> is the log level (they are written only where `com.baysansoft.mqmanager` is at DEBUG). Set it to
> `false` to keep them out whatever the level. Bodies that are logged also appear on the unauthenticated
> [Logs page](06-logs-page.md).

## Tunables in `application.yml`

Rarely touched, so they have no dedicated environment variable. Override one like any Spring Boot property,
for example `java -jar app.jar --mqmanager.browse.max-limit=500` or `java -Dmqmanager.browse.max-limit=500 -jar app.jar`.

| Key | Default | What it bounds |
|---|---|---|
| `mqmanager.browse.default-limit` / `max-limit` | 100 / 1000 | Messages returned by one browse |
| `mqmanager.browse.preview-bytes` | 4096 | Body size shown in the list; the single-message endpoint returns more |
| `mqmanager.browse.max-body-bytes` | 1 MiB | Upper bound on a body returned by the single-message endpoint |
| `mqmanager.purge.max-messages` / `max-duration` | 50000 / 30s | Purge caps (JMS). Also `first-receive-timeout` 5s, `receive-timeout` 1s |
| `mqmanager.depth.ceiling` | 10000 | Where a JMS depth stops counting and becomes `N+` |
| `mqmanager.delete.receive-timeout` / `disambiguation-limit` | 5s / 5000 | Single-message delete, and the bound on the non-destructive re-check that tells "not there" from "cannot be reached" |
| `mqmanager.destinations.default-limit` / `max-limit` | 500 / 2000 | Destination listing |
| `mqmanager.destinations.timeout`, `advisory-settle`, `advisory-quiet-period` | 5s / 1500ms / 250ms | Listing budgets (Classic advisories) |
| `mqmanager.destinations.management-address` | `activemq.management` | Artemis only — set it if the broker renamed it |
| `mqmanager.destinations.command-wait` | 5s | IBM MQ PCF reply wait |
| `mqmanager.destinations.saved-per-connection` | 50 | Remembered destinations (soft cap — pinned are never evicted) |
| `mqmanager.requests.history-per-destination` | 10 | Automatic send-history entries (named requests are never evicted) |
| `mqmanager.kafka.api-timeout` / `poll-timeout` / `browse-timeout` / `close-timeout` | 5s / 1s / 15s / 2s | Kafka bounds — see the note below |
| `mqmanager.logs.capacity` / `max-message-chars` / `max-stack-trace-chars` | 2000 / 4000 / 8000 | The [Logs buffer](06-logs-page.md#settings) |

> **Why the Kafka timeouts are short.** Kafka's own defaults run to minutes — `max.block.ms` alone is 60
> seconds, and it is what a producer waits on for a topic that does not exist. Every call here is bounded
> at about 5 seconds, which is why a dead broker reports an error instead of freezing the page.

The file is the source of truth for the current values; check `src/main/resources/application.yml`.

## The data directory

```
data/mqmanager.mv.db   H2 database: connection profiles, remembered destinations, send history
data/encryption.key    AES key protecting stored broker passwords (mode 0600 where supported)
```

- **One instance per data directory.** H2 opens its file exclusively; a second instance fails at start-up
  with *"Database may be already in use"*. Point it elsewhere with `MQMANAGER_DATA_DIR`.
- The database opens **no network listener** and the H2 console is **disabled** — with no authentication
  in front of it, the console would be an arbitrary-SQL terminal that can read the encrypted password column.
- The schema is owned by **Flyway** and validated at start-up; you never edit it by hand.

## Logging

`logging.level.com.baysansoft.mqmanager` is `INFO`. Raising it to `DEBUG` is what makes message bodies
loggable (subject to `MQMANAGER_LOG_PAYLOADS`). Third-party broker clients are held at `WARN` — they log
connection failures with details this tool translates itself, and can include credential-bearing URLs.

---

[← Using the app](03-using-the-app.md) · [Book index](../README.md) · [Next: Security model →](05-security.md)
