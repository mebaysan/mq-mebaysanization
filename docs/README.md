# MQ mebaysanization — the book

> One web UI and one REST API for operating **ActiveMQ Classic**, **ActiveMQ Artemis**, **IBM MQ** and
> **Apache Kafka**. This is the full manual; the [project README](../README.md) is the short version.

## Find what you need

| I want to… | Read |
|---|---|
| Run it for the first time | [Getting started](guide/01-getting-started.md) |
| Connect to a broker | [Connecting to a broker](guide/02-connecting.md) |
| Learn the screens and day-to-day workflow | [Using the app](guide/03-using-the-app.md) |
| Change a port, data directory or key | [Configuration](guide/04-configuration.md) |
| Understand what is (not) protected | [Security model](guide/05-security.md) |
| Fix an error message | [Troubleshooting](guide/07-troubleshooting.md) · [Error codes](reference/02-error-codes.md) |
| Know why Browse is "not complete" | [Provider differences](providers/01-differences.md) |
| Use Kafka and not be surprised | [Kafka is not a queue](providers/02-kafka.md) |
| Debug an IBM MQ or AMQP reader that rejects my message | [Message bodies and headers](providers/03-message-bodies.md) |
| Call the API from a script | [REST API](reference/01-rest-api.md) |
| Hand a build to a Windows VDI | [Windows package](guide/08-windows-package.md) |
| Contribute a change | [Development workflow](development/02-dev-workflow.md) · [Architecture](development/01-architecture.md) |
| Cut a release | [Releases](development/05-releases.md) |
| Check what the licences allow | [Licensing](licensing.md) |

## Contents

### Part I — User guide

1. [Getting started](guide/01-getting-started.md) — requirements, build, run, first connection
2. [Connecting to a broker](guide/02-connecting.md) — fields per provider, URL override, TLS and SASL
3. [Using the app](guide/03-using-the-app.md) — screens, the queue explorer, remembered destinations
4. [Configuration](guide/04-configuration.md) — environment variables, `application.yml`, the data directory
5. [Security model](guide/05-security.md) — no authentication, encryption at rest, key management
6. [The Logs page](guide/06-logs-page.md) — a live, in-memory tail of the process
7. [Troubleshooting](guide/07-troubleshooting.md) — symptom → cause → fix
8. [Windows package](guide/08-windows-package.md) — the portable zip for a locked-down VDI

### Part II — Providers

1. [Provider differences](providers/01-differences.md) — discovery, browse, delete, create, purge
2. [Kafka is not a queue](providers/02-kafka.md) — the model mismatch and topic administration
3. [Message bodies and headers](providers/03-message-bodies.md) — `ObjectMessage`, Text vs Bytes, MQRFH2

### Part III — Reference

1. [REST API](reference/01-rest-api.md) — every endpoint and payload
2. [Error codes](reference/02-error-codes.md) — the error shape and every stable code
3. [Limitations](reference/03-limitations.md) — what is not in this version, and the assumptions made

### Part IV — Development

1. [Architecture](development/01-architecture.md) — the provider seams and the design doctrine
2. [Development workflow](development/02-dev-workflow.md) — `make` targets, two-terminal dev, the PR gate
3. [Testing](development/03-testing.md) — the test doctrine and the portability gate
4. [Manual testing](development/04-manual-testing.md) — the IBM MQ and Kafka checklists
5. [Releases](development/05-releases.md) — versioning and the release pipeline

### Appendix

- [Licensing and third-party notices](licensing.md)

## Conventions used in this book

- **Bold** marks the fact you must not miss; `code` marks anything you type or that appears in the API.
- Boxes that start with **At a glance** summarise a chapter in a few lines.
- Boxes that start with **Why** explain a design decision. Skip them if you only want the instructions.
- ⚠️ marks a risk. A broker "declining" to answer is never an error in this tool — see
  [the design doctrine](development/01-architecture.md#results-must-not-lie).
