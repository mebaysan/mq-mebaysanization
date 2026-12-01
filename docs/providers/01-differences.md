# Provider differences

> The brokers genuinely differ. This tool surfaces each difference instead of pretending they are
> identical. Read this chapter to understand *why* a result says what it says.

> **At a glance**
> - **Discovery** (Browse…): each provider answers differently, and each can be switched off. A broker that
>   declines is a **200 with `availability=UNAVAILABLE`**, not an error.
> - **Browse** is a snapshot and not always complete → depth shown as **`N+`** when it is a floor.
> - **Delete one**: IBM MQ and Artemis at any depth; Classic usually; **Kafka never** (501).
> - **Create**: Classic/Artemis create on first use; IBM MQ never; Kafka depends on the broker setting.
> - **Delete topic**: Kafka only, through the admin API; the operation is accepted asynchronously.
> - **Purge**: capped at 50,000 messages / 30 s on JMS, and the result always says why it stopped.

## The matrix

| | ActiveMQ Classic | Artemis | IBM MQ | Kafka |
|---|---|---|---|---|
| **Protocol** | JMS | JMS | JMS | Native client (no JMS) |
| **Destination** | queue / topic | queue / topic | queue / topic | **topic** (N partitions) |
| **Listing mechanism** | Advisory topics | Management request | PCF | `Admin.listTopics` |
| **Empty listing trustworthy?** | **No** | Yes | Yes | Yes |
| **Browse sees** | First 400 (`maxBrowsePageSize`) | Everything, incl. paged | Everything committed | Everything within retention |
| **Depth** | Browse-and-count, `N+` over 10,000 | same | same | **Exact**, but means "retained" |
| **Delete one** | Usually | Any depth | Any depth | **Impossible** (501) |
| **Create on first use** | Yes | Yes (then deletes when idle and empty) | **No** (MQRC 2085) | Depends on `auto.create.topics.enable` |
| **Delete destination definition** | — | — | — | `Admin.deleteTopics` (**202 accepted**) |
| **Purge** | Consume loop | Consume loop | Consume loop | `deleteRecords()` |

## Discovering destinations

**Browse…** on the queue page asks the broker what it has. Every provider answers a different way, and
every way can be switched off by whoever runs the broker.

| Provider | How it is asked | What stops it answering | Is an empty answer trustworthy? |
|---|---|---|---|
| ActiveMQ Classic | Advisory topics, over the connection already open | `advisorySupport=false` on the broker | **No.** Nothing arriving and nothing existing look identical from a client, so an empty result is reported as *could not list* |
| Artemis | A management request to `activemq.management` | The management address disabled, or no permission to send to it | Yes — a successful empty reply means empty |
| IBM MQ | PCF, through `SYSTEM.ADMIN.COMMAND.QUEUE` | The command server stopped (`START CMDSERV`), or no `+dsp` on the queue manager | Yes |
| Kafka | `Admin.listTopics` | The cluster ACL withholding Describe | Yes |

### Unreachable is an error; declined is an answer

- Broker **could not be reached** → the request **fails** with the standard error (502 / 401 / …).
- Broker **answered but would not answer *this*** (advisories off, ACL denies, command server stopped) →
  **200** with `availability` set to `UNAVAILABLE`, a `reason` code and a sentence saying what happened.

The picker shows that instead of a list, and typing a name keeps working. `availability` has three
values:

