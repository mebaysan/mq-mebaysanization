# 5. Security model

> What is protected, what is not, and how to deploy accordingly. To report a vulnerability, see
> [SECURITY.md](../../SECURITY.md).

> **At a glance**
> - ⚠️ **There is no authentication anywhere.** Anyone who can reach the port can use every configured broker.
> - Deploy on **localhost** or behind an **authenticating reverse proxy**.
> - Broker passwords: **AES-256-GCM** at rest, never returned by the API, never logged.
> - **Back up `data/encryption.key`.**
> - Broker connections are **plaintext** (no TLS).

## No authentication

There is no login. **Anyone who can reach the port can read, send, delete and purge messages, and delete
Kafka topics, on every broker you have configured, using the credentials you stored** — and read this
application's own recent log lines on the [Logs page](06-logs-page.md).

- Run it on localhost, or put it behind an authenticating reverse proxy.
- **Do not expose it to a network you do not control.** By default it binds to all interfaces; set
  `SERVER_ADDRESS=127.0.0.1` to listen on localhost only.

Several design decisions follow from this constraint:

| Decision | Reason |
|---|---|
| H2 console disabled, no `AUTO_SERVER` | They would be an unauthenticated SQL / TCP surface |
| No JMX | RMI is a deserialization attack surface, and it needs a second set of credentials |
| `ObjectMessage` is never deserialized | Deserializing an arbitrary payload to display it is a remote-code-execution risk |
| Error responses never include stack traces | Same reason; the Logs page is the deliberate exception |

Also by design: `POST /api/connections/test` opens a TCP connection to any host and port the caller
supplies, and distinguishes "refused" from "something answered". That makes it a port scanner for the
network the process sits on — inherent to a tool whose job is connecting to brokers you name.

## Encryption at rest

Broker passwords are encrypted with **AES-256-GCM** before being written to the database, with a fresh
random IV per value. The password field is **never returned by any endpoint** — the response type has no
field for one — and never appears in a log line.

> ⚠️ **That guarantee covers the password field and nothing else.** The *broker URL override* is stored and
> returned in the clear, because the edit form has to round-trip it. If you paste
> `tcp://user:secret@host:61616` into it, that password sits unencrypted in the database and comes back
> from `GET /api/connections`. Put credentials in the username and password fields. See
> [Connecting to a broker](02-connecting.md#broker-url-override).

### Back up the key

**Back up `data/encryption.key`.** Without it the stored passwords cannot be decrypted. If the key is lost
or rotated, the application still starts and still lists every connection; only the operations that need
a password fail, and the affected connections are flagged in the UI so you can re-enter them.

You can manage the key yourself: supply a base64-encoded 32-byte value in `MQMANAGER_ENCRYPTION_KEY`.

⚠️ The key sits next to the database it protects. `encryption.key` is created `0600`, but anyone who can
read the data directory can decrypt every stored password. Supply the key out-of-band if that matters.

On **Windows** the key file falls back to `File.setReadable`/`setWritable`, which is weaker than POSIX
`0600`; real protection there comes from the directory's inherited ACLs. A warning is logged if even that
fails.

## Plaintext to the broker

TLS to brokers is not supported; passwords cross the wire unencrypted, and Kafka uses `SASL_PLAINTEXT`.
See [Connecting to a broker](02-connecting.md#security-on-the-wire).

## What gets logged

The application never logs a credential: passwords are encrypted at rest, Kafka's JAAS config is masked,
and broker URLs are sanitised before they reach a message. But log lines do carry **hostnames and queue
and topic names**, and **message bodies are one log level away** — see
[`MQMANAGER_LOG_PAYLOADS`](04-configuration.md#environment-variables).

## Reporting and scope

[SECURITY.md](../../SECURITY.md) lists the properties that are *known and accepted by design* (everything
above) and what is genuinely in scope — for example a credential reaching a log line, path traversal in
the static handler, or any route to deserializing message content.

---

[← Configuration](04-configuration.md) · [Book index](../README.md) · [Next: The Logs page →](06-logs-page.md)
