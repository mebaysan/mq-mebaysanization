# Error codes

> Every failure comes back in one shape with a stable `code`, so a client can branch without parsing prose.

> **At a glance**
> - Shape: `{"status","error","message","code","path","timestamp"}`. **Never a stack trace.**
> - Branch on `code`, not on `message`.
> - **401** = wrong credentials · **403** = authenticated but missing a permission · **502/504** = broker
>   problem · **409** = the operation cannot be done *reliably* · **501** = it can never work on that provider.
> - Destination-listing `reason` values are **not** error codes; they appear in a **200** body.

## The error shape

```json
{
  "status": 409,
  "error": "Conflict",
  "message": "The message is still on the queue but could not be singled out…",
  "code": "MESSAGE_UNREACHABLE",
  "path": "/api/connections/1/queue/messages",
  "timestamp": "2026-08-09T14:03:11Z"
}
```

`status`, `error` and `message` are always present. The UI shows the `code` so a failure can be searched for
in this chapter.

## Connection and broker errors

| Code | Status | Meaning |
|---|---|---|
| `BROKER_UNKNOWN_HOST` | 502 | The host name does not resolve |
| `BROKER_CONNECTION_REFUSED` | 502 | Something is at the address but refused the connection (wrong port, broker down) |
| `BROKER_UNREACHABLE` | 504 | No answer within the time budget — on Kafka often a TLS-only listener |
| `BROKER_CONNECTION_LOST` | 502 | The connection dropped mid-operation |
| `TLS_HANDSHAKE_FAILED` | 502 | The broker spoke TLS and this build is plaintext |
| `BROKER_AUTH_FAILED` | 401 | Bad credentials. On IBM MQ also *authenticated but not permitted* (same reason code 2035) |
| `BROKER_NOT_AUTHORIZED` | 403 | **Kafka.** Authenticated, but the ACL for this operation is missing |
| `BROKER_ERROR` | 502 | Anything else the broker reported; the message carries detail |
| `CHANNEL_NOT_FOUND`, `CHANNEL_NOT_AVAILABLE` | 502 | **IBM MQ.** Wrong or unavailable channel (2540) |
| `QUEUE_MANAGER_NAME_INVALID`, `QUEUE_MANAGER_UNAVAILABLE` | 502 | **IBM MQ.** Wrong queue-manager name (2058) or it is not available |
| `COMPRESSION_CODEC_UNAVAILABLE` | 502 | **Kafka.** A compressed batch whose native codec could not load on this platform |

## Destination and message errors

| Code | Status | Meaning |
|---|---|---|
| `QUEUE_NOT_FOUND` | 404 | No such queue (IBM MQ 2085), or a Kafka topic that does not exist and cannot be auto-created — the message names the setting |
| `QUEUE_NAME_INVALID` | 400 | Kafka rejected the topic name itself |
| `QUEUE_ALREADY_EXISTS` | 409 | Creation or copy targeted an existing topic |
| `MESSAGE_NOT_FOUND` | 404 | Single-message read: the message is gone, is beyond what a browse on this broker can see, or (Kafka) names a partition the topic does not have |
| `MESSAGE_ID_INVALID` | 400 | Malformed ID. Includes the all-zeros IBM MQ ID, which is a wildcard and is refused |
| `MESSAGE_ID_MISMATCH` | 409 | The broker returned a different message than the one requested; the delete was **rolled back** and nothing was deleted |
| `MESSAGE_UNREACHABLE` | 409 | The message **is** on the queue but cannot be singled out (selector limit) |
| `MESSAGE_NOT_LOCATABLE` | 409 | The re-check was truncated, so the tool refuses to guess |
| `OPERATION_NOT_SUPPORTED` | 501 / 409 / 400 | See below |
| `PURGE_PARTIAL` | 409 | **Kafka.** Some partitions truncated, others refused; the message says how many records went and how many partitions failed |

### `OPERATION_NOT_SUPPORTED`

