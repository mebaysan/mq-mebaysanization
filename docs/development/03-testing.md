# Testing

> No test needs a broker, Docker or the network. This chapter explains how each provider is covered, and
> the portability gate that guards the "just a JRE" promise.

> **At a glance**
> - `mvn test` runs offline in seconds — the frontend build is bound to `prepare-package`, after `test`.
> - **ActiveMQ / Artemis**: real end-to-end tests against **embedded** in-process brokers.
> - **IBM MQ / Kafka**: **mocks only** (no embeddable broker) — correctness rests on reading back built
>   config key-by-key, plus the [manual checklists](04-manual-testing.md).
> - **`ImportGuardTest`** fails the build on four mistakes that otherwise compile.
> - **`verify-portability.sh`** proves the JAR needs nothing from the host. Run it after any dependency change.

## Running the tests

```bash
mvn test                                    # everything backend; no Docker, no brokers, no network
mvn -Pskip-frontend test -Dtest=KafkaBrowseTest
```

## The doctrine, per provider

| Provider | How it is tested | Extra assurance |
|---|---|---|
| **ActiveMQ Classic** | Real end-to-end tests against an embedded in-process broker (`support/EmbeddedActiveMqBroker`): send, browse, depth, delete, purge, error translation | A manual pass with **authentication on** (test brokers run with security off) |
| **Artemis** | Same, against `support/EmbeddedArtemisBroker` | Same |
| **IBM MQ** | **Mocks only.** The connection factory is verified by reading **every property back** off the built factory, which catches a wrong constant name at build time | [IBM MQ checklist](04-manual-testing.md#ibm-mq-checklist) |
| **Kafka** | **Mocks only**: Kafka's own `MockProducer` / `MockConsumer` plus a Mockito `Admin` | [Kafka checklist](04-manual-testing.md#kafka-checklist) |
| **Controllers** | `@WebMvcTest` | — |
| **Whole stack** | `support/MessagingTestFixture` assembles the *real* production stack with **no Spring context** | — |

`KafkaClientFactory` returns interfaces precisely so tests can substitute `MockConsumer` / `MockProducer`.

### What the Kafka tests pin down

Send, browse, browse-one, depth, purge, delete-one, creation, inspection, copy, config alteration, partition
increases, replica reassignment, topic deletion and error translation — including that:

- a browse **never calls commit**;
- purge reports the **real low-watermark delta**, not the offset it asked for;
- an accepted replica move is reported as **in progress**, not completed without verification;
- an accepted topic deletion is reported as **202 acceptance**, not completed cleanup.

`KafkaClientConfigTest` reads every setting back off the built configuration, the same technique as the IBM MQ
test and for the same reason: Kafka **silently ignores a config key it does not recognise**, so a typo'd
constant leaves the default in place and no mock would notice.

> **Why not `spring-kafka-test`'s `EmbeddedKafkaKraftBroker`.** It declares ZooKeeper 3.8.6 at compile scope,
> which depends on `netty-transport-native-epoll` **with a platform classifier** — and Gate 2a scans the whole
> dependency tree regardless of scope, so it would fail. It also drags in Scala, `kafka-streams` →
> `rocksdbjni`, log4j-core and JUnit 4 for one test. The Kafka manual checklist covers it instead.

### Why IBM MQ cannot be integration-tested

There is no embeddable queue manager; PCF in particular needs a real one. So the correctness of
`IbmMqConnectionFactoryBuilder` and `IbmMqDestinationLister` rests on asserting built connection properties
key-by-key, plus the manual checklist.

## ImportGuardTest

Fails the build on four mistakes that otherwise compile cleanly:

1. **Importing a class whose simple name exists twice on this classpath** — `ActiveMQConnectionFactory`,
   `ActiveMQConnection`, `ActiveMQDestination`, `ActiveMQQueue`, `ActiveMQTopic` (Classic vs Artemis) and
   `MQQueueManager` (`com.ibm.mq` vs the compat layer inside the Jakarta client).
2. **Importing `react-router-dom`** (removed in React Router 8).
3. **Letting `org.apache.kafka` leak outside the `kafka` package, or `jakarta.jms` leak into it.**
4. **Letting `com.ibm.mq.headers` (PCF) escape `jms/provider`**, where the one lister that speaks it lives.

Also: `MqManagerApplicationTests` validates the Flyway schema against Hibernate on every build, catching an
incorrectly generated migration.

## The portability gate

```bash
./scripts/verify-portability.sh
```

Proves the two things the "runs anywhere with a JRE" promise depends on:

| Gate | Checks |
|---|---|
| **1** | `jakarta.jms-api` resolves to **3.x**, never 2.x (which would mean the wrong, `javax`-namespace Artemis artifact crept in) |
| **2a** | No **platform-classifier** artifacts in the dependency tree (`linux`, `osx`, `windows`, `epoll`, `kqueue`, `aarch`, `artemis-native`, …) |
| **2b** | **No jar bundled in the fat JAR needs a native binary from the host** — with a by-name allowlist that is then *proved* multi-platform |

It resolves the JAR by glob (`target/mq-mebaysanization-*.jar`), builds one if missing, and fails if several
exist. CI runs it after `package`.

### The Kafka compression codecs

`kafka-clients` pulls in `zstd-jni`, `snappy-java` and `lz4-java` at runtime scope, non-optional; between them
they carry **48 native files**. Gate 2b used to ban native binaries outright — stricter than the promise
needs — so it now checks the promise itself.

These three are kept because they ship a native for **every** platform (Linux, macOS, Windows, FreeBSD; x86_64
and aarch64) and extract the right one to a temp directory at load time. Nothing has to be installed on the
host. That is materially different from what the gate was written to catch: `activemq-artemis-native` (Linux
only) and Netty's epoll/kqueue transports (linux-x86_64 / osx-x86_64 only), both excluded in `pom.xml`.

Gate 2b therefore allowlists those three **by name** and then **positively verifies** each really covers
Linux, macOS and Windows — a single-platform library slipping onto the allowlist would break the promise
silently, and that check is the entire point of the exception. (It earns its keep: `lz4-java` names its
Windows library `win32/amd64/liblz4-java.so` — a DLL with a `.so` extension — so the check matches on the
**path**, not the extension.)

> **Why keep them instead of excluding.** Excluding was rejected: the app would throw `NoClassDefFoundError`
> on any topic whose batches use snappy, zstd or lz4 — the norm in production Kafka — leaving only gzip
> (JDK-native) and uncompressed working. The cost of keeping them is about **9.5 MB** of JAR.

---

[← Development workflow](02-dev-workflow.md) · [Book index](../README.md) · [Next: Manual testing →](04-manual-testing.md)
