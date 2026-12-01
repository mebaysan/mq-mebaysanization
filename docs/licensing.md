# Licensing and third-party notices

> This project is **Apache-2.0**. The **IBM MQ client** it bundles is **not open source**. These are two
> separate questions with two separate answers — keep them separate.

> **At a glance**
> - **This source: Apache License 2.0** — use, modify, redistribute (even commercially), keep `LICENSE` and
>   `NOTICE`, state your changes.
> - **It grants nothing in any bundled dependency.**
> - ⚠️ **IBM MQ client: IBM International Program License Agreement.** Every built JAR contains ~18.4 MiB of it.
>   **Giving that JAR to anyone outside your organisation is redistribution under IBM's terms.**
> - Therefore **releases carry no JAR**; you build your own.

## This project: Apache License 2.0

See [`LICENSE`](../LICENSE). You may use, modify and redistribute this project, including commercially,
provided you keep the licence and the [`NOTICE`](../NOTICE) file with it and state what you changed.

`maven-resources-plugin` copies `LICENSE` and `NOTICE` into `META-INF/` at `prepare-package`, so they travel
inside the JAR (Apache-2.0 §4(a) and §4(d)). **A new bundled dependency means a new entry in `NOTICE`.**

That covers *this project's own source*. It grants you nothing in the third-party libraries the build pulls in
— and in particular nothing in the IBM MQ client.

## Third-party notices

[`NOTICE`](../NOTICE) lists what the fat JAR bundles and under which licence.

| Component | Licence | Note |
|---|---|---|
| Frontend tree | MIT, ISC, Apache-2.0, BSD-3-Clause | Entirely permissive |
| Hibernate ORM | LGPL-2.1-or-later | The one weak-copyleft backend dependency |
| `jakarta.*` APIs | EPL-2.0 / GPL-2.0 **with the Classpath Exception** | The exception is what permits linking without copyleft reaching your code |
| **IBM MQ client** | **IBM International Program License Agreement** | **Not open source** — see below |

## The IBM MQ client is not open source

`com.ibm.mq:com.ibm.mq.jakarta.client` ships under the **IBM International Program License Agreement**,
Licence Information form
[`L-RZND-SLUBFC`](https://www14.software.ibm.com/cgi-bin/weblap/lap.pl?li_formnum=L-RZND-SLUBFC). Its POM
header reads `THIS PRODUCT CONTAINS RESTRICTED MATERIALS OF IBM`.

**Declaring the Maven coordinate is ordinary and fine.** IBM publishes the artifact to Maven Central so
applications can resolve it, and your build fetches it from IBM's own channel. **No IBM code lives in this
repository** — `IbmMqConnectionFactoryBuilder` and `IbmMqDestinationLister` only call the API.

**Redistributing the built JAR is a different act, and it is yours to decide.** There is no
`maven-shade-plugin`, so `spring-boot-maven-plugin`'s `repackage` nests each dependency byte-for-byte:
`com.ibm.mq.jakarta.client`, the three BouncyCastle jars and `json` it drags in sit unmodified under
`BOOT-INF/lib/` — about **18.4 MiB of IBM restricted materials in every JAR you build**. Handing that JAR to
anyone outside your own organisation is redistribution under IBM's terms, not under this project's Apache-2.0
licence. **Read the Licence Information form before you do.**

This is why:

- releases here carry **no JAR asset** and Actions never uploads one ([Releases](development/05-releases.md#no-jar-on-the-release));
- `mvn clean package` is the documented way to get a JAR;
- the [Windows package](guide/08-windows-package.md) is for **internal use only** and is kept outside the repo.

## Trademarks

*IBM* and *IBM MQ* are trademarks of International Business Machines Corporation. *Apache*, *ActiveMQ*,
*Artemis* and *Kafka* are trademarks of the Apache Software Foundation. This project is **not affiliated
with, endorsed by, or sponsored by** either.

## Contributions

By submitting a pull request you agree your contribution is licensed under Apache-2.0. There is no CLA.

---

[← Releases](development/05-releases.md) · [Book index](README.md)
