# Message bodies and headers

> What this tool will and will not decode, and the two send options (**Text vs Bytes**, **JMS vs MQ header**)
> that decide whether a downstream, non-JMS reader can parse what you sent.

> **At a glance**
> - `ObjectMessage` bodies are **never deserialized** — only headers and properties are shown.
> - **Python/AMQP reader rejects the body** (`Content must be str, found unicode`) → send as **Bytes**.
> - **Native `MQGET` reader sees junk before the body** (`ExpatError … column 0`) → send with **MQ (no header)**.
> - **Bytes does not remove the MQRFH2 header.** The two choices are independent.
> - With the MQ header, **custom properties are refused (400), not dropped.**

## ObjectMessage

`ObjectMessage` bodies are **deliberately not deserialized**; only headers and properties are shown. Text,
bytes and map messages render normally.

> **Why.** Deserializing an arbitrary payload merely to display it is a remote-code-execution risk, and this
> tool has no authentication in front of it.

## Text or Bytes

On the JMS providers the send form offers **Text** (the default) and **Bytes**. The difference is not
cosmetic.

A broker converting JMS to **AMQP 1.0** turns a `TextMessage` into an `amqp-value(String)` body and a
`BytesMessage` into a `Data` (binary) body. A Python 2 Qpid client maps the first to `unicode` and the second
to `str` — and a reader that requires `str` rejects the first outright. If a downstream consumer dies with:

```
TypeError: Content must be str, found <type 'unicode'>
```

that is this, and sending the same payload as **Bytes** is the fix.

- Bytes sends the **UTF-8 encoding of what you typed** — "your text as bytes", not an arbitrary-binary
  channel.
- The mapping above is ActiveMQ Classic's **default** AMQP transformer. A connector configured
  `?transformer=native` or `raw` may differ.
- **IBM MQ is not an AMQP story at all** — there, body type alone changes nothing a native reader can see,
  for the reason in the next section.
- Kafka has no such choice (values are bytes already) and **rejects** an explicit `messageType`.

## The MQRFH2 header on IBM MQ

### The symptom

A non-JMS reader of an IBM MQ queue fails on a message this tool sent — for example Python's
`xml.dom.minidom` raising

```
ExpatError: not well-formed (invalid token): line 1, column 0
```

on a body that looks perfectly well formed in the browse view. Dump the message and you will find this in
front of it:

```
....RFH .....<mcd><Msd>jms_text</Msd></mcd>
<jms><Dst>queue:///DEV.QUEUE.1</Dst><Tms>1786349326018</Tms><Dlv>2</Dlv></jms>
<?xml version="1.0" encoding="UTF-8"?><GetFlightRequest>...
```

### The cause

That is an **MQRFH2 header**. IBM MQ classes for JMS default a destination's `TARGCLIENT` to `JMS`, which
prefixes every message with an MQRFH2 carrying JMS metadata in its `mcd`, `jms` and `usr` folders. A JMS
reader consumes that header and never sees it. An application doing a native `MQGET` does not, and receives
it as the first bytes of its payload.

### The fix

On the send form, IBM MQ offers two targets:

| Target | Effect |
|---|---|
| **JMS (RFH2)** — default | What every send did before this option existed. A header precedes the body |
| **MQ (no header)** | Body and nothing else |

**Choosing Bytes does not fix this, and trying it first is the natural mistake.** It only changes
`<Msd>jms_text</Msd>` to `<Msd>jms_bytes</Msd>` inside a header that is still there. Body type and header are
independent and compose into different MQMD formats:

| Body type | Header | MQMD `Format` | What a native `MQGET` reader receives |
|---|---|---|---|
| Text | JMS | `MQHRF2` | Header, then body — the failure above |
| Bytes | JMS | `MQHRF2` | Header, then body — still the failure above |
| Text | MQ | `MQSTR` | Body only, in the destination CCSID (1208). Convertible if the getter asks for `MQGMO_CONVERT` |
| **Bytes** | **MQ** | `MQFMT_NONE` | Body only, **byte-exact** — conversion never applies to an unnamed format |

### What survives without the header

| Survives (lives in the MQMD) | Does not survive (lives in the header's `usr` folder) |
|---|---|
| message ID returned by the 201, persistence, priority, expiry, correlation ID | `JMSType`, and **custom properties** |

So a send that asks for the MQ header **and** carries properties is **refused with a 400** rather than
quietly dropping them. Remove the rows, or send with the JMS header.

> **Why per send, not per connection.** One queue manager routinely serves both JMS and native readers on
> different queues.

One honest limit either way: this tool never sets a reply-to queue, so a request/reply consumer reading
`MQMD.ReplyToQ` finds it blank with both settings.

### In the API

`targetClient` is `JMS` (default when omitted) or `MQ`, **IBM MQ only**; the other three providers reject any
value. See [REST API → Sending](../reference/01-rest-api.md#sending-a-message).

---

[← Kafka is not a queue](02-kafka.md) · [Book index](../README.md) · [Next: REST API →](../reference/01-rest-api.md)
