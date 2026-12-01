# 7. Troubleshooting

> Symptom → cause → fix. For API error codes, see [Error codes](../reference/02-error-codes.md).

> **At a glance** — the five most common ones:
> - *"Database may be already in use"* → a second instance shares the data directory.
> - *"The stored password cannot be decrypted"* → the encryption key changed; re-enter the password.
> - **Browse… says it could not list** → broker policy, not a fault; **type the name**.
> - Kafka `BROKER_UNREACHABLE` → the listener probably requires TLS (unsupported).
> - Kafka topic "empty" but it is not → retention aged records out, or the name is wrong.

## Start-up

**"Database may be already in use"**

Another MQ mebaysanization is running against the same data directory. H2 opens its file exclusively.
Stop it, or point this one elsewhere with `MQMANAGER_DATA_DIR`.

**"The stored password cannot be decrypted"**

`encryption.key` was lost or replaced, or `MQMANAGER_ENCRYPTION_KEY` changed. Edit the affected
connection and re-enter the password. See [Security model](05-security.md#back-up-the-key).

## Building

**`npm ci` fails during the build**

`frontend/package-lock.json` must be committed and in step with `package.json`.

**Build fails with `TypeTag :: UNKNOWN`**

An old `maven-compiler-plugin` on a JDK 25 toolchain. The project pins 3.15.0 for exactly that reason; if
you see it, something has overridden the pin.

**Artemis logs "KQueue is not available"**

Expected and harmless. The platform-specific Netty transports are excluded on purpose so the JAR stays
portable; Artemis falls back to NIO.

## Browse… (discovering destinations)

A broker that will not answer is **not an error**; the panel shows a reason, and typing a name keeps
working. Background: [Discovering destinations](../providers/01-differences.md#discovering-destinations).

| Provider | Symptom | Cause and fix |
|---|---|---|
| ActiveMQ Classic | "could not list" | The broker runs with `advisorySupport=false`, the only way it publishes what it has. Nothing arrives and the tool refuses to guess between "off" and "empty". Turn advisories on, or type the name |
| IBM MQ | "not permitted" | The queue manager needs its **command server** running (`START CMDSERV` in `runmqsc`), and the user needs `+dsp` on the queue manager plus put authority on `SYSTEM.ADMIN.COMMAND.QUEUE` |
| IBM MQ | `DESTINATION_LIST_TIMED_OUT` | A stopped command server shows up as a **timeout**, not a refusal, because nothing answers at all |
| Artemis | times out | The management address is disabled, renamed, or this user cannot send to it. Set `mqmanager.destinations.management-address` if it was renamed |
| Kafka | not permitted | The cluster ACL withholds `Describe` |

## Kafka

**A topic reads as empty when you know it is not**

Either every record aged out of the **retention window**, or the cluster does not create topics on
demand and the name is wrong. Both look the same from outside; `kafka-topics.sh --list` tells them apart.

**`BROKER_UNREACHABLE` against a listener that works elsewhere**

Most likely the listener requires TLS. This build is plaintext only.

**`BROKER_AUTH_FAILED` (401) vs `BROKER_NOT_AUTHORIZED` (403)**

401 is a bad password; 403 is authenticated but missing an ACL (`Describe`, `Delete`, `Alter`…). They
are different fixes, so they are different codes.

## IBM MQ

| Reason code | Usual meaning |
|---|---|
| 2035 | Wrong password **or** authenticated-but-not-permitted — IBM MQ uses the same code for both; the queue manager's `AMQERR` logs tell them apart |
| 2538 | Wrong port / host unreachable |
| 2540 | Wrong channel |
| 2058 | Wrong queue manager name |
| 2085 | Unknown queue (IBM MQ never creates queues on demand) |

A downstream non-JMS reader failing on a message this tool sent (`ExpatError … line 1, column 0`) is
almost certainly the MQRFH2 header: [The MQRFH2 header](../providers/03-message-bodies.md#the-mqrfh2-header-on-ibm-mq).

## Messages

**A Python AMQP reader dies with `TypeError: Content must be str, found <type 'unicode'>`**

Send the payload as **Bytes** instead of Text: [Text or Bytes](../providers/03-message-bodies.md#text-or-bytes).

**Delete says `MESSAGE_UNREACHABLE`**

The message is still on the queue; the broker would not hand it to a selector (typically a deep
ActiveMQ Classic queue under memory pressure). See [Deleting one message](../providers/01-differences.md#deleting-one-message).

## Logs page

**Nothing shows for a time range**

The range is in **local** time — check it against the Time column, not UTC. And a limit returns the
*most recent* matches: if the footer says older lines inside the range were left out, narrow the range
rather than scrolling. See [The Logs page](06-logs-page.md#a-limit-returns-the-most-recent-lines).

---

[← The Logs page](06-logs-page.md) · [Book index](../README.md) · [Next: Windows package →](08-windows-package.md)