| Status | When |
|---|---|
| **501** | Deleting one Kafka record, or creating/deleting a topic on a JMS provider. It can never work through that provider, so it is refused rather than attempted |
| **409** | Purging a **compacted** Kafka topic. The broker refuses `deleteRecords` |
| **400** | Sending a Kafka record with a `messageType` (values are bytes already) or a `targetClient` (no MQRFH2 on Kafka) — refused rather than quietly ignored |

## Kafka topic administration

| Code | Status | Meaning |
|---|---|---|
| `TOPIC_CONFIG_INVALID` | 400 | Kafka rejected one or more config values |
| `TOPIC_CONFIG_UNKNOWN` / `TOPIC_CONFIG_READ_ONLY` / `TOPIC_CONFIG_NOT_OVERRIDDEN` | 400 | The config cannot be changed in the way requested |
| `TOPIC_CONFIG_CHANGES_REQUIRED` / `TOPIC_CONFIG_NAME_REQUIRED` / `TOPIC_CONFIG_DUPLICATE` | 400 | The change list was empty, unnamed, or named a key twice |
| `INVALID_PARTITION_COUNT` | 400 | The total did not increase; partition counts cannot be reduced |
| `INVALID_REPLICA_ASSIGNMENT` | 400 | A partition or broker ID is invalid, duplicated or unchanged |
| `TOPIC_DELETION_DISABLED` | 409 | The Kafka cluster has `delete.topic.enable=false` |
| `REPLICA_ASSIGNMENTS_REQUIRED` | 400 | The reassignment request carried no assignments |
| `REASSIGNMENT_IN_PROGRESS` | 409 | Another replica move is active for at least one requested partition |
| `INVALID_REPLICATION_FACTOR` | 400 | More replicas than the cluster can place |
| `TOPIC_COPY_NOT_SUPPORTED` / `TOPIC_COPY_SENSITIVE_CONFIG` | 409 | The source cannot be copied faithfully; **no target topic was created** |

## General

| Code | Status | Meaning |
|---|---|---|
| `VALIDATION_FAILED` | 400 | The request body failed validation; the message lists the fields |
| `INVALID_REQUEST` | 400 | A bad parameter, e.g. an unknown enum value (the message names the valid ones) or a malformed log timestamp |
| `CONNECTION_NOT_FOUND` | 404 | No connection with that `id` |
| `DUPLICATE_NAME` | 409 | Connection names must be unique |
| `INTERNAL_ERROR` | 500 | Unexpected. The stack trace is logged (see the [Logs page](../guide/06-logs-page.md)), never returned |

## Destination listing reasons

These are **not** error codes. They are the `reason` on a **successful (200)** `GET /destinations`, and
appear only when `availability` is not `COMPLETE`. A broker that is reachable but declines is an answer,
not a fault.

| `reason` | Meaning |
|---|---|
| `DESTINATION_LIST_NOT_PERMITTED` | Connected, but this user may not ask. Kafka `Describe` ACL, Artemis management permission, IBM MQ `+dsp` |
| `DESTINATION_LIST_NOT_AVAILABLE` | The mechanism is not there — no `SYSTEM.ADMIN.COMMAND.QUEUE`, no management address, or a command the queue manager refused |
| `DESTINATION_LIST_TIMED_OUT` | No answer in the budget. On IBM MQ this almost always means the command server is stopped |
| `DESTINATION_LIST_CAPPED` | Our own `limit` cut the list. `truncated` is true; narrow it with `prefix` |
| `DESTINATION_LIST_INDISTINGUISHABLE` | **ActiveMQ Classic only.** No advisories arrived, which looks the same as a broker with no destinations |

## Kafka browse stop reasons

A Kafka search (`contains` / `since`) reports how far it got in `providerNote`: `MATCH_CAP` (stopped at the
result cap — more matches may exist), `SCAN_CAP` (stopped at the scan cap — a match may be deeper), or
`TIME_CAP`. Narrow the search with `since`.

---

[← REST API](01-rest-api.md) · [Book index](../README.md) · [Next: Limitations →](03-limitations.md)
