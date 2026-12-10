# 3. Using the app

> The four screens, and the day-to-day loop: find a destination → read its depth → browse → send →
> delete or purge.

> **At a glance**
> - Four screens: **Connections**, **Queue explorer**, **Logs**, **Manual** (an in-app copy of the basics).
> - **Browsing never consumes.** On Kafka it never commits an offset either.
> - A number is never shown as exact when it is a floor: **`5+` means "at least 5"**.
> - **⌘K / Ctrl-K** opens a command palette from anywhere.
> - A destination is always typed or picked by **name**; the open one lives in the URL (`?queue=`).

## The screens

![Queue explorer: depth, browsed messages and the send panel](../screenshots/queue-explorer.png)

| Screen | What it is for |
|---|---|
| **Connections** (`/connections`) | Saved brokers across all four providers. Passwords are encrypted on disk and the response type has no field to return one. |
| **Connection form** (`/connections/new`, `…/:id/edit`) | Pick the provider first; the form shows only that provider's fields. |
| **Queue explorer** (`/connections/:id/queue`) | Depth, browse, inspect, send, delete, purge — and, for Kafka, topic administration. |
| **Logs** (`/logs`) | A live tail of what the process is doing. See [The Logs page](06-logs-page.md). |
| **Manual** (`/manual`) | An in-app manual. Its per-provider tables are generated from the same constants the UI branches on, so they cannot drift. |

<table>
<tr>
<td width="50%" valign="top">

<img alt="Connections list showing ActiveMQ Classic, Artemis, IBM MQ and Kafka profiles" src="../screenshots/connections.png">

</td>
<td width="50%" valign="top">

<img alt="Connection form with the IBM MQ provider selected" src="../screenshots/connection-form.png">

</td>
</tr>
<tr>
<td width="50%" valign="top">

<img alt="Logs page with level filters and a live tail of broker operations" src="../screenshots/logs.png">

</td>
<td width="50%" valign="top">

<img alt="Built-in manual with contents and the provider differences table" src="../screenshots/manual.png">

</td>
</tr>
</table>

## The workflow

### 1. Find a queue or topic

**Browse…** next to the name box asks the broker what it has. It is read-only. Filter the loaded list as
you type, switch between queues and topics, and click a name to open it.

- Broker-owned names (`SYSTEM.*`, `__consumer_offsets`, …) are hidden behind **Show internal**.
- If the list was cut short, use **Name starts with**. That goes back to the broker for a narrower set —
  the only way past the cap.
- **An empty list and "the broker will not say" are different answers**, and are shown differently. When
  the tool says it could not list, that is broker policy, not a broken connection: **type the name
  instead** and everything else works normally.

