# Kafka is not a queue

> Three of the four providers speak JMS. Kafka does not, and this tool does not pretend it does.

> **At a glance**
> - `KafkaMessagingOperations` drives a producer, consumer and admin client **directly** — no JMS bridge.
> - Destination = **topic**; message ID = synthetic **`topic-partition-offset`** (e.g. `orders-3-4711`).
> - Browse **never commits** an offset and the consumer has **no `group.id`**.
> - "Depth" is labelled **Retained**: an exact count of records inside retention, **not** a backlog.
> - **Delete one is impossible** (501). Purge truncates partitions with `deleteRecords()`.
> - Admin: properties, config edit, copy topic, add partitions, reassign replicas, delete topic.

## How the model differs

| Operation | On a JMS queue | On Kafka |
|---|---|---|
| Destination | A queue | A **topic** with N partitions. The UI says "topic"; the same `queueName` query parameter carries it |
| Message ID | `JMSMessageID`, assigned by the broker | Records have **no id**. Identity is `(topic, partition, offset)`, so the id is the synthetic **`topic-partition-offset`** — e.g. `orders-3-4711`. Partition, offset, key and timestamp also appear under Headers |
| Browse | Opens a `QueueBrowser` | Assigns every partition, seeks to the beginning, polls. **Never commits an offset, and the consumer has no `group.id` at all** — a browse cannot create, join or move a consumer group |
| Depth | Browse-and-count, capped at 10,000, sometimes `N+` | `Σ(end offset − start offset)` across partitions. **Exact**, never `N+` — but it counts records **retained**, not unconsumed. Records a consumer group has already read still count until retention removes them. Labelled "Retained", not "Depth" |
| Purge | Consumes in a loop | `deleteRecords()` truncates each partition to its end offset. Needs the **`Delete`** ACL. Records produced after the truncation point survive; disk space returns asynchronously |
| Delete one | A selector on `JMSMessageID` | **Impossible** — 501 `OPERATION_NOT_SUPPORTED`. The button is not rendered |
| Delete destination definition | Queue-manager administration outside this app | `Admin.deleteTopics()` requests removal of the topic definition and retained records. The API returns **202** when Kafka accepts the request; disappearance and file cleanup can lag |
| Send | `TextMessage` **or** `BytesMessage` plus string properties (IBM MQ: also an MQRFH2 choice) | `ProducerRecord` with an optional **key** (chooses the partition) and headers. Properties become record headers, UTF-8 encoded, and come back as properties. Returns `topic-partition-offset` |
| Body | Text, bytes and map messages | Bytes, decoded as UTF-8. A **null value is a tombstone**, labelled as one rather than shown as an empty body — on a compacted topic it marks the key for deletion |

> **Why no JMS bridge.** A bridge would have to invent answers for everything in this table. Surfacing the
> difference in the type system is the point: `createTopic` on a JMS provider throws
> `OPERATION_NOT_SUPPORTED`; sending a `messageType` or `targetClient` to Kafka is **rejected** rather than
> silently ignored.

Two more things worth knowing:

- **Compacted topics.** Depth counts only the surviving version of each key, and `deleteRecords()` is
  refused by the broker — reported as 409 with the reason named.
- **Timeouts.** Every call is bounded at about 5 seconds (`mqmanager.kafka.*`); see
  [Configuration](../guide/04-configuration.md#tunables-in-applicationyml).

## Administering topics

For a Kafka connection, **Properties** on an open topic reads one complete admin snapshot:

- partitions, leaders, current replicas, in-sync replicas and visible broker rack/host information;
- every effective topic config, including whether it is an explicit override, inherited, read-only or
  sensitive;
- any active replica reassignment, including target, adding and removing broker IDs.

**Sensitive** config values are returned as null and masked in the UI; the tool never substitutes a
placeholder and presents it as the real value.

### Editing config

Edits use incremental `SET` and `DELETE`, so untouched entries are preserved. **Reset to default** deletes
the topic-level override and shows the inherited value read back from Kafka.

### Changing topology

Kafka cannot commit topology changes atomically with config changes, so they are separate operations:

- A partition count can be **increased, never lowered** (`INVALID_PARTITION_COUNT`).
- **Replica movement** needs an explicit ordered broker-ID list for every partition being changed. Kafka
  does not expose replication factor as one scalar property, so the tool does not choose brokers or claim
  rack awareness for you.
- The HTTP result is **`IN_PROGRESS` (202)** until `listPartitionReassignments` proves the move is complete.
  The page polls only while an assignment is active.

### Copy topic

Creates a new topic from the source's **partition count**, **uniform replication factor** and **explicit
`DYNAMIC_TOPIC_CONFIG` overrides**.

- Inherited broker/default values are deliberately **not** copied — the new topic keeps following future
  cluster defaults.
- Kafka chooses replica placement for the new topic; physical assignments are not copied.
- A source with inconsistent replication factors, or a sensitive override Kafka will not reveal, is
  **refused before any target is created**, rather than producing an apparently exact but incomplete copy.

### Delete topic

`Delete topic` is an irreversible administrative action, distinct from **Purge**. It submits exactly the
named topic to Kafka's `deleteTopics` API and requires the broker setting `delete.topic.enable=true`.

On broker acceptance the HTTP endpoint returns **202 Accepted**. "Accepted" is deliberate: Kafka can
continue exposing topic metadata briefly and retain local segment files on disk while brokers complete the
asynchronous cleanup. The UI clears the active topic and refreshes destination listings, but does not
delete remembered destinations or saved send requests from this application.

### Required ACLs

| Operation | ACL |
|---|---|
| Inspect | `Describe`, `DescribeConfigs` |
| Create / copy | `Create` |
| Change config | `AlterConfigs` |
| Add partitions, reassign replicas | `Alter` |
| Purge, delete topic | `Delete` |

A user can still browse records with fewer permissions, and a denied admin operation is an ordinary **403
`BROKER_NOT_AUTHORIZED`**.

## Compression codecs

Kafka's `zstd-jni`, `snappy-java` and `lz4-java` are bundled so topics using those codecs browse correctly;
see [Testing → The Kafka compression codecs](../development/03-testing.md#the-kafka-compression-codecs).
If a codec cannot load on your platform the result is `COMPRESSION_CODEC_UNAVAILABLE` (502).

## Client version

`kafka-clients` is deliberately **not pinned**: it stays on Spring Boot 3.5.16's managed `kafka.version`
(**3.9.2**).

> **Why not Kafka 4.x.** Nothing here needs it — `deleteRecords`, record headers and the `Duration`
> overloads all predate 3.9 — and Kafka 4 clients drop support for brokers older than 2.1, narrowing what
> this tool can connect to for no gain. Overriding a Boot-managed version also means testing a combination
> Boot itself does not.
>
> `spring-kafka` is not used either: its `KafkaTemplate` and listener containers solve a long-lived-consumer
> problem this tool does not have (it opens a client per operation and closes it), and `spring-kafka-test`
> would break the [portability gate](../development/03-testing.md#the-portability-gate).

## Not supported

`SASL_SSL`, SCRAM, OAUTHBEARER, mTLS · consumer-group inspection, lag or offset reset · choosing a partition
explicitly when sending · reading from a given offset or the tail · Schema Registry, Avro or Protobuf
decoding. See [Limitations](../reference/03-limitations.md).

---

[← Provider differences](01-differences.md) · [Book index](../README.md) · [Next: Message bodies and headers →](03-message-bodies.md)
