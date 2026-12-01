# 1. Getting started

> From nothing to a running instance and a first successful connection.

> **At a glance**
> - Runtime needs: **Java 21+ JRE**. Nothing else — no Node, no database server, no native IBM MQ client.
> - Build needs: JDK 21+, Maven 3.9+, network access (Maven downloads its own Node).
> - Default address: **<http://localhost:48080>**.
> - ⚠️ There is **no authentication**. Read the [security model](05-security.md) before exposing the port.

## Requirements

| | Needs |
|---|---|
| **To run** | A Java 21 or newer JRE. |
| **To build** | JDK 21+, Maven 3.9+, and network access to Maven Central, `nodejs.org` and `registry.npmjs.org`. |

You do **not** need Node installed. Maven downloads its own Node (v24.19.0) into `frontend/node/`, and
nothing Node-related ends up in the JAR.

## Build and run

```bash
mvn clean package
java -jar target/mq-mebaysanization-*.jar
```

Open <http://localhost:48080>. The JAR carries its version in the filename
(`mq-mebaysanization-<version>.jar`), and the same version appears in the footer of the app.

There is a shortcut for each step if you prefer `make`:

```bash
make package   # tests, React build, executable JAR
make run       # run the newest JAR in target/
make help      # every target, grouped
```

> **Why there is no pre-built JAR to download.** The JAR bundles IBM's MQ client, which is not open
> source and cannot be redistributed by this project. You build your own. See [Licensing](../licensing.md).

## Your first connection

1. Open **Connections → New connection**.
2. Pick the **provider** first — the form then shows only the fields that provider uses.
3. Fill in the address and, if the broker needs them, credentials. See
   [Connecting to a broker](02-connecting.md) for what each field means.
4. Press **Test connection**. A failed test is still a successful HTTP call — the result tells you what
   went wrong (wrong password, unreachable, wrong channel…).
5. Save, then open the connection and type a queue or topic name — or press **Browse…** to list what the
   broker has.

The full walk-through is in [Using the app](03-using-the-app.md).

## Where things end up

By default the application writes to `./data` (change it with `MQMANAGER_DATA_DIR`):

```
data/mqmanager.mv.db   saved connections, remembered destinations and send history (H2 database)
data/encryption.key    the AES key protecting stored broker passwords
```

⚠️ **Back up `encryption.key`** — see [Security model](05-security.md#back-up-the-key).

Only one instance can use a data directory at a time; a second one fails at start-up with
*"Database may be already in use"*.

## Other ways to run it

| Need | How |
|---|---|
| A different port | `MQMANAGER_PORT=9000 java -jar …` — see [Configuration](04-configuration.md) |
| Windows machine without Java or admin rights | The [Windows package](08-windows-package.md) |
| Hack on the code | [Development workflow](../development/02-dev-workflow.md) |
| Try it without a real broker | [A local broker](../development/04-manual-testing.md#a-local-broker) |

---

[Book index](../README.md) · [Next: Connecting to a broker →](02-connecting.md)
