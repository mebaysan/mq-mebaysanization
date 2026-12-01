# Limitations

> What this version deliberately does not do, and the assumptions it makes. Knowing these up front saves
> a bug report.

> **At a glance**
> - **No login, no TLS to brokers**, no multi-user access control or audit trail.
> - No connection pooling, no dead-letter browsing, no message editing/replay, no Docker image.
> - Kafka: no SASL_SSL/SCRAM/OAUTHBEARER/mTLS, no consumer-group tools, no tail/offset reads.
> - One instance per data directory. A browse is a **snapshot**, not a live view.

## Not in this version

| Area | Not supported | Why / notes |
|---|---|---|
| **Access** | Login/authentication · multi-user access control · an audit trail | Stated constraint — see [Security model](../guide/05-security.md) |
| **Transport** | TLS to brokers | Plaintext TCP only; Kafka uses `SASL_PLAINTEXT` |
| **Destinations** | A depth or message count in the destination **listing** | See [why](../providers/01-differences.md#discovering-destinations) · Creating or deleting **queue** definitions |
| **Operations** | Connection pooling · dead-letter queue browsing · message replay or editing | JMS messages are immutable once enqueued; editing would have to be delete-then-resend |
| **Packaging** | A Docker image | Build the JAR, or use the [Windows package](../guide/08-windows-package.md) |

### Kafka specifically

- `SASL_SSL`, SCRAM, OAUTHBEARER and mTLS
- Consumer-group inspection, lag or offset reset
- Choosing a partition explicitly when sending (a key chooses it indirectly)
- Reading from a given offset or from the tail rather than the beginning (a `since` timestamp is supported
  for search)
- Schema Registry, Avro or Protobuf decoding
- Deleting topics

(Topic **creation, inspection, config editing, copying, partition increases and replica reassignment** *are*
supported — see [Administering topics](../providers/02-kafka.md#administering-topics).)

## Assumptions

- **One instance per data directory.** H2 opens its file exclusively; a second instance pointed at the same
  `./data` fails with *"Database may be already in use"*. Use `MQMANAGER_DATA_DIR`.
- **Destinations can be listed from the broker, but not from every broker.** Classic with advisories off,
  Artemis denying its management address, IBM MQ with no command server, and Kafka withholding Describe all
  answer "cannot tell you". **Typing a name always works**, on every provider, in every one of those cases.
- **Remembered destinations live in the database**, next to the connection, not in the browser. They are
  bookmarks, not an audit trail — this build has no users to attribute anything to.
- **A message is sent as text unless you choose bytes.** Inbound bodies are rendered as text wherever the
  message type allows. On IBM MQ a message also carries an MQRFH2 header unless you choose the MQ target
  client. See [Message bodies](../providers/03-message-bodies.md).
- **A browse is a point-in-time snapshot**, not a live view.

---

[← Error codes](02-error-codes.md) · [Book index](../README.md) · [Next: Architecture →](../development/01-architecture.md)