How each broker is asked, and what can stop it: [Discovering destinations](../providers/01-differences.md#discovering-destinations).

> **Why there is no depth column in the list.** IBM MQ and Kafka could answer cheaply; the three JMS
> providers cannot — it would mean a browse-and-count *per queue*. A number that is exact on two
> providers and ruinous on another means different things depending on the broker, which this tool
> refuses to do. Open a destination to see its depth.

### 2. Remembered destinations

Every destination you open is remembered per connection and shown as a chip under the name box — **pinned
first, then most recent**. They are stored in the database beside the connection (not in the browser), so
they follow you to another machine, survive a broker that refuses to be listed, and are deleted with the
connection.

- The list is capped at `mqmanager.destinations.saved-per-connection` (default **50**). The oldest
  *unpinned* entries go first; pinned ones are never evicted, so the cap is soft.
- Removing a chip forgets the bookmark and changes nothing on the broker.

### 3. Read the depth

| Provider | Label | What the number counts |
|---|---|---|
| ActiveMQ Classic, Artemis, IBM MQ | Depth | Messages sitting on the queue. A browse-and-count capped at 10,000; may show **`N+`** |
| Kafka | **Retained** | Records still inside the retention window — **not** a backlog. Always exact, never `N+` |

An empty queue is always an exact `0`. Whenever a figure carries a caveat, it is printed under the
number — read it. Details: [Browsing is not always complete](../providers/01-differences.md#browsing-is-not-always-complete).

### 4. Read messages

Browsing is **non-destructive**: nothing is consumed, and on Kafka no consumer-group offset is committed
(the consumer has no `group.id`), so it cannot disturb the consumers that read the topic.

- The list always says *"showing the first N"*, never a total.
- Click a message ID to expand it. Long bodies are shortened in the list (`mqmanager.browse.preview-bytes`,
  4096) and fetched in full only on expand.
- The expanded view splits metadata in two: **Headers** (what the broker set — ids, timestamps, priority;
  on Kafka also partition, offset, key) and **Properties** (what the sender set — the same key/value pairs
  the send form writes).
- `ObjectMessage` bodies are never decoded; see [Message bodies](../providers/03-message-bodies.md#objectmessage).

### 5. Send a message

The send panel sits beside the list. Type a body, optionally add key/value rows, send. The response gives
you the broker-assigned ID — the same one the message shows in the list.

| Provider | Key/value rows are | Message key | Body type | Own header |
|---|---|---|---|---|
| ActiveMQ Classic / Artemis | Properties | — | Text or Bytes | — |
| IBM MQ | Properties | — | Text or Bytes | **MQRFH2: JMS or MQ** |
| Kafka | Record headers | **Yes** — chooses the partition | Bytes (no choice) | — |

- **Text vs Bytes** matters to AMQP 1.0 readers → [Message bodies](../providers/03-message-bodies.md#text-or-bytes).
- **IBM MQ header** matters to native `MQGET` readers → [The MQRFH2 header](../providers/03-message-bodies.md#the-mqrfh2-header-on-ibm-mq).
- **Kafka key**: records sharing a key land on the same partition and stay ordered relative to each other;
  blank spreads them across partitions.

**Send history and saved requests.** Each send is remembered per destination: an automatic **history** of
the last `mqmanager.requests.history-per-destination` (default **10**) sends, plus any request you save
under a **name** (up to 120 characters), which is never evicted. Either can be re-sent without retyping.

**Resend a browsed message.** Expand any message in the list and press **Resend message…** at the bottom.
The send panel opens with that message's full body, its properties (record headers on Kafka), its Kafka
key and — on the JMS brokers — Text or Bytes to match the original, all editable. Nothing is sent until you
press **Send message**. A note above the body names what the copy does *not* carry: header fields the
broker assigns to every send (`JMSMessageID`, `JMSTimestamp`, `KafkaOffset`, and broker-set properties such
as `JMSXDeliveryCount`, …) and JMS header fields the
form has no input for (`JMSCorrelationID`, `JMSType`, `JMSReplyTo`, a non-default priority, delivery mode
or expiry). The button stays disabled while a cut-off body is still loading, and for a message with no body
the form can reproduce (an `ObjectMessage`, a `StreamMessage`, a Kafka tombstone).

### 6. Delete one message

Where supported, each row has **Delete**. The answer is precise — read it:

| Result | Meaning |
|---|---|
| **Deleted** | Gone. |
| **Not on the queue** | Provably absent: already consumed, expired, or a wrong ID. |
| **An error** | It could not be singled out. **Not** the same as "already gone" — the message is probably still there. |

**Kafka cannot do this at all** — a partition is an append-only log. The button is not rendered. Full
rules per provider: [Deleting one message](../providers/01-differences.md#deleting-one-message).

### 7. Purge

**Purge** removes every message, asks for confirmation first, and cannot be undone. It is capped at
**50,000 messages or 30 seconds**, and the result always says why it stopped — a capped purge is never
reported as "now empty". Run it again to continue.

⚠️ On **Kafka**, purge is not a drain: it moves each partition's start offset to its end and needs the
`Delete` ACL. Records produced after the purge began survive. See
[Purging](../providers/01-differences.md#purging).

## Kafka topic administration

Kafka is the only provider with an administrative topic API in the UI:

- **New topic** creates one explicitly.
- **Properties** shows partitions, leaders, replicas, in-sync replicas, effective config and any active
  reassignment; config values can be edited, and **Reset to default** removes the override.
- **Copy topic** creates a new topic from a source.
- **Delete topic** requests irreversible deletion of the active topic and all retained records. The
  destructive confirmation is separate from **Purge**. The API returns `202 Accepted` because Kafka can
  continue to expose metadata briefly and retain segment files on disk while deletion finishes. After
  the request is accepted, the active topic clears from the page but remembered destinations and send
  history remain intact.

Details and required ACLs: [Administering Kafka topics](../providers/02-kafka.md#administering-topics).

## Command palette

`⌘K` / `Ctrl-K` (or the header button) opens a palette for jumping between screens and connections.

## State and the URL

The active destination is kept in the address bar (`?queue=`), so a link or a refresh keeps working. The
app uses **no browser storage**: anything worth keeping lives in the URL or in the server-side database.
`refetchOnWindowFocus` is off globally, because a focus refetch would fire real broker connections.

---

[← Connecting](02-connecting.md) · [Book index](../README.md) · [Next: Configuration →](04-configuration.md)
