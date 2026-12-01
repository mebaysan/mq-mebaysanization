# 8. Windows package

> A portable `.zip` (launcher `.exe` + bundled JRE + app) for machines where you cannot install Java —
> typically a locked-down VDI.

> **At a glance**
> - Output: `MQ-mebaysanization-<version>-win.zip` → extract, run **`BASLAT.bat`** (preferred) or the `.exe`.
> - `BASLAT.bat` reuses an adjacent `data\` folder when one already exists; otherwise it uses
>   `%LOCALAPPDATA%\MQmebaysanization\data`.
> - On **Windows** use `generate-windows-exe.ps1` (jpackage). On **macOS** use `generate-windows-exe-mac.sh`
>   (no jpackage needed).
> - ⚠️ The package contains the **IBM MQ client**: internal use only, **never redistribute**.

## Using a built package

1. Copy the `.zip` as a unit and **extract it** — do not run from inside the archive.
2. Run **`BASLAT.bat`** (or `Baslat-yedek.bat`). It keeps startup errors visible and leaves the window open.
3. When the app is up, it opens the browser at <http://localhost:48080>.

Keep the folders together: the `.exe` needs `app/` and `jre/` beside it. Do not copy the `.exe` alone.
`OKU.txt` in the package says the same in Turkish.

Layout:

```
MQ mebaysanization/
  MQ mebaysanization.exe   launcher (finds jre\bin\java.exe and app\<jar>)
  jre/                     bundled Windows JRE
  app/                     the application JAR
  BASLAT.bat, Baslat-yedek.bat, OKU.txt
```

> **Existing portable data takes precedence.** The batch launcher preserves a `data\` directory beside
> the extracted app. That is important when a new `.zip` is unpacked next to an existing installation.
> If no adjacent directory exists, it falls back to `%LOCALAPPDATA%`, avoiding the `C:\ProgramData`
> permission problem an earlier build had. An explicitly configured `MQMANAGER_DATA_DIR` wins over both.
> The standalone Go-generated `.exe` uses the `%LOCALAPPDATA%` fallback, so use `BASLAT.bat` when you
> need to reopen an existing adjacent store. All launchers turn on `mqmanager.open-browser`.

## Building on Windows

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\generate-windows-exe.ps1
```

or double-click `scripts\build-windows-app.bat`. The script verifies a **JDK 21 with `jpackage`** is
selected, uses `target\mq-mebaysanization-<version>.jar` when present, and otherwise runs `mvn clean package`.

| Flag | Effect |
|---|---|
| `-BuildJar` | Force a fresh Maven build |
| `-Jar <path>` | Package a specific pre-built JAR |
| `-Type exe` / `-Type msi` | A standard installer instead of the portable image (`exe` needs the WiX Toolset) |

Default output: `scripts\dist\MQ mebaysanization\` (with the `.exe` and its JRE) plus the hand-off zip
`scripts\dist\MQ-mebaysanization-<version>-win.zip`. `jpackage` is platform-specific, so this must run on
Windows.

## Building on macOS

```bash
./scripts/generate-windows-exe-mac.sh --build      # or: make windows-mac WINDOWS_ARGS="--build"
```

- If a compatible prior `MQ-mebaysanization-*-win.zip` is on `~/Desktop`, the script **reuses** its trusted
  `.exe` and bundled JRE, swaps in the new `app/`, binary-patches the embedded JAR filename, and verifies it.
- If there is no template, it **generates one**: downloads the latest Eclipse Temurin 21 Windows x64 JRE
  from Adoptium (verifying its published SHA-256), extracts the Spring Boot JAR, and cross-compiles the
  repository's Go launcher to a Windows x86-64 executable. `scripts/app-icon.ico` is embedded into the
  PE resource table and verified before the package is written. The resulting zip can be reused as a
  template for later equal-length versions.

| Flag | Effect |
|---|---|
| `--build` | Run `mvn clean package` first |
| `--jar <path>` | Use a pre-built fat JAR |
| `--output <path>` | Another destination |
| `--template <path>` | Require a specific reusable template |
| `--jre-zip <path>` | Use an offline-supplied Temurin JRE |
| `--refresh-jre` | Replace the locally cached JRE |

From-scratch generation needs Go, `curl`, `plutil` and `shasum`.

> **Why the equal-length rule.** Patching the `.exe`'s embedded JAR path in place is only safe when the new
> filename is the **same length** as the old one (`1.1.5` → `1.1.8` fine; `1.1.5` → `1.1.10` not), otherwise
> the PE layout would shift. An explicitly supplied template with a length mismatch is **rejected** rather
> than returning an `.exe` that still points at the old JAR. Omit `--template` to generate a fresh
> launcher instead. `scripts/repackage-win.sh` implements the strict re-point, re-embeds the app icon,
> and updates the batch launcher's data-directory precedence. It leaves the `.exe` alone on a mismatch
> in its legacy non-strict mode, in which case `Baslat-yedek.bat` remains the working launcher.

## ⚠️ IBM MQ client

The package contains the IBM MQ client carried by the application JAR. It is intended for **internal use
only**; do not publish or redistribute it outside your organisation. Keep the zip out of the repository.
See [Licensing](../licensing.md#the-ibm-mq-client-is-not-open-source).

---

[← Troubleshooting](07-troubleshooting.md) · [Book index](../README.md) · [Next: Provider differences →](../providers/01-differences.md)