| Value | Meaning |
|---|---|
| `COMPLETE` | The whole listing. **Only here does an empty list mean "nothing there".** |
| `PARTIAL` | Part came back. On Artemis and IBM MQ queues and topics are two separate calls and one can be refused while the other succeeds |
| `UNAVAILABLE` | The broker declined. See the `reason` codes in [Error codes](../reference/02-error-codes.md#destination-listing-reasons) |

Names the broker owns — `SYSTEM.*` on IBM MQ, `__consumer_offsets` on Kafka, `activemq.notifications` on
Artemis — are flagged `internal` and hidden behind a toggle. On Kafka the flag is the broker's own
`isInternal()`, not a guess from the name.

`prefix` is a **name prefix, not a substring**, on every provider: IBM MQ pushes it down as `prefix*`; the
others apply it after the fact. Substring search is a client-side thing the picker does over the page it
already has, and it says so.

> **Why there is no depth column.** IBM MQ could answer in one `INQUIRE_Q` and Kafka in one `endOffsets`
> sweep, but the three JMS providers have no cheap count — it would be a browse-and-count *per queue*,
> turning one click into thousands of round trips. A number exact on two providers, ruinous on one and
> absent on another would mean different things depending on the broker.

> **Why not JMX for ActiveMQ Classic.** It would give depths too, but it needs a JMX/RMI port that is
> usually closed and a second set of credentials, and RMI is a deserialization attack surface in a build
> with no authentication. Advisories ride the connection this tool already has.

Remembered destinations are covered in [Using the app](../guide/03-using-the-app.md#2-remembered-destinations).

## Browsing is not always complete

| Provider | What a browse sees |
|---|---|
| ActiveMQ Classic | Capped at the destination's `maxBrowsePageSize` (**400** by default). The enumeration simply ends — no error, no flag. The queue may hold more than is listed |
| Artemis | The whole queue, including paged messages. Complete as of the moment of the scan |
| IBM MQ | Everything committed. **Uncommitted messages are never visible**, and on a priority-ordered queue anything higher-priority arriving mid-scan will not appear |
| Kafka | Every record still inside the **retention window**, from the start of every partition. Nothing is consumed and no offset is committed, so the same records are there next time |

Because of this the UI always says "showing the first N", never a total, and a depth that cannot be
promised is rendered as **`N+`**. An empty queue is always an exact **`0`**. A browse is a point-in-time
snapshot, not a live view.

Depth is a browse-and-count: `jakarta.jms` has no depth API and none of the three providers adds one. It
is capped at 10,000 (`mqmanager.depth.ceiling`). Provider-native depth (JMX for Classic, the management API
for Artemis, PCF for IBM MQ) would lift that and is out of scope.

## Deleting one message

Deleting by ID opens a consumer with the selector `JMSMessageID='ID:…'`. The `ID:` prefix is always
included — for all three JMS brokers.

| Provider | Reach |
|---|---|
| IBM MQ | Any depth. The selector becomes an `MQGET` with `MQMO_MATCH_MSG_ID`, a native queue-manager match |
| Artemis | Any depth. The selector is evaluated across the paging cursor |
| ActiveMQ Classic | Usually fine, but on a deep queue under memory pressure the broker will not hand a specific message to a selector |
| Kafka | **Impossible.** A partition is an append-only log. The per-row Delete button is not rendered, and the API answers **501 `OPERATION_NOT_SUPPORTED`** |

When a message cannot be delivered to the selector, the tool does **not** report "already deleted". It
re-checks with a non-destructive browse and answers precisely:

| Re-check finds | Response |
|---|---|
| The message on the queue | **409 `MESSAGE_UNREACHABLE`** — still there, just cannot be singled out |
| Provably absent | **200 `{"deleted": false}`** — already consumed, expired, or a wrong ID |
| The re-check itself was truncated | **409 `MESSAGE_NOT_LOCATABLE`** — it refuses to guess |

> ⚠️ An all-zeros message ID (`ID:000…0`) is **rejected outright** (`MESSAGE_ID_INVALID`). On IBM MQ that
> value is a documented **wildcard that matches any message on the queue**, so accepting it would delete
> something arbitrary.

## Creating queues

- **ActiveMQ Classic** and **Artemis** create a queue the first time you use it, so a **typo shows up as a
  new empty queue** rather than an error. Artemis then deletes it again once it is idle and empty, which
  can look like the queue vanished.
- **IBM MQ** never creates queues on demand — an unknown name reports MQRC 2085 (`QUEUE_NOT_FOUND`).
- **Kafka** is the only "it depends": `auto.create.topics.enable=true` creates the topic, and `false`
  does not. Most production clusters turn it off. Rather than guess, the UI says a topic **may** not exist
  and the error names the setting. Explicit creation is available via **New topic**.

## Purging

On the JMS brokers, purge consumes messages in a loop with `AUTO_ACKNOWLEDGE`, capped at **50,000 messages
or 30 seconds**. The response **always says why it stopped**, so a purge halted by a cap is never reported
as "the queue is now empty".

On IBM MQ, read-ahead is disabled during purge: without that, the queue manager discards buffered messages
when the consumer closes and the count would silently under-report.

**Kafka does not consume anything.** Purge calls `AdminClient.deleteRecords()` to move each partition's
**log start offset** to its end offset.

- No message or time cap, because there is no loop.
- The count is real: the sum of how far each partition's low watermark actually moved, as reported back by
  the broker — not the offset that was requested.
- If some partitions are truncated and others refused (a partial `Delete` ACL), the result is **409
  `PURGE_PARTIAL`** stating how many records were removed and how many partitions failed — never a clean
  success.
- Needs the `Delete` ACL; a **compacted** topic is refused by the broker.

---

[← Windows package](../guide/08-windows-package.md) · [Book index](../README.md) · [Next: Kafka is not a queue →](02-kafka.md)
