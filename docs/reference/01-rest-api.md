# REST API

> The same API serves the bundled UI and your scripts. It is identical whichever broker is behind it.

> **At a glance**
> - Base path `/api`. JSON in, JSON out. **No authentication.**
> - **Queue/topic names are always query parameters**, never path segments (`DEV.QUEUE.1` would look like a
>   static file).
> - Errors: `{"status","error","message","code"}`, no stack traces. See [Error codes](02-error-codes.md).
> - A broker that is reachable but declines is a **200 with a flag**, not an error.
> - `{id}` is the connection ID; `connection test` and `destinations` never mutate the broker.

## Conventions

- **Names in query parameters.** Anything taking a destination name takes `queueName=` (and `topicName=` on
  `/topics/*`). A dotted last path segment is treated as a static-file request by the SPA handler.
- **Case-insensitive enums.** `messageType`, `targetClient`, `kind`, `level`, `sort` accept any case; an
  unknown value is a **400 naming the values that would have worked**.
- **Kafka reuses the queue endpoints.** A topic is addressed with `queueName`; Kafka-only operations live
  under `/topics`.
- **Provider mismatches are rejected, not ignored.** Sending a field a provider cannot honour is a 4xx.

## Endpoint index

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/health` | Liveness and version |
| **Connections** | | |
| `GET` | `/api/connections` | List saved connections |
| `POST` | `/api/connections` | Create |
| `GET` | `/api/connections/{id}` | Read one |
| `PUT` | `/api/connections/{id}` | Update |
| `DELETE` | `/api/connections/{id}` | Delete (also deletes remembered destinations and requests) |
| `POST` | `/api/connections/{id}/test` | Test a saved connection |
| `POST` | `/api/connections/test` | Test an unsaved draft |
| **Messages** | | |
| `GET` | `/api/connections/{id}/queue/messages?queueName=&limit=&contains=&since=&caseSensitive=` | Browse |
| `GET` | `/api/connections/{id}/queue/messages/one?queueName=&messageId=` | One message, full body and headers |
| `POST` | `/api/connections/{id}/queue/messages?queueName=` | Send |
| `DELETE` | `/api/connections/{id}/queue/messages?queueName=&messageId=` | Delete one |
| `DELETE` | `/api/connections/{id}/queue/purge?queueName=` | Purge |
| `GET` | `/api/connections/{id}/queue/depth?queueName=` | Depth |
| **Destinations** | | |
| `GET` | `/api/connections/{id}/destinations?kind=&prefix=&limit=` | List what the broker has |
| `POST` | `/api/connections/{id}/destinations` | Create a topic *(Kafka only)* |
| **Kafka topics** | | |
| `DELETE` | `/api/connections/{id}/topics?topicName=` | Delete a topic *(Kafka only; 202 accepted)* |
| `GET` | `/api/connections/{id}/topics/properties?topicName=` | Admin snapshot |
| `POST` | `/api/connections/{id}/topics/copy` | Copy a topic |
| `PUT` | `/api/connections/{id}/topics/configs?topicName=` | Change config |
| `POST` | `/api/connections/{id}/topics/partitions?topicName=` | Increase partitions |
| `PUT` | `/api/connections/{id}/topics/reassignments?topicName=` | Move replicas |
| **Remembered state** | | |
| `GET` | `/api/connections/{id}/saved-destinations` | Bookmarks (pinned first, then recent) |
| `POST` | `/api/connections/{id}/saved-destinations` | Record an open *(upsert by name)* |
| `PUT` | `/api/connections/{id}/saved-destinations/pin` | Pin / unpin |
| `DELETE` | `/api/connections/{id}/saved-destinations?name=` | Forget |
| `GET` | `/api/connections/{id}/queue/saved-requests?queueName=` | Send history and named requests, newest first |
| `POST` | `/api/connections/{id}/queue/saved-requests?queueName=` | Remember a request |
| `DELETE` | `/api/connections/{id}/queue/saved-requests?queueName=&requestId=` | Forget one |
| **Logs** | | |
| `GET` | `/api/logs?level=&q=&from=&to=&sort=&limit=` | Read the in-memory buffer |
| `DELETE` | `/api/logs` | Empty the buffer (stdout untouched) |

## Health

`GET /api/health` → `{"ok": true, "version": "1.1.14"}`. Use it for liveness probes.

## Connections

`POST`/`PUT` body (`ConnectionProfileRequest`):

| Field | Notes |
|---|---|
| `name` | required, ≤ 120 chars |
| `provider` | required: `ACTIVE_MQ`, `ARTEMIS`, `IBM_MQ`, `KAFKA` |
| `host`, `port` | JMS providers (port 1–65535) |
| `username`, `password` | optional. **On `PUT`: omit `password` to keep the stored one; send `""` to clear it** |
| `brokerUrlOverride` | ≤ 1024, Classic/Artemis only. **Stored unencrypted** — no credentials |
| `bootstrapServers` | ≤ 1024, Kafka only |
| `queueManagerName` ≤ 48, `channel` ≤ 64 | IBM MQ, required there |

A field that does not apply to the provider is a **400**. The response type has **no password field**.

`POST /api/connections/test` takes the same body plus an optional `id`: when editing, a null password with
an `id` falls back to the stored one, so "Test connection" works without retyping.

> **A failed test is a successful call.** The body is a `ConnectionTestResult` describing what went wrong;
> HTTP 200. The same doctrine governs destination listing.

## Browsing

`GET …/queue/messages` → `{messages[], returned, limit, truncated, providerNote}`.

| Parameter | Notes |
|---|---|
| `queueName` | required |
| `limit` | `0`/omitted = `mqmanager.browse.default-limit` (100); clamped to `max-limit` (1000) |
| `contains` | **Kafka only.** Substring scanned for in record bodies. Ignored by JMS providers, which never claim to have searched |
| `since` | **Kafka only.** Epoch-millis; start at the first record at or after it |
| `caseSensitive` | **Kafka only.** Match `contains` exactly (default `false`) |

`truncated` tells you the result may be incomplete — **never read `messages.length` as a total.**

`GET …/queue/messages/one` returns the full body (up to `mqmanager.browse.max-body-bytes`) and all headers.

## Sending a message

`POST …/queue/messages?queueName=` → **201** `{"messageId": "…"}`.

```json
{
  "payload": "<hello/>",
  "properties": { "source": "docs" },
  "key": null,
  "messageType": "TEXT",
  "targetClient": "JMS"
}
```

| Field | Applies to | Rules |
|---|---|---|
| `payload` | all | required; may be empty |
| `properties` | all | string map. Kafka: become record headers |
| `key` | **Kafka only** | selects the partition. JMS providers **reject** a non-null value |
| `messageType` | **JMS only** | `TEXT` (default) or `BYTES`. Kafka **rejects** any value |
| `targetClient` | **IBM MQ only** | `JMS` (default) or `MQ`: whether an MQRFH2 header precedes the body. The other three **reject** any value |

`"targetClient":"MQ"` together with a non-empty `properties` is a **400** — the header it suppresses is the
only thing that could have carried them, so they are refused rather than dropped.

Details: [Message bodies and headers](../providers/03-message-bodies.md).

## Deleting and purging

- `DELETE …/messages?messageId=` → `{"deleted": true|false, "message"}`. `false` means provably absent.
  Unreachable / not locatable are **409**s; **Kafka is 501**. Rules in
  [Deleting one message](../providers/01-differences.md#deleting-one-message).
- `DELETE …/purge` → `{"purged", "stopReason", "complete", "message", "note"}`.
  `stopReason` is `QUEUE_EMPTY`, `MESSAGE_CAP` or `TIME_CAP`; **`complete:false` means do not claim the
  queue is empty.** Kafka partial: 409 `PURGE_PARTIAL`.
- `GET …/depth` → `{"count", "exact", "note"}`. `exact:false` renders as `N+`. On Kafka, `count` is
  *retained* records.

## Destinations

`GET …/destinations`:

| Parameter | Notes |
|---|---|
| `kind` | `QUEUE` or `TOPIC`; absent = both |
| `prefix` | A **name prefix, not a substring**, on every provider |
| `limit` | `0` = `mqmanager.destinations.default-limit` (500); clamped to `max-limit` (2000) |

Response: `{destinations[], returned, limit, truncated, availability, reason, source, message, note}`.

**Branch on `availability` first, never on `destinations.length`.** An empty list means "nothing there" only
when it is `COMPLETE`. `reason` is a body code on a 200, listed in
[Error codes](02-error-codes.md#destination-listing-reasons).

`POST …/destinations` creates a Kafka topic: `{"name","partitions","replicationFactor","configs"}` → **201**
echoing what the broker accepted. JMS providers answer **501 `OPERATION_NOT_SUPPORTED`**.

## Kafka topics

| Endpoint | Body |
|---|---|
| `DELETE /topics?topicName=` | — (**202** with `{"topic","message","note"}`) |
| `GET /topics/properties?topicName=` | — (partitions, replicas, ISR, effective config, active reassignments) |
| `POST /topics/copy` | `{"sourceTopic","name"}` — only explicit source overrides are copied |
| `PUT /topics/configs?topicName=` | `{"changes":[{"name":"retention.ms","value":"604800000","operation":"SET"},{"name":"cleanup.policy","operation":"DELETE"}]}` — `DELETE` resets to inherited |
| `POST /topics/partitions?topicName=` | `{"totalPartitionCount": N}` — must increase |
| `PUT /topics/reassignments?topicName=` | `{"assignments":[{"partition":0,"replicaBrokerIds":[1,2,3]}]}` — complete ordered lists |

Deletion returns **202** when Kafka accepts the request. It intentionally does not claim the topic is
already absent or its segment files reclaimed; that work is asynchronous.

A reassignment returns **202** while `IN_PROGRESS` and **200** only when immediate verification reports
`COMPLETED`. See [Administering topics](../providers/02-kafka.md#administering-topics).

## Remembered destinations and requests

- `POST …/saved-destinations` `{"name","kind"?,"pinned"?}` records an open (upsert by name). `kind` defaults
  from the connection's provider. Name ≤ 512 chars.
- `PUT …/saved-destinations/pin` `{"name","pinned":true|false}`.
- `POST …/queue/saved-requests?queueName=` takes the **send body** plus an optional `label` (≤ 120). **A blank
  label appends an automatic history entry** (trimmed to `mqmanager.requests.history-per-destination`); **a
  non-blank label saves a named request that is never evicted** (upsert by name). Safe to call on every send.
- `GET …/saved-requests` returns `{id, label, named, payload, properties, key, messageType, targetClient,
  createdAt}`; `id` is what `DELETE …&requestId=` takes.

## Logs

`GET /api/logs`:

| Parameter | Notes |
|---|---|
| `level` | minimum severity: `TRACE`/`DEBUG`/`INFO` (default)/`WARN`/`ERROR` |
| `q` | case-insensitive substring over message and logger |
| `from`, `to` | **absolute ISO-8601 instants** (`2026-08-09T14:03:11Z` or `…+01:00`), both inclusive. Anything else is a 400 naming the format; `from` after `to` is a 400 |
| `sort` | `NEWEST_FIRST` (default) or `OLDEST_FIRST` — changes **order only** |
| `limit` | default 200, max 2000. Always returns the **most recent** matches |

When older matching lines were cut by the limit the response says so (`windowTruncated`). See
[The Logs page](../guide/06-logs-page.md).

## Examples

```bash
# Is it up?
curl -s localhost:48080/api/health

# Browse the first 10 messages
curl -s 'localhost:48080/api/connections/1/queue/messages?queueName=DEV.QUEUE.1&limit=10'

# Send, as bytes
curl -s -X POST 'localhost:48080/api/connections/1/queue/messages?queueName=DEV.QUEUE.1' \
  -H 'Content-Type: application/json' \
  -d '{"payload":"hello","messageType":"BYTES"}'

# List Kafka topics beginning with "orders"
curl -s 'localhost:48080/api/connections/2/destinations?prefix=orders'
```

---

[← Message bodies and headers](../providers/03-message-bodies.md) · [Book index](../README.md) · [Next: Error codes →](02-error-codes.md)
