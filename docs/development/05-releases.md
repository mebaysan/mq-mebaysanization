# Releases

> Every push to `main` ships a release of whatever the pom says, then moves `main` to the next patch.
> There are **no `-SNAPSHOT` versions**, and **no JAR is ever attached to a release**.

> **At a glance**
> - `main` always holds a **real `x.y.z`**, so a locally built JAR is named exactly like a released one.
> - Push to `main` (non-docs) → tag `vX.Y.Z` on **that commit** → commit `chore(release): prepare X.Y.(Z+1)`.
> - **To release a minor or major**, edit `pom.xml` to `1.2.0` / `2.0.0` and push.
> - Releases carry **only a tag and generated notes** — the JAR bundles IBM's client and cannot be published.
> - `release.yml` refuses a `-SNAPSHOT`, a non-`x.y.z` version, or a tag that already exists.

## Versioning

`pom.xml` has **no `<finalName>`**, so Maven's default gives `mq-mebaysanization-<version>.jar`.
`verify-portability.sh` and the Makefile resolve it by glob, and the README run command uses a glob too.

> **Why no `-SNAPSHOT`.** A JAR built from any commit is named for the release it corresponds to —
> `mq-mebaysanization-1.0.3.jar`, never `…-1.0.3-SNAPSHOT.jar`. That is the entire reason for the scheme.

## The release flow

Every push to `main` that touches something other than documentation:

```
pom 1.0.3  ->  tag v1.0.3 on the pushed commit itself (its pom already says 1.0.3)
           ->  commit "chore(release): prepare 1.0.4 [skip ci]"   (what main is left on)
```

1. Check out `main` with full history (release notes diff against the previous tag).
2. Read the project's own version from `pom.xml` (namespace-aware, so the parent's version is never picked up).
3. **Validate**: plain `x.y.z`, not `-SNAPSHOT`, tag does not already exist. Each failure names the fix.
4. `mvn clean package` — tests, frontend, fat JAR.
5. `./scripts/verify-portability.sh`.
6. Tag `vX.Y.Z` at the pushed commit.
7. Bump the pom by **+1 patch** and commit `chore(release): prepare …`. **`[skip ci]` is load-bearing** —
   it is the loop guard.
8. `git push --atomic` the commit **and** the tag (all or nothing).
9. `gh release create … --generate-notes`.

The tag therefore points at **the exact tree that was built, tested and put through the portability gate** —
not at a commit the workflow synthesised afterwards.

If someone pushed to `main` while the job ran, the atomic push fails as a non-fast-forward and **nothing has
been published**. Re-run the job.

### Changing the version yourself

The bump is always +1 patch. To release a **minor or major**, set `pom.xml` to `1.2.0` (or `2.0.0`) and
push — whatever the pom says is what ships. **Do not change the version in a pull request**; it will collide
with the automatic bump.

### What does not release

Pushes touching only `**.md`, `.gitignore`, `LICENSE` (and for CI, `NOTICE`) are ignored by the workflows,
so **documentation changes never mint a version**.

## No JAR on the release

> ⚠️ **Never attach the JAR to a release, and never upload it as an Actions artifact.**

The fat JAR nests `com.ibm.mq.jakarta.client` byte-for-byte — about **18.4 MiB of IBM restricted materials**
under `BOOT-INF/lib/` — under the IBM International Program License Agreement, which is not open source. On
a public repository, release assets and Actions artifacts are world-readable, so either would redistribute
IBM's client to the world.

`release.yml` used to gate this behind a `PUBLISH_JAR` variable. That switch was **deliberately deleted**
rather than left set to false, because a switch defended only by a YAML comment is one settings click away
from an irreversible mistake. **Do not reintroduce it.** Users build their own JAR (`mvn clean package`).

See [Licensing](../licensing.md).

## CI

`.github/workflows/ci.yml` runs the same gate on pull requests and non-`main` pushes: build, test,
portability, and a version-format check. It is **read-only** and uses `pull_request` (never
`pull_request_target`), so untrusted fork code gets no secrets and a read-only token.

---

[← Manual testing](04-manual-testing.md) · [Book index](../README.md) · [Next: Licensing →](../licensing.md)
