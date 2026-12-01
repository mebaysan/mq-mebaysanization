# MQ mebaysanization

**One web UI and one REST API for operating message queues on ActiveMQ Classic, ActiveMQ Artemis, IBM MQ and
Apache Kafka.**

Save a connection, list what is on the broker, send, browse, inspect, delete one message, purge, administer
and delete Kafka topics, and read the depth — the same screens and the same API wherever an operation is
supported. It ships as **one executable JAR** with the React UI inside, so the only thing a machine needs is
a **Java 21 JRE**.

![Queue explorer: depth, browsed messages and the send panel](docs/screenshots/queue-explorer.png)

> ### ⚠️ No authentication
> There is **no login**. Anyone who can reach the port can read, send, delete and purge messages, and
> delete Kafka topics, on every broker you configured, using the credentials you stored. Run it on
> **localhost** or behind an **authenticating reverse proxy**. Never expose it to a network you do not
> control.
> → [Security model](docs/guide/05-security.md)

## Quick start

```bash
mvn clean package                              # JDK 21+, Maven 3.9+; Node is downloaded for you
java -jar target/mq-mebaysanization-*.jar
```

Open **<http://localhost:48080>**, create a connection, press **Test connection**, then **Browse…**.
The running Maven project version is shown in version banners in the app header and footer.
Full walk-through: [Getting started](docs/guide/01-getting-started.md).

> There is no pre-built download: the JAR bundles IBM's MQ client, which cannot be redistributed. You build
> your own — see [Licensing](docs/licensing.md).

## What it does

| | ActiveMQ Classic | Artemis | IBM MQ | Kafka |
|---|:-:|:-:|:-:|:-:|
| Test connection | ✅ | ✅ | ✅ | ✅ |
| List queues / topics (**Browse…**) | ✅ ¹ | ✅ | ✅ | ✅ |
| Send (text / bytes) | ✅ | ✅ | ✅ | ✅ (bytes, + key) |
| Browse without consuming | ✅ first 400 | ✅ all | ✅ committed | ✅ within retention |
| Depth | `N+` over 10 000 | `N+` over 10 000 | `N+` over 10 000 | exact, **"retained"** |
| Delete one message | ✅ usually | ✅ | ✅ | ❌ impossible |
| Purge | ✅ capped | ✅ capped | ✅ capped | ✅ `deleteRecords` |
| Create destination | on first use | on first use | ❌ | ✅ **New topic** |
| Delete destination definition | — | — | — | ✅ **Delete topic** |
| Topic administration | — | — | — | ✅ (config, topology, copy, delete) |

¹ Needs advisories on; an empty result is reported as *could not list*, never as *empty*.

Three of the four speak JMS. **Kafka does not, and this tool does not pretend it does** — see
[Kafka is not a queue](docs/providers/02-kafka.md).

## The one rule: results must not lie

The brokers genuinely differ, and the tool surfaces it instead of smoothing it over.

- A number is never shown as exact when it is a floor: **`5+`**, not `5`.
- A capped purge never says "queue is empty"; it says **why it stopped**.
- A broker that *declines* to be listed is **not an error** — you get a clear reason, and typing a name
  still works.
- "Not on the queue" and "could not be singled out" are different answers.

Background: [Architecture → Results must not lie](docs/development/01-architecture.md#results-must-not-lie).

## Documentation

**📖 [Read the book →](docs/README.md)** — or jump straight in:

| I want to… | Go to |
|---|---|
| Install and run it | [Getting started](docs/guide/01-getting-started.md) |
| Connect to a broker | [Connecting](docs/guide/02-connecting.md) |
| Learn the screens | [Using the app](docs/guide/03-using-the-app.md) |
| Change port / data dir / key | [Configuration](docs/guide/04-configuration.md) |
| Understand what is (not) secure | [Security model](docs/guide/05-security.md) |
| Fix a problem | [Troubleshooting](docs/guide/07-troubleshooting.md) · [Error codes](docs/reference/02-error-codes.md) |
| Know how brokers differ | [Provider differences](docs/providers/01-differences.md) |
| Script against it | [REST API](docs/reference/01-rest-api.md) |
| Run it on a Windows VDI | [Windows package](docs/guide/08-windows-package.md) |
| Contribute | [Development workflow](docs/development/02-dev-workflow.md) · [Architecture](docs/development/01-architecture.md) · [CONTRIBUTING](CONTRIBUTING.md) |

## Configuration in one table

| Variable | Default | Purpose |
|---|---|---|
| `MQMANAGER_PORT` | `48080` | HTTP port for UI and API |
| `MQMANAGER_DATA_DIR` | `./data` | H2 database and encryption key |
| `MQMANAGER_ENCRYPTION_KEY` | *(generated)* | Base64 32-byte AES key for stored passwords |
| `MQMANAGER_LOG_PAYLOADS` | `true` | Allow message bodies in DEBUG logs — set `false` to forbid |

Everything else: [Configuration](docs/guide/04-configuration.md). **Back up `data/encryption.key`.**

## Screens

<table>
<tr>
<td width="50%" valign="top">

**Connections** — saved brokers; passwords encrypted at rest and never returned by the API.

<img alt="Connections list showing ActiveMQ Classic, Artemis, IBM MQ and Kafka profiles" src="docs/screenshots/connections.png">

</td>
<td width="50%" valign="top">

**Connection form** — pick the provider; only its fields appear.

<img alt="Connection form with the IBM MQ provider selected" src="docs/screenshots/connection-form.png">

</td>
</tr>
<tr>
<td width="50%" valign="top">

**Logs** — a live, in-memory tail; not an audit trail.

<img alt="Logs page with level filters and a live tail of broker operations" src="docs/screenshots/logs.png">

</td>
<td width="50%" valign="top">

**Manual** — built in; its provider table is generated from the same constants the UI uses.

<img alt="Built-in manual with contents and the provider differences table" src="docs/screenshots/manual.png">

</td>
</tr>
</table>

## Not in this version

No login · no TLS to brokers · no connection pooling · no dead-letter browsing · no message replay/editing ·
no Docker image · Kafka: no SASL_SSL/SCRAM/mTLS, consumer-group tools or Schema Registry.
Full list: [Limitations](docs/reference/03-limitations.md).

## Contributing and security

- Contributing: [CONTRIBUTING.md](CONTRIBUTING.md) — open an issue first; Conventional Commits.
- Vulnerabilities: [SECURITY.md](SECURITY.md) — **do not open a public issue**.

## License

**Apache License 2.0** for this project's own source — see [LICENSE](LICENSE) and [NOTICE](NOTICE).
That grants nothing in bundled dependencies. In particular the **IBM MQ client** is under IBM's own licence
and is not open source: **do not hand a built JAR to anyone outside your organisation without reading
[Licensing](docs/licensing.md).**

*IBM* and *IBM MQ* are trademarks of International Business Machines Corporation. *Apache*, *ActiveMQ*,
*Artemis* and *Kafka* are trademarks of the Apache Software Foundation. Not affiliated with or endorsed by
either.
