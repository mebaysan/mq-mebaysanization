# 6. The Logs page

> A live, in-memory tail of this process's own log lines — for watching an operation land on the broker.

> **At a glance**
> - Route: `/logs`. Filters: severity, text, time range; sortable timestamp; expandable stack traces.
> - Backed by an **in-memory ring buffer** (default 2000 lines). **Not an audit trail**; emptied on restart.
> - A limit always returns the **most recent** matching lines; sorting only changes display order.
> - The time range is in **your local time** and sent to the server as absolute ISO-8601 instants.
> - ⚠️ **Unauthenticated**, like every page. Message bodies are one log level away.

![Logs page](../screenshots/logs.png)

## Using it

- **Severity**, a **text search** over message and logger, and a **time range** (two `datetime-local`
  fields with quick presets).
- Click the **Time** heading to read oldest-first.
- Expand a line that carried an exception to read its stack trace. Stack traces appear here deliberately,
  the opposite of the rule for API error responses: on a monitoring page the trace is the point.
- **Live** polls for new lines. Setting an end time turns it off — no new line can enter a range that has
  already closed.

## Semantics worth knowing

### Time is local, and inclusive

Both bounds are inclusive, and the upper one includes the **whole second it names**. They are sent as
absolute ISO-8601 instants (`2026-08-09T14:03:11Z` or `2026-08-09T15:03:11+01:00`).

> **Why absolute instants.** A wall-clock string carries no zone, and the server's zone is not necessarily
> the reader's. Guessing would shift the window by hours.

### A limit returns the most recent lines

**Sorting oldest-first changes the order lines are shown in, not which ones you get.** When the limit cut
a page short with older lines still inside the range, the footer says so (`windowTruncated` in the API).

> **Why.** "The first N ascending" would return the *oldest* N of a 2000-line buffer — startup output —
> and hide everything that just happened, which is the opposite of what a tail is for. It also keeps the
> scan cheap: the buffer is walked newest-first and stops at the limit either way. Without the footer
> note, a page starting at 10:03:11 would read as "nothing happened before then".

### The buffer is not a file

The application logs to stdout; where that ends up depends on how it was launched. A bounded in-memory
buffer lets the page read logs without the app owning, rotating or serving a log file.

- **Not an audit trail** — bounded, and gone on restart. Collect stdout if you need permanence.
- **Startup is captured**, including Flyway migration output. The appender is attached from a
  `SpringApplication` listener rather than a bean, so it exists before any bean does; the oldest line in the
  buffer is the same one that starts the stdout log. Only the ASCII banner is missing, because it goes
  straight to stdout.
- When the buffer has evicted lines, the page says **how many** were dropped rather than implying the
  history is complete.

> **Why programmatic, not `logback-spring.xml`.** The buffer is attached to logback's root logger in code;
> a `logback-spring.xml` would replace Boot's whole logging setup for one feature.

## Settings

| Setting | Default | Purpose |
|---|---|---|
| `mqmanager.logs.capacity` | `2000` | Lines kept. Well under a megabyte of heap at the default |
| `mqmanager.logs.max-message-chars` | `4000` | One runaway line cannot dominate the buffer |
| `mqmanager.logs.max-stack-trace-chars` | `8000` | **Set to `0`** to keep stack traces out of the buffer entirely |

## Security

This page is unauthenticated. The application never logs a credential, but lines carry hostnames and
queue/topic names, and raising `logging.level.com.baysansoft.mqmanager` to `DEBUG` puts every message body
you send into the buffer **and onto this page** (because `MQMANAGER_LOG_PAYLOADS` ships enabled). At the
shipped `INFO` level bodies are not written. If you want that as a guarantee rather than a level you must
remember, set `MQMANAGER_LOG_PAYLOADS=false`.

API: `GET /api/logs`, `DELETE /api/logs` — see [REST API](../reference/01-rest-api.md#logs).

---

[← Security model](05-security.md) · [Book index](../README.md) · [Next: Troubleshooting →](07-troubleshooting.md)
