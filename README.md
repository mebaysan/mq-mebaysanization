# MQ mebaysanization

One web UI for operating message queues on **Apache ActiveMQ Classic**, **Apache ActiveMQ Artemis**,
**IBM MQ** and **Apache Kafka**. Pick a provider, save the connection details, then list what is on the
broker, send messages, browse a queue, inspect or delete a single message, purge, and read the depth —
the same screens and the same REST API whichever broker is behind them. Destinations you open are
remembered, so getting back to one is a click.

Three of the four speak JMS. Kafka does not, and this tool does not pretend it does: where its model
genuinely differs — a topic instead of a queue, a depth that counts retained records rather than a
backlog, a log that cannot have one record removed from it — the UI and the API say so rather than
papering over it. See [Kafka is not a queue](#kafka-is-not-a-queue).

Everything ships as **one executable JAR**. The compiled React UI is embedded inside it, so the only
thing a machine needs to run this is a **Java 21 JRE**: no Node, no database server, no native IBM MQ
client installation.

```bash
mvn clean package
java -jar target/mq-mebaysanization-*.jar
# then open http://localhost:48080
```

The JAR carries its version in the filename — `mq-mebaysanization-<version>.jar` — so an archived or
copied JAR says what it is without anyone having to rename it. The same Maven project version appears
in the version banner in the app footer.

---

## ⚠️ This version has no authentication

There is no login. **Anyone who can reach the port can read, send, delete and purge messages on every
broker you have configured, using the credentials you stored** — and read this application's own recent
log lines on the [Logs page](#the-logs-page). Run it on localhost, or put it behind an authenticating
reverse proxy. Do not expose it to a network you do not control.

This is also why the H2 console is disabled and why the database opens no network listener.

---

## The app

Four screens, one REST API behind them, and the same behaviour whichever broker is configured. The
shots below are the real UI against a live ActiveMQ Classic broker — nothing is mocked up.

**Queue explorer.** The screen you will spend your time on: read the depth, browse what is queued,
inspect or delete one message, purge, and send — with the destinations you have opened remembered as
chips under the name box. Note the depth: **`5+`, not `5`**. ActiveMQ Classic caps what a browser may
see, so the honest answer is a floor and the UI says which limit produced it. Reading a number here
never means more than the broker actually promised.

![Queue explorer: depth, browsed messages and the send panel](docs/screenshots/queue-explorer.png)

<table>
<tr>
<td width="50%" valign="top">

**Connections.** Saved brokers across all four providers. Passwords are encrypted on disk and the
response type has no field to return one in.

<img alt="Connections list showing ActiveMQ Classic, Artemis, IBM MQ and Kafka profiles" src="docs/screenshots/connections.png">

</td>
<td width="50%" valign="top">

**Connection form.** Pick the provider first; the form then shows only the fields that provider
actually uses — queue manager and channel for IBM MQ, bootstrap servers for Kafka.

<img alt="Connection form with the IBM MQ provider selected" src="docs/screenshots/connection-form.png">

</td>
</tr>
<tr>
<td width="50%" valign="top">

**Logs.** A live view of what the process is doing, filterable by level, logger and time — useful for
watching an operation land on the broker. In memory only, and emptied on restart.

<img alt="Logs page with level filters and a live tail of broker operations" src="docs/screenshots/logs.png">

</td>
<td width="50%" valign="top">

**Manual.** The whole tool explained in the order you need it, including a per-provider differences
table generated from the same constants the UI branches on — so it cannot drift out of date.

<img alt="Built-in manual with contents and the provider differences table" src="docs/screenshots/manual.png">

</td>
</tr>
</table>

---

## Requirements

**To run:** a Java 21 or newer JRE. Nothing else.

**To build:** JDK 21+, Maven 3.9+, and network access to Maven Central, `nodejs.org` and
`registry.npmjs.org`. Maven downloads its own Node (v24.19.0) into `frontend/node/` — you do not need
Node installed, and nothing Node-related ends up in the JAR.

### Windows executable

On Windows, run the repository's one-command generator:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\generate-windows-exe.ps1
```

You may also double-click `scripts\build-windows-app.bat`. The script verifies that a JDK 21 with
`jpackage` is selected, uses `target\mq-mebaysanization-<version>.jar` when present, and otherwise runs
`mvn clean package` automatically. Use `-BuildJar` to force a fresh Maven build or `-Jar <path>` to
package a specific pre-built JAR.

The default output is a portable Windows app image in
`scripts\dist\MQ mebaysanization\`, including `MQ mebaysanization.exe` and its bundled JRE, plus the
single-file hand-off `scripts\dist\MQ-mebaysanization-<version>-win.zip`. Keep the generated folders
beside the `.exe`; copy the zip as a unit and extract it before launching. `BASLAT.bat` is the preferred
VDI launcher because it keeps runtime data under `%LOCALAPPDATA%` and leaves startup errors visible.

To create a standard installer instead, use `-Type exe` (requires the WiX Toolset) or `-Type msi`.
`jpackage` is platform-specific, so these commands must run on Windows.

On macOS, use the Windows package generator:

```bash
./scripts/generate-windows-exe-mac.sh --build
```

When a compatible prior `MQ-mebaysanization-*-win.zip` exists on `~/Desktop`, the script reuses its
trusted Windows `.exe` and bundled JRE, swaps in the newly built `app/`, binary-patches only an
equal-length embedded JAR filename, and verifies the patch.

If no template exists, it generates a real template on the Mac instead: it downloads the latest
Eclipse Temurin 21 Windows x64 JRE from Adoptium (with its published SHA-256 checksum), extracts the
Spring Boot JAR, and cross-compiles the repository's Go launcher to a Windows x86-64 PE console
executable. The resulting zip has the same portable `app/` + `jre/` + `.exe` layout and can be reused
for later equal-length versions. A `--jre-zip <path>` override supports an offline supplied Temurin
JRE; `--refresh-jre` replaces the local cache. Go, `curl`, `plutil`, and `shasum` are required only
for this from-scratch path.

Pass `--template <path>` to require a specific reusable template, `--jar <path>` for a pre-built fat
JAR, and `--output <path>` for another destination. An explicitly supplied template whose old and new
JAR filenames differ in length is rejected rather than returning an `.exe` that still points at the
old JAR; omit `--template` and the script generates a fresh launcher instead.

The packaged executable contains the IBM MQ client carried by the application's JAR. It is intended
for this project's own internal VDI use; do not publish or redistribute it outside the organisation.

### Client versions

ActiveMQ Classic and Artemis are pinned in `pom.xml` for reasons documented there. `kafka-clients` is
deliberately **not** pinned: it stays on Spring Boot 3.5.16's managed `kafka.version`, **3.9.2**.
4.3.1 is available, but nothing here needs it — `deleteRecords`, record headers and the
`Duration`-taking overloads all long predate 3.9 — and Kafka 4 clients drop support for brokers older
than 2.1, which would narrow what this tool can connect to for no gain. Overriding a Boot-managed
version also means testing a combination Boot itself does not.

`spring-kafka` is not used at all. Its `KafkaTemplate` and listener containers solve the long-lived
consumer problem this tool does not have — it opens a client per operation and closes it again — and
`spring-kafka-test` would break the portability gate (see [Testing](#testing)).

---

## Configuration

All settings are environment variables with sensible defaults.

| Variable | Default | Purpose |
|---|---|---|
| `MQMANAGER_PORT` | `48080` | HTTP port for both the UI and the API |
| `MQMANAGER_DATA_DIR` | `./data` | Holds the H2 database and the encryption key |
| `MQMANAGER_ENCRYPTION_KEY` | *(generated)* | Base64-encoded 32-byte AES key. When unset, one is generated into the data directory on first run |
| `MQMANAGER_LOG_PAYLOADS` | `true` | Permits message bodies to be written to the log at DEBUG. **Enabled**, so the only thing keeping bodies out of the log is the log level. Set it to `false` to keep them out whatever the level |

Everything else is tuned in `application.yml` rather than by environment variable, because it is
rarely touched: `mqmanager.browse.*`, `purge.*`, `depth.*`, `delete.*`, `kafka.*`, `logs.*`, and
`mqmanager.destinations.*` (the limits, timeouts and per-provider knobs behind
[Discovering destinations](#discovering-destinations), plus `saved-per-connection`). Each is commented
in place with why it is set where it is.

The data directory ends up holding:

```
data/mqmanager.mv.db    the H2 database with your saved connection profiles and remembered destinations
data/encryption.key     the AES key protecting stored broker passwords (mode 0600 where supported)
```

### Encryption and key management

Broker passwords are encrypted with AES-256-GCM before being written to the database, using a fresh
random IV per value. The **password field** is never returned by any endpoint — the response type has no
field for one at all — and never appears in a log line.

**That guarantee covers the password field and nothing else.** The broker URL override is stored and
returned in the clear, because the edit form has to round-trip it. If you paste
`tcp://user:secret@host:61616` into it, that password sits unencrypted in the database and comes back
from `GET /api/connections` — which, in a build with no authentication, means anyone who can reach the
port. Put credentials in the username and password fields, which are encrypted, and keep the override
for what it is for: expressing a URL shape the plain fields cannot. See
[Connecting to each provider](#connecting-to-each-provider).

**Back up `data/encryption.key`.** Without it the stored passwords cannot be decrypted. If the key is
lost or rotated, the application still starts and still lists every connection; only the operations that
actually need a password fail, and the affected connections are flagged in the UI so you can re-enter
them. Supply your own key with `MQMANAGER_ENCRYPTION_KEY` if you would rather manage it yourself.

On Windows the key file falls back to `File.setReadable`/`setWritable`, which is weaker than POSIX
`0600`; its real protection there comes from the directory's inherited ACLs. A warning is logged if even
that fails.

---

## Connecting to each provider

| Field | ActiveMQ Classic | Artemis | IBM MQ | Kafka |
|---|---|---|---|---|
| Host / port | yes (default 61616) | yes (default 61616) | yes (default 1414) | **not supported** |
| Bootstrap servers | — | — | — | **required** (e.g. `broker1:9092,broker2:9092`) |
| Username / password | optional | optional | optional | optional (SASL/PLAIN) |
| Broker URL override | optional | optional | **not supported** | **not supported** |
| Queue manager | — | — | **required** | — |
| Channel | — | — | **required** (e.g. `DEV.APP.SVRCONN`) | — |

The three addressing styles are mutually exclusive, and a field that does not apply to the chosen
provider is **rejected** rather than ignored — a saved row that carried both a host and a bootstrap
list would leave no way to tell which was meant to be authoritative. The form hides the fields that do
not apply, so this only bites someone calling the API directly.

**Broker URL override** is used verbatim in place of `tcp://host:port`, with nothing appended. That is
the point of it: it is how you express something the plain fields cannot, such as
`failover://(tcp://a:61616,tcp://b:61616)?maxReconnectAttempts=1`.

> **Do not put credentials in it.** Unlike the password field, this one is **not encrypted** — the edit
> form has to round-trip it, so it is stored as typed and returned as typed by `GET /api/connections`,
> which no login stands in front of. A `user:password@` you paste here is masked in logs and error
> messages, but it is readable in the API response and in the H2 file. Use the username and password
> fields instead.

IBM MQ connects in **client mode over TCP** only. Bindings mode is never used and is not exposed —
it requires a native MQ server installation and would break the "just a JRE" promise.

**Kafka** addresses a cluster, not one endpoint, so it takes a comma-separated list of seed brokers
instead of a host and a port. One is enough — Kafka discovers the rest from it — but listing several
means a single broker being down does not stop you connecting.

TLS to brokers is **not supported in v1**; connections are plaintext TCP. For Kafka that means a
username and password are sent as **`SASL_PLAINTEXT` with the `PLAIN` mechanism**: they cross the wire
unencrypted, and the connection form says so. Leave both blank for an unauthenticated cluster, which
selects plain `PLAINTEXT`. `SASL_SSL`, SCRAM, OAUTHBEARER and mTLS are out of scope in v1.

---

## Provider behaviour differences

These are real differences between the brokers, not quirks of this tool. The UI surfaces each one rather
than pretending the three are identical.

### Discovering destinations

**Browse…** on the queue page asks the broker what it has. Every provider answers a different way, and
every one of those ways can be switched off by whoever runs the broker.

| Provider | How it is asked | What stops it answering | Is an empty answer trustworthy? |
|---|---|---|---|
| ActiveMQ Classic | Advisory topics, over the connection already open | `advisorySupport=false` on the broker | **No.** Nothing arriving and nothing existing are identical from a client, so an empty result is reported as *could not list* |
| Artemis | A management request to `activemq.management` | The management address disabled, or no permission to send to it | Yes — a successful reply that is empty means empty |
| IBM MQ | PCF, through `SYSTEM.ADMIN.COMMAND.QUEUE` | The command server stopped (`START CMDSERV`), or no `+dsp` on the queue manager | Yes |
| Kafka | `Admin.listTopics` | The cluster ACL withholding Describe on the cluster | Yes |

A broker that will not answer is **not an error**. The request succeeds with `availability` set to
`UNAVAILABLE`, a `reason` code and a sentence saying which of the above happened — the connection is
fine, and broker policy is a legitimate answer to "what have you got?". The picker shows that instead of
a list, and typing a name keeps working. The three states are `COMPLETE`, `PARTIAL` (part of the listing
came back — on Artemis and IBM MQ the queues and the topics are two separate calls, and one can be
refused while the other succeeds) and `UNAVAILABLE`.

Names the broker owns rather than the user — `SYSTEM.*` on IBM MQ, `__consumer_offsets` on Kafka,
`activemq.notifications` on Artemis — are flagged `internal` and hidden behind a toggle. On Kafka the
flag is the broker's own `isInternal()`, not a guess from the name.

**There is deliberately no depth column.** IBM MQ could answer it in one `INQUIRE_Q` and Kafka in one
`endOffsets` sweep, but the three JMS providers have no cheap count — it would mean a browse-and-count
*per queue*, turning one click into thousands of round trips. A number that is exact on two providers,
ruinous on one and absent on another means different things depending on the broker, which is exactly
what the rest of this tool refuses to do. Open a destination to see its depth.

JMX was considered for ActiveMQ Classic and rejected. It would give depths too, but it needs a JMX/RMI
port that is usually closed, a second set of credentials, and RMI is a deserialization attack surface in
a build with no authentication. Advisories ride the connection this tool already has.

Destinations you open are remembered per connection — pinned ones first, then most recent — and they
keep working on a broker that refuses to be listed. They are stored in the database beside the
connection, so they survive a different browser or machine, and they are deleted with the connection.
The list is capped at `mqmanager.destinations.saved-per-connection` (50), evicting the oldest unpinned
entries; pinned ones are never evicted, so that cap is soft.

### Browsing is not always complete

| Provider | What a browse sees |
|---|---|
| ActiveMQ Classic | Capped at the destination's `maxBrowsePageSize` (**400** by default). The enumeration simply ends — no error, no flag. The queue may hold more than is listed |
| Artemis | The whole queue, including paged messages. Complete as of the moment of the scan |
| IBM MQ | Everything committed. **Uncommitted messages are never visible**, and on a priority-ordered queue anything higher-priority arriving mid-scan will not appear |
| Kafka | Every record still inside the **retention window**, read from the start of every partition. Nothing is consumed and no offset is committed, so the same records are there next time |

Because of this the UI always says "showing the first N", never a total, and a depth that cannot be
promised is rendered as **`N+`** rather than `N`. An empty queue is always reported as an exact `0`.

Depth is a browse-and-count: `jakarta.jms` has no depth API and none of the three providers adds one.
It is capped at 10,000. Provider-native depth (JMX for Classic, the management API for Artemis, PCF for
IBM MQ) would be the way to lift that, and is out of scope here.

### Deleting one message

Deleting by ID opens a consumer with the selector `JMSMessageID='ID:…'`. The `ID:` prefix is always
included — for all three brokers.

| Provider | Reach |
|---|---|
| IBM MQ | Any depth. The selector becomes an `MQGET` with `MQMO_MATCH_MSG_ID`, a native queue-manager match |
| Artemis | Any depth. The selector is evaluated across the paging cursor |
| ActiveMQ Classic | Usually fine, but on a deep queue under memory pressure the broker will not hand a specific message to a selector |
| Kafka | **Impossible.** A partition is an append-only log; there is no operation that removes one record and leaves its neighbours. The per-row Delete button is not rendered at all, and the API answers **501 `OPERATION_NOT_SUPPORTED`** |

When a message cannot be delivered to the selector, the tool does **not** report "already deleted". It
re-checks with a non-destructive browse and answers precisely:

- found on the queue → **409 `MESSAGE_UNREACHABLE`** — it is still there, it just cannot be singled out
- provably absent → **200 `{"deleted": false}`** — already consumed, expired, or a wrong ID
- the re-check itself was truncated → **409 `MESSAGE_NOT_LOCATABLE`** — we refuse to guess

An all-zeros message ID (`ID:000…0`) is rejected outright. On IBM MQ that value is a documented
**wildcard that matches any message on the queue**, so accepting it would delete something arbitrary.

### Creating queues

ActiveMQ Classic and Artemis create a queue the first time you use one, so a typo shows up as a new
empty queue rather than an error. Artemis then deletes it again once it is idle and empty, which can look
like the queue vanished. IBM MQ never creates queues on demand — an unknown name reports MQRC 2085.

Kafka is the only "it depends": a broker with `auto.create.topics.enable=true` creates the topic, and
one without it does not. Most production clusters turn it off. Rather than guess, the UI says a topic
**may** not exist and the error names the setting.

### Purging

Purge consumes messages in a loop with `AUTO_ACKNOWLEDGE`, capped at **50,000 messages or 30 seconds**.
The response always says why it stopped, so a purge halted by a cap is never reported as "the queue is
now empty".

Kafka does not consume anything: purge calls `AdminClient.deleteRecords()` to move each partition's
**log start offset** to its end offset. There is no message or time cap because there is no loop. The
count reported is the real one — the sum of how far each partition's low watermark actually moved,
taken from what the broker reports back, not the offset that was requested. If some partitions are
truncated and others are refused (a partial `Delete` ACL), the result is **409 `PURGE_PARTIAL`** stating
how many records were removed and how many partitions failed, never a clean success.

### Kafka is not a queue

Everything above is a difference between brokers that all speak the same API. Kafka does not speak that
API at all, and the differences are bigger. `KafkaMessagingOperations` drives a producer, a consumer and
an admin client directly; there is no JMS bridge, because a bridge would have to invent answers for the
things below.

| Operation | On a JMS queue | On Kafka |
|---|---|---|
| Destination | A queue | A **topic** with N partitions. The UI says "topic" and the same `queueName` query parameter carries it |
| Message id | `JMSMessageID`, assigned by the broker | Records have **no id**. Identity is `(topic, partition, offset)`, so the id is the synthetic **`topic-partition-offset`** — e.g. `orders-3-4711`. Partition, offset, key and timestamp also appear under Headers |
| Browse | Opens a `QueueBrowser` | Assigns every partition, seeks to the beginning, polls. **Never commits an offset, and the consumer has no `group.id` at all** — so a browse cannot create, join or move a consumer group |
| Depth | Browse-and-count, capped at 10,000, sometimes `N+` | `Σ(end offset − start offset)` across partitions. **Exact**, and never `N+` — but it counts records **retained**, not records unconsumed. Records a consumer group has already read still count until retention removes them. The UI labels it "Retained", not "Depth" |
| Purge | Consumes in a loop | `deleteRecords()` truncates each partition to its end offset. Needs the **`Delete`** ACL on the topic. Records produced after the truncation point survive, and the disk space comes back asynchronously |
| Delete one | A selector on `JMSMessageID` | **Impossible** — 501 `OPERATION_NOT_SUPPORTED`. The button is not rendered |
| Send | `TextMessage` **or** `BytesMessage` — your choice per send — plus string properties. On IBM MQ you also choose per send whether an **MQRFH2 header** goes ahead of the body | `ProducerRecord` with an optional **key** (it chooses the partition) and headers. Properties become record headers, UTF-8 encoded, and come back as properties. Returns `topic-partition-offset` |
| Body | Text, bytes and map messages | Bytes, decoded as UTF-8. A **null value is a tombstone** and is labelled as one rather than shown as an empty body — on a compacted topic it marks the key for deletion |

Two more things worth knowing:

- **Compacted topics.** Depth counts only the surviving version of each key, and `deleteRecords()` is
  refused by the broker — reported as 409 with the reason named.
- **Timeouts.** Kafka's own defaults run to minutes; `max.block.ms` alone is 60 seconds, and it is what
  a producer waits on for a topic that does not exist. Every call here is bounded at ~5 seconds
  (`mqmanager.kafka.*`), which is why a dead broker reports an error instead of freezing the page.

### Administering Kafka topics

For a Kafka connection, **Properties** on an open topic reads one complete admin snapshot:

- partitions, leaders, current replicas, in-sync replicas and visible broker rack/host information;
- every effective topic config, including whether it is an explicit topic override, inherited, read-only
  or sensitive;
- any active replica reassignment, including target, adding and removing broker IDs.

Sensitive config values are returned as null and masked in the UI; this application never substitutes a
placeholder and presents it as the real value. Configuration editing uses incremental `SET` and
`DELETE` operations, so untouched config entries are preserved. **Reset to default** deletes the
topic-level override and shows the inherited value read back from Kafka.

Topology changes are separate operations because Kafka cannot commit them atomically with config
changes:

- a partition count can be increased, never lowered;
- replica movement requires an explicit ordered broker-ID list for every partition being changed;
- Kafka does not expose replication factor as one scalar property. The tool therefore does not choose
  brokers or claim rack awareness on the user's behalf;
- the HTTP result is `IN_PROGRESS` (202) until `listPartitionReassignments` proves the move is
  complete. The page polls only while an assignment is active.

**Copy topic** creates a new topic from the source's partition count, uniform replication factor and
explicit `DYNAMIC_TOPIC_CONFIG` overrides. Inherited broker/default values are deliberately not copied:
the new topic continues to follow future cluster defaults. Kafka chooses replica placement for the new
topic; physical broker assignments are not copied. A source with inconsistent replication factors or a
sensitive override Kafka will not reveal is refused before any target is created, rather than producing
an apparently exact but incomplete copy.

These operations need the corresponding Kafka ACLs: `Describe` and `DescribeConfigs` for inspection,
`Create` for copying/creation, `AlterConfigs` for config changes, and `Alter` for partition increases
and replica reassignment. A user can still browse records with fewer permissions, and a denied admin
operation remains an ordinary 403 `BROKER_NOT_AUTHORIZED`.

### Message bodies

`ObjectMessage` bodies are **deliberately not deserialized** — only the headers and properties are
shown. Deserializing an arbitrary payload merely to display it is a remote-code-execution risk, and this
tool has no authentication in front of it. Text, bytes and map messages render normally.

**Sending as text or as bytes.** On the JMS providers the send form offers **Text** and **Bytes**, and the
difference is not cosmetic. A broker converting JMS to AMQP 1.0 turns a `TextMessage` into an
`amqp-value(String)` body and a `BytesMessage` into a `Data` (binary) body. A Python 2 Qpid client maps the
first to `unicode` and the second to `str` — and a reader that requires `str` rejects the first outright.
If a downstream consumer dies with

```
TypeError: Content must be str, found <type 'unicode'>
```

that is this, and sending the same payload as **Bytes** is the fix. Bytes sends the UTF-8 encoding of what
you typed, so it is "your text as bytes" rather than an arbitrary-binary channel. Two caveats: the mapping
above is ActiveMQ Classic's default AMQP transformer, so a connector configured `?transformer=native` or
`raw` may differ; and **IBM MQ is not an AMQP story at all** — there the body type alone changes nothing a
native reader can see, for the reason the next section gives.

### The MQRFH2 header on IBM MQ

If a non-JMS reader of an IBM MQ queue fails on a message this tool sent — a Python `xml.dom.minidom`
raising

```
ExpatError: not well-formed (invalid token): line 1, column 0
```

on a body that looks perfectly well formed in the browse view — dump the message and you will find
something like this in front of it:

```
....RFH .....<mcd><Msd>jms_text</Msd></mcd>
<jms><Dst>queue:///DEV.QUEUE.1</Dst><Tms>1786349326018</Tms><Dlv>2</Dlv></jms>
<?xml version="1.0" encoding="UTF-8"?><GetFlightRequest>...
```

That is an **MQRFH2 header**. IBM MQ classes for JMS default a destination's `TARGCLIENT` to `JMS`, which
prefixes every message with an MQRFH2 carrying the JMS metadata in its `mcd`, `jms` and `usr` folders. A
JMS reader consumes that header and never sees it. An application doing a native `MQGET` does not, and
receives it as the first bytes of its payload.

On the send form, IBM MQ therefore offers **JMS (RFH2)** — the default, and what every send did before
this option existed — and **MQ (no header)**, which puts the body and nothing else.

**Choosing Bytes does not fix this, and trying it first is the natural mistake.** It only changes
`<Msd>jms_text</Msd>` to `<Msd>jms_bytes</Msd>` inside a header that is still there. Body type and header
are independent choices that compose into different MQMD formats:

| Body type | Header | MQMD `Format` | What a native `MQGET` reader receives |
|---|---|---|---|
| Text | JMS | `MQHRF2` | Header, then body — the failure above |
| Bytes | JMS | `MQHRF2` | Header, then body — still the failure above |
| Text | MQ | `MQSTR` | Body only, in the destination CCSID (1208). Convertible if the getter asks for `MQGMO_CONVERT` |
| **Bytes** | **MQ** | `MQFMT_NONE` | Body only, **byte-exact** — conversion never applies to an unnamed format |

What survives without the header: the message id the 201 returns, persistence, priority, expiry and
correlation id. They live in the MQMD, not in the MQRFH2. What does not: `JMSType`, and **custom
properties** — they travel in the header's `usr` folder, so a send that asks for the MQ header *and*
carries properties is **refused with a 400 rather than quietly dropping them**. Remove the rows, or send
with the JMS header.

The choice is per send rather than per connection profile, because one queue manager routinely serves
both JMS and native readers on different queues. One honest limit either way: this tool never sets a
reply-to queue, so a request/reply consumer reading `MQMD.ReplyToQ` finds it blank with both settings.

---

## Development

Run `make help` for a categorized list of every build, test, development and Windows packaging
command. The Makefile keeps the common parameters named (`TEST`, `PORT`, `FAT_JAR`, `WINDOWS_ARGS`)
and prints examples directly in the help output. Common entry points are:

```bash
make help
make package
make test-backend
make test-one TEST=KafkaTopicAdminOperationsTest
make dev-backend
make windows-mac WINDOWS_ARGS="--build"
```

```bash
# Terminal 1 — backend on :48080 (does not build the frontend)
mvn spring-boot:run

# Terminal 2 — Vite dev server on :5173, proxying /api to :48080
cd frontend && npm run dev
```

Local Node should be **24.x**. React Router 8 declares `engines.node >= 22.22.0`; npm only warns, so an
older Node will probably work, but it is not what the build uses.

`mvn package -Pskip-frontend` skips the frontend build entirely for fast backend-only iteration.

### Versioning and releases

**There are no `-SNAPSHOT` versions here.** `main` always holds a real version, so a JAR built from any
commit is named for the release it corresponds to — `mq-mebaysanization-1.0.3.jar`, never
`…-1.0.3-SNAPSHOT.jar`. That is the entire reason for the scheme.

Releases carry **no JAR asset** — only a tag and generated notes — because the JAR bundles the IBM MQ
client. Build your own with `mvn clean package`, and read [Third-party notices](#third-party-notices)
before passing it on.

Every push to `main` that touches something other than documentation cuts a release of **whatever the
pom currently says**, in one commit:

```
pom 1.0.3  ->  tag v1.0.3 on the pushed commit itself (its pom already says 1.0.3)
           ->  commit "chore(release): prepare 1.0.4"  (what main is left on)
```

The tag therefore points at the exact tree that was built, tested and put through the portability gate,
rather than at a commit the workflow synthesised afterwards. The bump afterwards is always +1 patch, so
**to release a minor or a major, edit `pom.xml` to `1.1.0` (or `2.0.0`) and push** — whatever the pom
says is what ships.

`.github/workflows/release.yml` refuses to run if the pom carries a `-SNAPSHOT`, if the version is not a
plain `x.y.z`, or if its tag already exists. Each failure names the fix.

---

## Testing

```bash
mvn test
```

Runs with **no Docker, no brokers running, and no network** — the frontend build is bound to
`prepare-package`, which comes after `test`, so a plain `mvn test` never touches Node.

- **ActiveMQ Classic and Artemis** are covered by real end-to-end integration tests against embedded
  in-process brokers, including send, browse, depth, delete, purge and error translation.
- **IBM MQ** is mocks-only in v1 (see the checklist below). Its connection factory is verified by reading
  every property back off the built factory, which catches a wrong constant name at build time — the
  failure mode that matters most given there is no queue manager to test against.
- **Kafka** is mocks-only for the same reason, using Kafka's own `MockProducer` and `MockConsumer` (both
  ship inside `kafka-clients`) plus a Mockito `Admin`. Send, browse, browse-one, depth, purge, delete-one,
  creation, inspection, copy, config alteration, partition increases, replica reassignment and error
  translation are all covered, including that a browse **never calls commit**, that purge reports the
  real low-watermark delta rather than the offset it asked for, and that an accepted replica move is
  reported as in progress rather than completed without verification. `KafkaClientConfigTest` reads
  every setting back off the built configuration, the same technique as the IBM MQ test and for the
  same reason: Kafka *silently ignores* a config key it does not recognise, so a typo'd constant
  leaves the default in place and no mock would notice.

  `spring-kafka-test`'s `EmbeddedKafkaKraftBroker` was considered and rejected. It declares ZooKeeper
  3.8.6 at compile scope, which depends on `netty-transport-native-epoll` **with a platform classifier**
  — and Gate 2a below scans the whole dependency tree regardless of scope, so it would fail. It also
  drags Scala, `kafka-streams` → `rocksdbjni`, log4j-core and JUnit 4 onto the test classpath for one
  test. See the Kafka checklist below for what is covered manually instead.
- `ImportGuardTest` fails the build on four mistakes that otherwise compile cleanly: importing any class
  whose simple name exists twice on this classpath (`ActiveMQConnectionFactory`, `ActiveMQConnection`,
  `ActiveMQDestination`, `ActiveMQQueue`, `ActiveMQTopic` — Classic against Artemis — and
  `MQQueueManager`, `com.ibm.mq` against the compat layer inside the Jakarta client); importing
  `react-router-dom` (removed in React Router 8); letting `org.apache.kafka` leak outside the `kafka`
  package or `jakarta.jms` leak into it; and letting `com.ibm.mq.headers` (PCF) escape
  `jms/provider`, where the one lister that speaks it lives.

### Portability gate

```bash
./scripts/verify-portability.sh
```

Proves the two things the "runs anywhere with a JRE" promise depends on: that `jakarta.jms-api` resolves
to 3.1.0 and never 2.0.3 (which would mean the wrong, `javax`-namespace Artemis artifact had crept in),
and that **no jar bundled in the fat JAR needs a native binary from the host**.

#### The Kafka compression codecs

`kafka-clients` pulls in `zstd-jni`, `snappy-java` and `lz4-java` at runtime scope, non-optional, and
between them they carry **48 native files**. Gate 2b used to ban native binaries outright, which is a
stricter rule than the promise needs, so it now checks the promise itself.

These three are kept, for a reason: they ship a native for **every** platform — Linux, macOS, Windows,
FreeBSD, on x86_64 and aarch64 — and extract the right one to a temp directory at load time. Nothing has
to be installed on the machine running the JAR. That is materially different from the artifacts this
gate was written to catch: `activemq-artemis-native` (Linux only) and Netty's epoll/kqueue transports
(linux-x86_64 / osx-x86_64 only), both excluded in `pom.xml` precisely because they are single-platform.

So Gate 2b allowlists those three **by name** and then positively verifies that each one really does
cover Linux, macOS and Windows. A single-platform library slipping onto the allowlist would break the
promise silently, and that check is the entire point of the exception. (It earns its keep: `lz4-java`
names its Windows library `win32/amd64/liblz4-java.so` — a DLL with a `.so` extension — so the check
matches on the path, not the file extension.)

Excluding them was the alternative, and was rejected: the app would then throw `NoClassDefFoundError`
on any topic whose batches use snappy, zstd or lz4, which is the norm in production Kafka. Only gzip
(JDK-native) and uncompressed would work. The cost of keeping them is about **9.5 MB** of JAR.

### A local broker for manual testing

```bash
mvn -q dependency:build-classpath -Dmdep.outputFile=target/test-cp.txt -Dmdep.includeScope=test
java -cp "target/classes:target/test-classes:$(cat target/test-cp.txt)" \
     com.baysansoft.mqmanager.support.LocalBrokerLauncher
```

Starts a throwaway in-memory ActiveMQ Classic broker on `tcp://127.0.0.1:61616`.

### IBM MQ manual-test checklist

There is no automated IBM MQ integration test in v1, so this is the checklist. Run a developer queue
manager:

```bash
docker run -d -e LICENSE=accept -e MQ_QMGR_NAME=QM1 -e MQ_APP_PASSWORD=passw0rd \
  -p 1414:1414 icr.io/ibm-messaging/mq:latest
```

Create a connection with host `localhost`, port `1414`, queue manager `QM1`, channel `DEV.APP.SVRCONN`,
user `app`, password `passw0rd`, and use queue `DEV.QUEUE.1`.

1. Test connection succeeds, and `DISPLAY CONN(*) APPLTAG` on the queue manager shows **`MQ mebaysanization`**.
2. Browsing an empty queue returns zero messages and no error.
3. Put 500 messages; the browse shows bodies, IDs and timestamps, and the depth matches
   `DISPLAY QLOCAL(DEV.QUEUE.1) CURDEPTH`.
4. **Delete message #400 by its ID — this must succeed.** It proves the selector reaches past any
   window. `CURDEPTH` drops to 499.
5. Delete that same ID again → `{"deleted": false}` with HTTP 200.
6. **Most important:** `messageId=ID:000000000000000000000000000000000000000000000000` is rejected with
   `MESSAGE_ID_INVALID` and **`CURDEPTH` is unchanged**.
7. Purge 50,000 non-persistent messages on a queue with `DEFREADA(YES)`; the reported count must equal
   the `CURDEPTH` delta exactly. This proves read-ahead is being disabled — without it IBM MQ discards
   buffered messages on consumer close and the count silently under-reports.
8. **The MQRFH2 header, which is the only proof this option has** — nothing in the automated suite can
   reach it. Dump the queue with `amqsbcg DEV.QUEUE.1 QM1` after each send:
   - **MQ (no header) + Text** → `Format : 'MQSTR   '`, the data begins at the first byte of the body
     with **no `RFH` eyecatcher and no `<mcd>`/`<jms>` folders**, `MsgId` matches the id the 201
     returned, and `Persistence` is still 1.
   - **MQ (no header) + Bytes** → `Format` is all blanks (`MQFMT_NONE`) and the bytes are exactly the
     UTF-8 of what was typed.
   - **JMS (RFH2)** → `Format : 'MQHRF2  '` and the `<mcd>`/`<jms>` folders are back. This is the
     default, so it is also the regression check that nothing existing changed.
   - Adding a custom property alongside **MQ** → **400**, and `CURDEPTH` is unchanged. Refused, not
     dropped: there is no `usr` folder to carry it.
   - Browse the MQ-put message back in the tool → the body is intact and the Properties panel is empty.
9. Wrong password → `BROKER_AUTH_FAILED` (2035). Wrong port → 2538. Wrong channel → 2540. Wrong queue
   manager → 2058. Nonexistent queue → `QUEUE_NOT_FOUND` (2085).
10. Revoke `+browse` only → MQRC 2035, which `JmsErrorTranslator` maps to `BROKER_AUTH_FAILED` (401).
   Note that IBM MQ reports "wrong password" and "authenticated but not permitted" with the *same*
   reason code, so this tool cannot tell them apart the way it can on Kafka, where they are 401 and 403
   respectively. If that distinction matters to you, the queue manager's own AMQERR logs have it.
11. **Browse… lists the queue manager's objects.** `DEV.QUEUE.1` is there, `SYSTEM.*` objects appear
    only with **Show internal** on, and a prefix of `DEV.` narrows it. This is the one code path in the
    project that cannot be integration-tested — PCF needs a real queue manager — so it is the step
    worth doing by hand.
12. `echo "STOP CMDSERV" | runmqsc QM1`, then Browse… again → an amber panel reading
    `DESTINATION_LIST_TIMED_OUT`, **HTTP 200 rather than an error**, and typing `DEV.QUEUE.1` still
    works. `START CMDSERV` restores it.

### Kafka manual-test checklist

Kafka has no automated integration test in v1 either, so this is its checklist. Run a throwaway broker:

```bash
docker run -d --name kafka -p 9092:9092 apache/kafka:3.9.1
```

Create a connection with bootstrap servers `localhost:9092`, no username, and use topic
`mq-mebaysanization-demo` (create it first with `kafka-topics.sh --create --partitions 3` unless the broker
auto-creates).

1. Test connection succeeds and reports how many topics are visible.
2. Send a message with a key and two headers. The returned id is `mq-mebaysanization-demo-<partition>-<offset>`.
3. Browse: the body is intact, both headers appear under **Properties**, and `KafkaKey`,
   `KafkaPartition`, `KafkaOffset` and `KafkaTimestampType=CreateTime` appear under **Headers**.
4. **Browse twice, then run `kafka-consumer-groups.sh --bootstrap-server localhost:9092 --list`. It must
   be empty.** This is the whole "browsing is non-destructive" claim, and it is the one thing to check if
   you check nothing else.
5. Depth equals `kafka-run-class.sh kafka.tools.GetOffsetShell --time -1` minus `--time -2`, summed over
   partitions. Send 1,000 more and it goes up by exactly 1,000 — rendered with **no `+`**.
6. **The per-row Delete button is absent.** Call it directly anyway:
   `curl -i -X DELETE 'localhost:48080/api/connections/1/queue/messages?queueName=mq-mebaysanization-demo&messageId=mq-mebaysanization-demo-0-1'`
   → **501** with `"code":"OPERATION_NOT_SUPPORTED"`, and the depth is unchanged.
7. Purge. The reported count equals the previous depth exactly, depth then reads 0, and
   `kafka-console-consumer.sh --from-beginning` returns nothing.
8. Purge a topic created with `--config cleanup.policy=compact` → **409**, naming compaction, topic
   untouched.
9. A topic name that does not exist, on a broker with `auto.create.topics.enable=false` → **404
   `QUEUE_NOT_FOUND`**, and the message names the setting.
10. Restart the broker with a `SASL_PLAINTEXT` listener. Correct credentials → success. Wrong password →
    **401 `BROKER_AUTH_FAILED`**. Correct password but no `Describe` on the topic → **403
    `BROKER_NOT_AUTHORIZED`**. These are three different fixes, so they must not collapse into one code.
11. **Point it at a black-holed address (`10.255.255.1:9092`). It must fail in roughly 5–10 seconds, not
    60.** This is the only check that proves the timeouts are actually wired; without them
    `max.block.ms` alone would hold the request for a minute.
12. Send to a topic whose records are snappy- or zstd-compressed and browse them back. This exercises the
    bundled native codecs on your platform — see the portability note above.
13. **Browse… lists every topic**, all of them badged `TOPIC`. `__consumer_offsets` appears only with
    **Show internal** on, and it is flagged because the broker says it is internal, not because of its
    name. Open one from the list, then reload the page: it is in the remembered row underneath the name
    box.
14. Open **Properties**. Partition count, replication factor, broker racks, effective values and config
    sources match `kafka-topics.sh --describe` plus `kafka-configs.sh --describe`. A topic override is
    labelled differently from an inherited broker default.
15. Change `retention.ms`, refresh, then **Reset to default**. The override disappears from
    `kafka-configs.sh` and the effective value is read back from the inherited source rather than left
    as the old override.
16. Increase a topic from 3 to 4 partitions. Refreshing reports 4, and a second request for 4 or fewer
    fails with `INVALID_PARTITION_COUNT`; Kafka partition counts cannot be reduced.
17. **Copy topic** into a new name. It has the same partition count, uniform replication factor and
    explicit topic overrides, but not broker placement. Inherited cluster defaults are not shown as
    explicit overrides on the copy.
18. On a multi-broker cluster, submit an explicit replica assignment for one partition. The response is
    `IN_PROGRESS` while Kafka is copying, and the Properties view stops polling only after
    `listPartitionReassignments` reports no target.

### A manual check worth doing for the Apache brokers too

The embedded test brokers run with security disabled, so they cannot catch a credentials-plumbing bug.
Do one manual pass against an ActiveMQ or Artemis broker with authentication **on**.

The test brokers also have **no AMQP connector** — `activemq-amqp` is not a dependency, so the suite can
prove a bytes send really is a `BytesMessage` carrying the exact UTF-8 bytes, but not what the AMQP
conversion then does with it. If you rely on the Bytes option for an AMQP 1.0 reader, send one message
that way against the real broker and confirm the reader accepts it.

---

## The Logs page

`/logs` shows this process's own recent log lines — a live view for watching an operation as it
happens, with a severity filter, a text search over the message and logger, a time range, a sortable
timestamp column, and expandable stack traces.

**The time range is in local time**, entered as two `datetime-local` fields with quick presets, and sent
to the server as absolute ISO-8601 instants. It has to be: a wall-clock string carries no zone, and the
server's zone is not necessarily the reader's, so guessing would shift the window by hours. Both bounds
are inclusive, and the upper one includes the whole second it names. Setting an end time disables
**Live** — no new line can enter a range that has already closed, so polling would only redraw an
identical list while implying otherwise.

**A limit always returns the most recent matching lines.** Sorting oldest-first changes the order they
are shown in, not which ones you get. The alternative — "the first N ascending" — would return the
*oldest* N of a 2000-line buffer, showing startup output and hiding everything that just happened, which
is the opposite of what a tail is for. It also keeps the scan cheap: the buffer is walked newest-first
and stops at the limit either way. When the limit did cut a page short with older lines still inside the
range, the footer says so (`windowTruncated` in the response) — without that, an oldest-first page
starting at 10:03:11 would read as "nothing happened before then".

It reads an **in-memory ring buffer**, not a file. The application logs to stdout, and where that ends
up depends entirely on how it was launched, so a bounded buffer gives the page something to read
without the application having to own a log file, rotate it, or serve paths off disk. The buffer is
attached to logback's root logger programmatically rather than through a `logback-spring.xml`, which
would otherwise replace Boot's whole logging setup for one feature.

The consequences are deliberate, and are stated on the page itself:

- It is **not an audit trail**. The buffer is bounded, and it is gone on restart. Anything permanent
  should be collected from stdout.
- Startup **is** captured, including Flyway's migration output. The appender is attached from a
  `SpringApplication` listener rather than a bean, so it is in place before any bean exists; the
  oldest line in the buffer is the same one that starts the stdout log. Only the ASCII banner is
  absent, and that is printed directly to stdout rather than logged.
- When the buffer has evicted anything, the page says how many lines were dropped rather than implying
  the history is complete.

| Setting | Default | Purpose |
|---|---|---|
| `mqmanager.logs.capacity` | `2000` | Lines kept. Well under a megabyte of heap at the default |
| `mqmanager.logs.max-message-chars` | `4000` | One runaway line cannot dominate the buffer |
| `mqmanager.logs.max-stack-trace-chars` | `8000` | **Set to `0`** to keep stack traces out of the buffer entirely |

**This is an unauthenticated page, like every other one in this build.** The application never logs a
credential — passwords are encrypted at rest, Kafka masks the JAAS config, and broker URLs are
sanitised before they reach a message — but log lines do carry hostnames and queue and topic names,
and **message bodies are one log level away**. `MQMANAGER_LOG_PAYLOADS` ships enabled, so raising
`logging.level.com.baysansoft.mqmanager` to `DEBUG` puts every message body you send into the buffer
and onto this page. At the shipped `INFO` level they are not written; if that is the guarantee you
want rather than a level you have to remember, set `MQMANAGER_LOG_PAYLOADS=false`.

Note that stack traces appear here deliberately, which is the opposite of the rule for API error
responses: on a monitoring page the stack trace is the point. `max-stack-trace-chars: 0` turns that
off.

---

## API

Queue names are always **query parameters**, never path segments — `DEV.QUEUE.1` is an ordinary MQ queue
name and a dotted path segment would be treated as a static file request.

| Method | Path |
|---|---|
| `GET` | `/api/connections` |
| `POST` | `/api/connections` |
| `GET` | `/api/connections/{id}` |
| `PUT` | `/api/connections/{id}` |
| `DELETE` | `/api/connections/{id}` |
| `POST` | `/api/connections/{id}/test` |
| `POST` | `/api/connections/test` *(unsaved draft)* |
| `GET` | `/api/connections/{id}/queue/messages?queueName=&limit=` |
| `GET` | `/api/connections/{id}/queue/messages/one?queueName=&messageId=` |
| `POST` | `/api/connections/{id}/queue/messages?queueName=` |
| `DELETE` | `/api/connections/{id}/queue/messages?queueName=&messageId=` |
| `DELETE` | `/api/connections/{id}/queue/purge?queueName=` |
| `GET` | `/api/connections/{id}/queue/depth?queueName=` |
| `GET` | `/api/connections/{id}/destinations?kind=&prefix=&limit=` |
| `POST` | `/api/connections/{id}/destinations` *(Kafka topic creation)* |
| `GET` | `/api/connections/{id}/topics/properties?topicName=` |
| `POST` | `/api/connections/{id}/topics/copy` |
| `PUT` | `/api/connections/{id}/topics/configs?topicName=` |
| `POST` | `/api/connections/{id}/topics/partitions?topicName=` |
| `PUT` | `/api/connections/{id}/topics/reassignments?topicName=` |
| `GET` | `/api/connections/{id}/saved-destinations` |
| `POST` | `/api/connections/{id}/saved-destinations` *(records an open; upsert by name)* |
| `PUT` | `/api/connections/{id}/saved-destinations/pin` |
| `DELETE` | `/api/connections/{id}/saved-destinations?name=` |
| `GET` | `/api/logs?level=&q=&from=&to=&sort=&limit=` |
| `DELETE` | `/api/logs` *(empties the in-memory buffer; stdout is untouched)* |

On `/api/logs`, `from` and `to` are **absolute ISO-8601 instants** (`2026-08-09T14:03:11Z` or
`2026-08-09T15:03:11+01:00`), both inclusive; anything else is a 400 naming the format. `sort` is
`NEWEST_FIRST` (default) or `OLDEST_FIRST` and changes only the order — see
[The Logs page](#the-logs-page).

`prefix` on `/destinations` is a **name prefix, not a substring**, on every provider: IBM MQ pushes it
down to the queue manager as `prefix*` and the others apply it after the fact. Substring search is a
client-side thing the picker does over the page it already has, and it says so.

`POST /destinations` takes `{"name","partitions","replicationFactor","configs"}` for explicit Kafka
creation. `POST /topics/copy` takes `{"sourceTopic","name"}`; only explicit source-topic overrides are
copied. `PUT /topics/configs` takes
`{"changes":[{"name":"retention.ms","value":"604800000","operation":"SET"}, {"name":"cleanup.policy","operation":"DELETE"}]}`.
`DELETE` resets the named override to the inherited/default value. `POST /topics/partitions` takes
`{"totalPartitionCount":N}`, and `PUT /topics/reassignments` takes complete ordered target broker-ID
lists in `{"assignments":[{"partition":0,"replicaBrokerIds":[1,2,3]}]}`. A reassignment response uses
202 while its status is `IN_PROGRESS` and 200 only when the immediate verification reports
`COMPLETED`.

On `PUT`, omitting `password` keeps the stored one and sending `""` clears it — the current value is
never sent to the client, so an unchanged edit form has nothing to resubmit.

`POST .../messages` takes `{"payload", "properties", "key", "messageType", "targetClient"}`. `key` is
**Kafka only** — it selects the partition — and the JMS providers reject a non-null one rather than
dropping it silently. `messageType` is the mirror image: **JMS only**, `TEXT` (the default when omitted)
or `BYTES`, and Kafka rejects any value because its record values are bytes already. `targetClient` is
**IBM MQ only**: `JMS` (the default when omitted) or `MQ`, deciding whether an MQRFH2 header is written
ahead of the body, and the other three reject any value. All three are case-insensitive; an unknown one
is a 400 that names the values that would have worked. `"targetClient":"MQ"` together with a non-empty
`properties` map is a 400 as well — the header it suppresses is the only thing that could have carried
them, so they are refused rather than dropped.

Errors always come back as `{"status", "error", "message"}`, plus a stable machine-readable `code`
(`BROKER_AUTH_FAILED`, `QUEUE_NOT_FOUND`, `MESSAGE_UNREACHABLE`, …). Stack traces are never returned.

`GET /destinations` has one more state to report, and it does so **inside a 200 body** rather than as an
error: a broker that cannot be reached is an error, but a broker that answered and declined is not.
These are `reason` values on a successful response, not `ApiError` codes, and they appear only when
`availability` is not `COMPLETE`:

| `reason` | Meaning |
|---|---|
| `DESTINATION_LIST_NOT_PERMITTED` | Connected, but this user may not ask. Kafka Describe ACL, Artemis management permission, IBM MQ `+dsp` |
| `DESTINATION_LIST_NOT_AVAILABLE` | The mechanism is not there — no `SYSTEM.ADMIN.COMMAND.QUEUE`, no management address, or a command the queue manager refused |
| `DESTINATION_LIST_TIMED_OUT` | No answer in the budget. On IBM MQ this almost always means the command server is stopped |
| `DESTINATION_LIST_CAPPED` | Our own `limit` cut the list. `truncated` is true; narrow it with `prefix` |
| `DESTINATION_LIST_INDISTINGUISHABLE` | ActiveMQ Classic only: no advisories arrived, which looks the same as a broker with no destinations |

Kafka adds a few codes of its own, all in the same shape:

| Code | Status | Meaning |
|---|---|---|
| `OPERATION_NOT_SUPPORTED` | 501 | Deleting one record. The log is immutable — this can never work, so it is refused rather than attempted |
| `OPERATION_NOT_SUPPORTED` | 409 | Purging a compacted topic. The broker refuses `deleteRecords` on it |
| `PURGE_PARTIAL` | 409 | Some partitions truncated, others refused. The message says how many records went and how many partitions failed |
| `BROKER_NOT_AUTHORIZED` | 403 | Connected and authenticated, but the ACL for this operation is missing. Distinct from `BROKER_AUTH_FAILED` (401), which is a bad password |
| `QUEUE_NAME_INVALID` | 400 | Kafka rejected the topic name itself |
| `OPERATION_NOT_SUPPORTED` | 400 | Sending with a `messageType`. Every Kafka record value is bytes already, so there is nothing to choose — refused rather than quietly ignored |
| `OPERATION_NOT_SUPPORTED` | 400 | Sending with a `targetClient`. That chooses whether IBM MQ writes an MQRFH2 header ahead of the body; Kafka has no such header for either answer to be about |
| `TOPIC_CONFIG_INVALID` | 400 | Kafka rejected one or more config values |
| `TOPIC_CONFIG_UNKNOWN` / `TOPIC_CONFIG_READ_ONLY` / `TOPIC_CONFIG_NOT_OVERRIDDEN` | 400 | The requested config cannot be changed in that way |
| `INVALID_PARTITION_COUNT` | 400 | The total did not increase; Kafka partition counts cannot be reduced |
| `INVALID_REPLICA_ASSIGNMENT` | 400 | A partition or broker ID is invalid, duplicated or unchanged |
| `REASSIGNMENT_IN_PROGRESS` | 409 | Another replica move is active for at least one requested partition |
| `TOPIC_COPY_NOT_SUPPORTED` / `TOPIC_COPY_SENSITIVE_CONFIG` | 409 | The source cannot be copied faithfully; no target topic was created |
| `QUEUE_ALREADY_EXISTS` / `INVALID_REPLICATION_FACTOR` | 409 / 400 | Creation or copy targeted an existing topic, or requested more replicas than the cluster can place |
| `COMPRESSION_CODEC_UNAVAILABLE` | 502 | A compressed batch whose native codec could not load on this platform |

---

## License

This project is licensed under the **Apache License 2.0** — see [`LICENSE`](LICENSE). You may use,
modify and redistribute it, including commercially, provided you keep the licence and the
[`NOTICE`](NOTICE) file with it and state what you changed.

That covers *this project's own source*. It grants you nothing in the third-party libraries the build
pulls in, and in particular nothing in the IBM MQ client — see the next section, which is a separate
question with a separate answer.

*IBM* and *IBM MQ* are trademarks of International Business Machines Corporation. *Apache*,
*ActiveMQ*, *Artemis* and *Kafka* are trademarks of the Apache Software Foundation. This project is
not affiliated with, endorsed by, or sponsored by either.

---

## Third-party notices

[`NOTICE`](NOTICE) lists what the fat JAR bundles and under which licence. Both files are copied into
`META-INF/` at package time, so they travel with the JAR rather than depending on anyone remembering
to attach them. The frontend tree is entirely permissive (MIT, ISC, Apache-2.0, BSD-3-Clause). One
backend dependency is weak copyleft — Hibernate ORM, LGPL-2.1-or-later — and the `jakarta.*` APIs are
EPL-2.0 / GPL-2.0 **with the Classpath Exception**, which is what permits linking without copyleft
reaching your code.

**The IBM MQ client is the exception, and it is not open source.**
`com.ibm.mq:com.ibm.mq.jakarta.client` ships under the **IBM International Program License Agreement**,
Licence Information form
[`L-RZND-SLUBFC`](https://www14.software.ibm.com/cgi-bin/weblap/lap.pl?li_formnum=L-RZND-SLUBFC). Its
POM header reads `THIS PRODUCT CONTAINS RESTRICTED MATERIALS OF IBM`.

Declaring the Maven coordinate is ordinary and fine: IBM publishes the artifact to Maven Central so
applications can resolve it, and your build fetches it from IBM's own distribution channel. No IBM code
lives in this repository — `IbmMqConnectionFactoryBuilder` and `IbmMqDestinationLister` only call the
API.

**Redistributing the built JAR is a different act, and it is yours to decide.** There is no
`maven-shade-plugin` here, so `spring-boot-maven-plugin`'s `repackage` nests each dependency
byte-for-byte: `com.ibm.mq.jakarta.client`, the three BouncyCastle jars and `json` it drags in sit
unmodified under `BOOT-INF/lib/` — about **18.4 MiB of IBM restricted materials in every JAR you
build**. Handing that JAR to anyone outside your own organisation is redistribution under IBM's terms,
not under this project's Apache-2.0 licence. Read the LI form before you do. This is why releases here
carry no JAR asset and why `mvn clean package` is the documented way to get one.

---

## Not in this version

Login/authentication · TLS to brokers · a depth or message count in the destination listing (see
[Discovering destinations](#discovering-destinations) for why) · creating or deleting queue definitions ·
connection pooling · dead-letter queue browsing · message replay or editing (JMS messages are immutable
once enqueued; editing would have to be delete-then-resend) · a Docker image · multi-user access control
or an audit trail.

Kafka specifically: `SASL_SSL`, SCRAM, OAUTHBEARER and mTLS · consumer-group inspection, lag or offset
reset · choosing a partition explicitly when sending · reading from a given offset or from the tail
rather than the beginning · Schema Registry, Avro or Protobuf decoding · creating, configuring or
deleting topics.

## Assumptions

- One instance per data directory. H2 opens its file exclusively, so a second instance pointed at the
  same `./data` fails at startup with *"Database may be already in use"*. Point it elsewhere with
  `MQMANAGER_DATA_DIR`.
- Destinations can be listed from the broker, but not from *every* broker. An ActiveMQ Classic broker
  with advisories off, an Artemis broker that denies its management address, an IBM MQ queue manager
  with no command server, and a Kafka cluster that withholds Describe all answer "cannot tell you"
  rather than a list. **Typing a name always works**, on every provider, in every one of those cases.
- Remembered destinations live in the database next to the connection, not in the browser. They are
  bookmarks, not an audit trail — this build has no users to attribute anything to.
- A message is sent as text unless you choose bytes; see **Message bodies** for when that matters.
  Inbound bodies are rendered as text wherever the message type allows it. On IBM MQ a message also
  carries an MQRFH2 header unless you choose the MQ target client — see
  [The MQRFH2 header on IBM MQ](#the-mqrfh2-header-on-ibm-mq).
- A browse is a point-in-time snapshot, not a live view.

## Troubleshooting

**"Database may be already in use"** — another MQ mebaysanization is running against the same data directory.

**"The stored password cannot be decrypted"** — `encryption.key` was lost, replaced, or
`MQMANAGER_ENCRYPTION_KEY` changed. Edit the affected connection and re-enter the password.

**`npm ci` fails during the build** — `frontend/package-lock.json` must be committed and in step with
`package.json`.

**Build fails with `TypeTag :: UNKNOWN`** — an old `maven-compiler-plugin` on a JDK 25 toolchain. This
project pins 3.15.0 for exactly that reason; if you see it, something has overridden the pin.

**Artemis logs "KQueue is not available"** — expected and harmless. The platform-specific Netty
transports are excluded on purpose so the JAR stays portable; Artemis falls back to NIO.

**A Kafka topic reads as empty when you know it is not** — either every record has aged out of the
retention window, or the cluster does not create topics on demand and the name is wrong. Both look the
same from outside; `kafka-topics.sh --list` tells them apart.

**Browse… says it could not list, on ActiveMQ Classic** — the broker is running with
`advisorySupport=false`. That is the only way it publishes what it has, so nothing arrives and the tool
refuses to guess between "off" and "empty". Either turn advisories on, or type the name.

**Browse… says it is not permitted, on IBM MQ** — the queue manager needs its command server running
(`START CMDSERV` in `runmqsc`) and the connecting user needs `+dsp` on the queue manager plus put
authority on `SYSTEM.ADMIN.COMMAND.QUEUE`. A stopped command server shows up as a timeout rather than a
refusal, because nothing answers at all.

**Browse… times out on Artemis** — the broker's management address is disabled, renamed, or this user
cannot send to it. Point `mqmanager.destinations.management-address` at the right name if it was
renamed.

**The Logs page shows nothing for a time range** — the range is in **local** time, so check it against
the timestamps in the Time column rather than against UTC. Also remember that a limit returns the *most
recent* matches: if the footer says older lines inside the range were left out, narrow the range rather
than scrolling.

**Kafka reports `BROKER_UNREACHABLE` against a listener that works elsewhere** — most likely the
listener requires TLS. This build is plaintext only.
