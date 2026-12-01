# Manual testing

> IBM MQ and Kafka have no automated integration test, so these checklists are the test. Run them after
> changing anything that touches those providers.

> **At a glance**
> - [A local broker](#a-local-broker) for driving the UI by hand (ActiveMQ Classic, in memory).
> - [IBM MQ checklist](#ibm-mq-checklist): 12 steps; the **MQRFH2 header** and **delete-by-ID** are the ones
>   nothing else can prove.
> - [Kafka checklist](#kafka-checklist): 18 steps; **"browse is non-destructive"** and **timeouts** are the
>   ones to do if you do nothing else.
> - [Apache brokers](#apache-brokers-with-authentication-on): one pass with auth **on**, and one AMQP check.

## A local broker

A throwaway in-memory ActiveMQ Classic broker on `tcp://127.0.0.1:61616`, with advisories on so **Browse…**
works:

```bash
mvn -q dependency:build-classpath -Dmdep.outputFile=target/test-cp.txt -Dmdep.includeScope=test
java -cp "target/classes:target/test-classes:$(cat target/test-cp.txt)" \
     com.baysansoft.mqmanager.support.LocalBrokerLauncher
```

or `make broker`.

## IBM MQ checklist

Run a developer queue manager:

```bash
docker run -d -e LICENSE=accept -e MQ_QMGR_NAME=QM1 -e MQ_APP_PASSWORD=passw0rd \
  -p 1414:1414 icr.io/ibm-messaging/mq:latest
```

Create a connection: host `localhost`, port `1414`, queue manager `QM1`, channel `DEV.APP.SVRCONN`, user
`app`, password `passw0rd`; use queue `DEV.QUEUE.1`.

1. **Test connection** succeeds, and `DISPLAY CONN(*) APPLTAG` on the queue manager shows
   **`MQ mebaysanization`**.
2. Browsing an empty queue returns zero messages and no error.
3. Put 500 messages; the browse shows bodies, IDs and timestamps, and the depth matches
   `DISPLAY QLOCAL(DEV.QUEUE.1) CURDEPTH`.
4. **Delete message #400 by its ID — this must succeed.** It proves the selector reaches past any window.
   `CURDEPTH` drops to 499.
5. Delete that same ID again → `{"deleted": false}` with HTTP 200.
6. **Most important:** `messageId=ID:000000000000000000000000000000000000000000000000` is rejected with
   `MESSAGE_ID_INVALID` and **`CURDEPTH` is unchanged**.
7. Purge 50,000 non-persistent messages on a queue with `DEFREADA(YES)`; the reported count must equal the
   `CURDEPTH` delta exactly. This proves read-ahead is being disabled — without it IBM MQ discards buffered
   messages on consumer close and the count silently under-reports.
8. **The MQRFH2 header — the only proof this option has**; nothing in the automated suite can reach it. Dump
   the queue with `amqsbcg DEV.QUEUE.1 QM1` after each send:
   - **MQ (no header) + Text** → `Format : 'MQSTR   '`, data begins at the first byte of the body with **no
     `RFH` eyecatcher and no `<mcd>`/`<jms>` folders**, `MsgId` matches the id the 201 returned, and
     `Persistence` is still 1.
   - **MQ (no header) + Bytes** → `Format` is all blanks (`MQFMT_NONE`) and the bytes are exactly the UTF-8
     of what was typed.
   - **JMS (RFH2)** → `Format : 'MQHRF2  '` and the `<mcd>`/`<jms>` folders are back. This is the default,
     so it is also the regression check that nothing existing changed.
   - Adding a custom property alongside **MQ** → **400**, and `CURDEPTH` is unchanged. Refused, not
     dropped: there is no `usr` folder to carry it.
   - Browse the MQ-put message back in the tool → the body is intact and the Properties panel is empty.
9. Wrong password → `BROKER_AUTH_FAILED` (2035). Wrong port → 2538. Wrong channel → 2540. Wrong queue
   manager → 2058. Nonexistent queue → `QUEUE_NOT_FOUND` (2085).
10. Revoke `+browse` only → MQRC 2035, which `JmsErrorTranslator` maps to `BROKER_AUTH_FAILED` (401). IBM MQ
    reports "wrong password" and "authenticated but not permitted" with the *same* reason code, so this tool
    cannot tell them apart the way it can on Kafka (401 vs 403). The queue manager's own AMQERR logs have it.
11. **Browse… lists the queue manager's objects.** `DEV.QUEUE.1` is there, `SYSTEM.*` appears only with
    **Show internal** on, and a prefix of `DEV.` narrows it. This is the one code path that cannot be
    integration-tested — PCF needs a real queue manager.
12. `echo "STOP CMDSERV" | runmqsc QM1`, then Browse… again → an amber panel reading
    `DESTINATION_LIST_TIMED_OUT`, **HTTP 200 rather than an error**, and typing `DEV.QUEUE.1` still works.
    `START CMDSERV` restores it.

## Kafka checklist

Run a throwaway broker:

```bash
docker run -d --name kafka -p 9092:9092 apache/kafka:3.9.1
```

Create a connection with bootstrap servers `localhost:9092`, no username, and use topic
`mq-mebaysanization-demo` (create it first with `kafka-topics.sh --create --partitions 3` unless the broker
auto-creates).

1. **Test connection** succeeds and reports how many topics are visible.
2. Send a message with a key and two headers. The returned id is
   `mq-mebaysanization-demo-<partition>-<offset>`.
3. Browse: the body is intact, both headers appear under **Properties**, and `KafkaKey`, `KafkaPartition`,
   `KafkaOffset` and `KafkaTimestampType=CreateTime` appear under **Headers**.
4. **Browse twice, then run `kafka-consumer-groups.sh --bootstrap-server localhost:9092 --list`. It must be
   empty.** This is the whole "browsing is non-destructive" claim — the one thing to check if you check
   nothing else.
5. Depth equals `kafka-run-class.sh kafka.tools.GetOffsetShell --time -1` minus `--time -2`, summed over
   partitions. Send 1,000 more and it goes up by exactly 1,000 — rendered with **no `+`**.
6. **The per-row Delete button is absent.** Call it directly anyway:
   ```bash
   curl -i -X DELETE 'localhost:48080/api/connections/1/queue/messages?queueName=mq-mebaysanization-demo&messageId=mq-mebaysanization-demo-0-1'
   ```
   → **501** with `"code":"OPERATION_NOT_SUPPORTED"`, and the depth is unchanged.
7. Purge. The reported count equals the previous depth exactly, depth then reads 0, and
   `kafka-console-consumer.sh --from-beginning` returns nothing.
8. Purge a topic created with `--config cleanup.policy=compact` → **409**, naming compaction, topic
   untouched.
9. A topic that does not exist, on a broker with `auto.create.topics.enable=false` → **404
   `QUEUE_NOT_FOUND`**, and the message names the setting.
10. Restart the broker with a `SASL_PLAINTEXT` listener. Correct credentials → success. Wrong password →
    **401 `BROKER_AUTH_FAILED`**. Correct password but no `Describe` on the topic → **403
    `BROKER_NOT_AUTHORIZED`**. Three different fixes, so they must not collapse into one code.
11. **Point it at a black-holed address (`10.255.255.1:9092`). It must fail in roughly 5–10 seconds, not 60.**
    The only check that proves the timeouts are wired; without them `max.block.ms` alone holds the request
    for a minute.
12. Send to a topic whose records are snappy- or zstd-compressed and browse them back. This exercises the
    bundled native codecs on your platform — see
    [the Kafka compression codecs](03-testing.md#the-kafka-compression-codecs).
13. **Browse… lists every topic**, all badged `TOPIC`. `__consumer_offsets` appears only with **Show
    internal** on, flagged because the broker says it is internal, not because of its name. Open one, then
    reload the page: it is in the remembered row under the name box.
14. Open **Properties**. Partition count, replication factor, broker racks, effective values and config
    sources match `kafka-topics.sh --describe` plus `kafka-configs.sh --describe`. A topic override is
    labelled differently from an inherited broker default.
15. Change `retention.ms`, refresh, then **Reset to default**. The override disappears from
    `kafka-configs.sh` and the effective value is read back from the inherited source rather than left as the
    old override.
16. Increase a topic from 3 to 4 partitions. Refreshing reports 4, and a second request for 4 or fewer fails
    with `INVALID_PARTITION_COUNT`.
17. **Copy topic** into a new name. Same partition count, uniform replication factor and explicit topic
    overrides, but not broker placement. Inherited cluster defaults are not shown as explicit overrides on
    the copy.
18. On a multi-broker cluster, submit an explicit replica assignment for one partition. The response is
    `IN_PROGRESS` while Kafka is copying, and the Properties view stops polling only after
    `listPartitionReassignments` reports no target.
19. With `delete.topic.enable=false`, **Delete topic** → **409 `TOPIC_DELETION_DISABLED`**. With it
    enabled, confirming the dialog returns **202** with acceptance wording, clears the active topic, and
    eventually removes it from `kafka-topics.sh --list`. Remembered destinations and saved send history
    remain in the application.

## Apache brokers with authentication on

The embedded test brokers run with security **disabled**, so they cannot catch a credentials-plumbing bug.
Do one manual pass against an ActiveMQ or Artemis broker with authentication **on**.

The test brokers also have **no AMQP connector** (`activemq-amqp` is not a dependency). The suite can prove a
bytes send really is a `BytesMessage` carrying the exact UTF-8 bytes, but not what the AMQP conversion then
does with it. If you rely on the Bytes option for an AMQP 1.0 reader, send one message that way against the
real broker and confirm the reader accepts it.

---

[← Testing](03-testing.md) · [Book index](../README.md) · [Next: Releases →](05-releases.md)
