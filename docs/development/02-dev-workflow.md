# Development workflow

> Build, run, iterate, and clear the pull-request gate.

> **At a glance**
> - `make help` lists everything. `make package` = the whole build. `make test-backend` = fast iteration.
> - Two terminals for UI work: **backend `:48080`** (`mvn spring-boot:run`) + **Vite `:5173`** (`npm run dev`).
> - Before a PR: `mvn clean package` · `cd frontend && npx tsc --noEmit` · `./scripts/verify-portability.sh`.
> - **Do not touch `<version>` in `pom.xml`** in a PR. Commits follow **Conventional Commits**.
> - Open an issue before writing code. Security problems go to [SECURITY.md](../../SECURITY.md).

## Setup

You need **JDK 21+** and **Maven 3.9+**. You do **not** need Node (Maven downloads its own), a broker, Docker,
or a network connection to run the tests.

Local Node, if you want one for `npm run dev`, should be **24.x**. React Router 8 declares
`engines.node >= 22.22.0`; npm only warns, so an older Node will probably work, but it is not what the build
uses.

## Common commands

`make help` prints a categorized reference with examples. The Makefile keeps its parameters named (`TEST`,
`PORT`, `FAT_JAR`, `WINDOWS_ARGS`).

| Goal | Make | Raw command |
|---|---|---|
| Full build (tests → React → JAR) | `make package` | `mvn clean package` |
| Backend only, fast | `make package-backend` | `mvn -Pskip-frontend package` |
| Backend tests, no Node | `make test-backend` | `mvn -Pskip-frontend test` |
| One test class / method | `make test-one TEST=KafkaBrowseTest` | `mvn -Pskip-frontend test -Dtest=KafkaBrowseTest` |
| Run the built JAR | `make run [PORT=…]` | `java -jar target/mq-mebaysanization-*.jar` |
| Backend dev server | `make dev-backend` | `mvn spring-boot:run` |
| Frontend dev server | `make dev-frontend` | `cd frontend && npm run dev` |
| Type-check the UI | `make frontend-typecheck` | `cd frontend && npx tsc --noEmit` |
| Portability gate | `make portability` | `./scripts/verify-portability.sh` |
| Build + gate | `make verify` | — |
| Local test broker | `make broker` | see [Manual testing](04-manual-testing.md#a-local-broker) |
| Retake README screenshots | `make screenshots` | `./scripts/capture-screenshots.sh` |

A single method: `mvn -Pskip-frontend test -Dtest=LogBufferTest#oldestFirstStillReturnsTheNewestPage`.

## Two-terminal development

```bash
# Terminal 1 — backend on :48080 (does NOT build the frontend)
mvn spring-boot:run

# Terminal 2 — Vite dev server on :5173, proxying /api to :48080
cd frontend && npm run dev
```

Open <http://localhost:5173>. Changing the backend port? Set `MQMANAGER_PORT` *and* update the proxy target in
`frontend/vite.config.ts`.

`mvn -Pskip-frontend package` skips the frontend build entirely for fast backend-only iteration.

## Before you open a PR

```bash
mvn clean package                  # the whole gate: tests, tsc + Vite build, fat JAR
cd frontend && npx tsc --noEmit    # the only automated check the UI has
./scripts/verify-portability.sh    # REQUIRED after ANY dependency change
```

CI (`.github/workflows/ci.yml`) runs the same things on every pull request and on pushes to non-`main`
branches. It is **read-only by design** — it uses `pull_request`, never `pull_request_target`, and has no
write permissions or secrets, so a fork's code cannot reach the repository's token. Do not change that.

Documentation-only changes (`**.md`) skip CI and never mint a release.

### Checks that are not being difficult

- **`ImportGuardTest`** — Classic and Artemis ship classes with identical simple names; importing either
  compiles and fails at runtime. Write them fully qualified, inline. See
  [Architecture](01-architecture.md#constraints-that-will-bite-you).
- **No frontend test runner**, deliberately. `tsc --noEmit` is the gate, which is why the `PROVIDER_*`
  records are exhaustive. Please do not add a runner as a drive-by.
- **Never edit an applied Flyway migration.** Add a new one generated from Hibernate's own export.
- **No dependency without `verify-portability.sh`.**
- **A change to documented behaviour updates the docs in the same commit.** See
  [Documentation](#documentation).

## Style

Match the surrounding code. **Comments explain *why*** — especially where a decision looks wrong or a simpler
alternative was rejected. Several are marked `LOAD-BEARING`; deleting them loses information the code cannot
express. A change that invalidates a comment must update it.

**Commits follow Conventional Commits** (`feat:`, `fix:`, `docs:`, `chore:`) because the release notes are
generated from them.

## Versioning

**Do not touch `pom.xml`'s `<version>` in a PR.** Every push to `main` releases whatever the pom says and
then bumps the patch automatically; a version change in a PR will collide with that. See
[Releases](05-releases.md).

## Documentation

- [`README.md`](../../README.md) is the landing page; this `docs/` tree is the manual.
- Adding or changing behaviour? Update the matching chapter, and the in-app Manual
  (`frontend/src/pages/ManualPage.tsx`) if it is user-facing.
- Per-provider facts in the UI come from `PROVIDER_CAVEATS` / `PROVIDER_FIELDS` — change them there.
- Chapter conventions: a one-line summary, an **At a glance** box, `> **Why**` call-outs for rationale, and
  prev/next links at the bottom. Keep names query-parameter style in examples.
- After UI changes, run `make screenshots` so the gallery shows the app as it is.

## Licensing of contributions

By submitting a pull request you agree that your contribution is licensed under the
[Apache License 2.0](../../LICENSE), the same terms as the rest of the project. There is no CLA.

---

[← Architecture](01-architecture.md) · [Book index](../README.md) · [Next: Testing →](03-testing.md)
