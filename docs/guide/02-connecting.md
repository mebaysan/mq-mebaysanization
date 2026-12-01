# 2. Connecting to a broker

> Which fields each provider takes, what the URL override is for, and what is (not) encrypted on the wire.

> **At a glance**
> - Three addressing styles — **host/port**, **broker URL override**, **bootstrap servers** — are mutually
>   exclusive. A field that does not apply to the provider is **rejected**, not ignored.
> - IBM MQ: **client mode over TCP only**. Kafka: **bootstrap servers**, no host/port.
> - **No TLS to brokers.** Kafka credentials travel as `SASL_PLAINTEXT`/`PLAIN`.
> - ⚠️ **Never put credentials in the broker URL override** — it is stored unencrypted.

## Fields per provider

| Field | ActiveMQ Classic | Artemis | IBM MQ | Kafka |
|---|---|---|---|---|
| Host / port | yes (default 61616) | yes (default 61616) | yes (default 1414) | **not supported** |
| Bootstrap servers | — | — | — | **required** (e.g. `broker1:9092,broker2:9092`) |
| Username / password | optional | optional | optional | optional (SASL/PLAIN) |
| Broker URL override | optional | optional | **not supported** | **not supported** |
| Queue manager | — | — | **required** | — |
| Channel | — | — | **required** (e.g. `DEV.APP.SVRCONN`) | — |

The form hides fields that do not apply, so the rejection only bites someone calling the API directly.

> **Why reject instead of ignore.** A saved row that carried both a host and a bootstrap list would
> leave no way to tell which was meant to be authoritative.

## Broker URL override

Used **verbatim** in place of `tcp://host:port`, with nothing appended. It exists to express a shape the
plain fields cannot, such as a failover URL:

```
failover://(tcp://a:61616,tcp://b:61616)?maxReconnectAttempts=1
```

> ⚠️ **Do not put credentials in it.** Unlike the password field, this one is **not encrypted** — the
> edit form has to round-trip it, so it is stored as typed and returned as typed by
> `GET /api/connections`, which no login stands in front of. A `user:password@` you paste here is masked
> in logs and error messages, but it is readable in the API response and in the H2 file. Use the
> username and password fields instead.

## IBM MQ

Connects in **client mode over TCP** only. Bindings mode is never used and is not exposed: it needs a
native MQ server installation and would break the "just a JRE" promise.

You must supply the **queue manager** and the **channel**. The application identifies itself to the
queue manager as `MQ mebaysanization`, so you can find its connections with
`DISPLAY CONN(*) APPLTAG`.

## Kafka

Kafka addresses a **cluster**, not one endpoint, so you enter a comma-separated list of seed brokers.
One is enough — Kafka discovers the rest from it — but listing several means a single broker being down
does not stop you connecting.

Kafka is also a different *model*, not just a different address: read
[Kafka is not a queue](../providers/02-kafka.md).

## Security on the wire

**TLS to brokers is not supported in this version.** Connections are plaintext TCP.

| Provider | What that means |
|---|---|
| ActiveMQ / Artemis / IBM MQ | Passwords travel unencrypted. |
| Kafka | With a username and password, the connection is **`SASL_PLAINTEXT` with `PLAIN`**: credentials cross the wire unencrypted, and the connection form says so. Leave both blank for an unauthenticated cluster, which selects plain `PLAINTEXT`. |

`SASL_SSL`, SCRAM, OAUTHBEARER and mTLS are out of scope. A Kafka listener that requires TLS shows up as
`BROKER_UNREACHABLE` — see [Troubleshooting](07-troubleshooting.md#kafka).

## Editing a saved connection

The current password is never sent to the client. On update, **omitting** `password` keeps the stored
one and sending an empty string clears it — so an unchanged edit form has nothing to resubmit.

If the encryption key was lost, the connection is flagged in the UI and you re-enter the password; see
[Security model](05-security.md#encryption-at-rest).

---

[← Getting started](01-getting-started.md) · [Book index](../README.md) · [Next: Using the app →](03-using-the-app.md)
