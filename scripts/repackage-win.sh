#!/usr/bin/env bash
# Rebuild the portable Windows package for a NEW version WITHOUT jpackage, by reusing the .exe and
# bundled Windows JRE from an existing -win.zip and swapping in the freshly built app.
#
# WHY THIS EXISTS
#   jpackage only builds for the OS it runs on, so a Windows package cannot be produced on macOS/Linux.
#   But the launcher .exe and bundled jre/ in a prior -win.zip are version-independent when the embedded
#   JAR filename has the same length. Only the app (the extracted fat JAR: a thin launcher jar + lib/)
#   changes between releases. So we take a known-good -win.zip as a TEMPLATE, drop the new app/ in,
#   repoint the launcher at the new jar, verify the byte replacement, and re-zip.
#
# USAGE
#   scripts/repackage-win.sh [FAT_JAR] [TEMPLATE_WIN_ZIP] [OUT_ZIP]
#   Defaults:
#     FAT_JAR          = target/mq-mebaysanization-<version>.jar   (newest match)
#     TEMPLATE_WIN_ZIP = ~/Desktop/MQ-mebaysanization-1.1.5-win.zip
#     OUT_ZIP          = ~/Desktop/MQ-mebaysanization-<version>-win.zip
#
# REQUIRES: a local JDK 21 `java` (for `jarmode=tools extract`), `unzip`, `zip`, `perl`. Strict
# repackaging and the fresh .exe icon also require Go so go-winres can patch/verify the PE resource.
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
APP_NAME="MQ mebaysanization"
REQUIRE_EXE_PATCH="${REQUIRE_EXE_PATCH:-0}"
GO_WINRES_VERSION="v0.3.3"
ICON_PATH="${WINDOWS_ICON:-$PROJECT_DIR/scripts/app-icon.ico}"

FAT_JAR="${1:-}"
TEMPLATE_ZIP="${2:-$HOME/Desktop/MQ-mebaysanization-1.1.5-win.zip}"
OUT_ZIP="${3:-}"

# Locate the fat JAR (skip the *-original.jar Maven leaves behind).
if [[ -z "$FAT_JAR" ]]; then
  FAT_JAR="$(ls -1 "$PROJECT_DIR"/target/mq-mebaysanization-*.jar 2>/dev/null | grep -v original | sort | tail -1 || true)"
fi
[[ -f "$FAT_JAR" ]] || { echo "ERROR: fat JAR not found. Build it first: mvn clean package"; exit 1; }
[[ -f "$TEMPLATE_ZIP" ]] || { echo "ERROR: template win.zip not found: $TEMPLATE_ZIP"; exit 1; }

# Derive the new version from the fat JAR filename.
NEW_JAR="$(basename "$FAT_JAR")"                       # mq-mebaysanization-1.1.8.jar
NEW_VER="$(echo "$NEW_JAR" | sed -E 's/^mq-mebaysanization-(.+)\.jar$/\1/')"
[[ -n "$OUT_ZIP" ]] || OUT_ZIP="$HOME/Desktop/MQ-mebaysanization-${NEW_VER}-win.zip"

echo "Fat JAR : $FAT_JAR"
echo "Template: $TEMPLATE_ZIP"
echo "Output  : $OUT_ZIP"

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

echo "==> Unpacking template..."
unzip -q "$TEMPLATE_ZIP" -d "$WORK/template"
APPIMG="$WORK/template/$APP_NAME"
[[ -d "$APPIMG" ]] || { echo "ERROR: template has no '$APP_NAME' folder"; exit 1; }

# What jar name does the template currently reference (e.g. mq-mebaysanization-1.1.5.jar)?
OLD_JAR="$(basename "$(ls -1 "$APPIMG"/app/mq-mebaysanization-*.jar | head -1)")"
echo "==> Template app jar: $OLD_JAR  ->  new: $NEW_JAR"

echo "==> Extracting fat JAR into thin jar + lib/ ..."
rm -rf "$WORK/extract"
java -Djarmode=tools -jar "$FAT_JAR" extract --destination "$WORK/extract" >/dev/null

echo "==> Swapping app/ ..."
rm -rf "$APPIMG/app"
mkdir -p "$APPIMG/app"
cp "$WORK/extract/$NEW_JAR" "$APPIMG/app/"
cp -R "$WORK/extract/lib" "$APPIMG/app/lib"

echo "==> Repointing launchers ($OLD_JAR -> $NEW_JAR) ..."
# The .bat is text: a plain substitution.
find "$APPIMG" -maxdepth 1 -iname "*.bat" -print0 | while IFS= read -r -d '' bat; do
  perl -0777 -pi -e "s/\Q$OLD_JAR\E/$NEW_JAR/g" "$bat"
  perl -0777 -pi - "$bat" <<'PERL'
my $old = q{set "MQMANAGER_DATA_DIR=%LOCALAPPDATA%\MQmebaysanization\data"};
my $new = <<'BATCH';
if not defined MQMANAGER_DATA_DIR (
  if exist "%~dp0data\" (
    set "MQMANAGER_DATA_DIR=%~dp0data"
  ) else (
    set "MQMANAGER_DATA_DIR=%LOCALAPPDATA%\MQmebaysanization\data"
  )
)
BATCH
chop $new;
s/\Q$old\E/$new/g;
PERL
done
# The launcher embeds the jar path as a fixed-length ASCII string (Launch4j and the Go launcher both do
# this). An in-place byte replacement is safe ONLY when the two names are the same length; otherwise the
# PE layout would shift. If they differ, leave the .exe alone and rely on Baslat-yedek.bat (still
# repointed above), unless REQUIRE_EXE_PATCH=1 requests a strict failure.
EXE="$APPIMG/$APP_NAME.exe"
if [[ ! -f "$EXE" ]]; then
  if [[ "$REQUIRE_EXE_PATCH" == "1" ]]; then
    echo "ERROR: template has no '$APP_NAME.exe'; cannot produce a verified Windows executable." >&2
    exit 1
  fi
  echo "    WARNING: template has no '$APP_NAME.exe'; only the batch launcher will be usable."
else
  if [[ ${#OLD_JAR} -ne ${#NEW_JAR} ]]; then
    if [[ "$REQUIRE_EXE_PATCH" == "1" ]]; then
      echo "ERROR: '$OLD_JAR' and '$NEW_JAR' differ in length." >&2
      echo "       The embedded launcher path cannot be patched safely on macOS." >&2
      echo "       Use a template with the same-length JAR name, or regenerate the .exe on Windows." >&2
      exit 1
    fi
    echo "    WARNING: '$OLD_JAR' and '$NEW_JAR' differ in length; .exe NOT patched."
    echo "             Use Baslat-yedek.bat to launch, or regenerate the .exe with launch4j."
  else
    if ! LC_ALL=C grep -aFq "$OLD_JAR" "$EXE"; then
      echo "ERROR: the template .exe does not contain '$OLD_JAR'; refusing an unverified patch." >&2
      exit 1
    fi
    perl -0777 -pi -e "s/\Q$OLD_JAR\E/$NEW_JAR/g" "$EXE"
    if ! LC_ALL=C grep -aFq "$NEW_JAR" "$EXE"; then
      echo "ERROR: the template .exe did not contain '$NEW_JAR' after patching." >&2
      exit 1
    fi
    echo "    .exe patched and verified (same-length name)."
  fi

  if [[ -f "$ICON_PATH" ]] && command -v go >/dev/null 2>&1; then
    RESOURCE_DIR="$WORK/winres"
    mkdir -p "$RESOURCE_DIR"
    cp "$ICON_PATH" "$RESOURCE_DIR/app-icon.ico"
    cat > "$RESOURCE_DIR/winres.json" <<'JSON'
{
  "RT_GROUP_ICON": {
    "APP": {
      "0000": "app-icon.ico"
    }
  }
}
JSON
    go run "github.com/tc-hib/go-winres@$GO_WINRES_VERSION" patch \
      --in "$RESOURCE_DIR/winres.json" \
      --no-backup \
      --authenticode remove \
      "$EXE"
    rm -rf "$RESOURCE_DIR/extracted"
    go run "github.com/tc-hib/go-winres@$GO_WINRES_VERSION" extract \
      --dir "$RESOURCE_DIR/extracted" "$EXE" >/dev/null
    if ! find "$RESOURCE_DIR/extracted" -maxdepth 1 -type f -iname '*.ico' -print -quit |
        grep -F '.' >/dev/null; then
      echo "ERROR: icon patch completed, but the .exe still has no embedded icon." >&2
      exit 1
    fi
    if ! LC_ALL=C grep -aFq "$NEW_JAR" "$EXE"; then
      echo "ERROR: the .exe lost its new JAR target while resources were updated." >&2
      exit 1
    fi
    echo "    .exe icon embedded and verified."
  elif [[ "$REQUIRE_EXE_PATCH" == "1" ]]; then
    [[ -f "$ICON_PATH" ]] ||
      { echo "ERROR: Windows icon not found: $ICON_PATH" >&2; exit 1; }
    echo "ERROR: Go is required to embed the Windows icon while repackaging on this host." >&2
    exit 1
  else
    echo "    WARNING: .exe icon was not embedded (Go or $ICON_PATH unavailable)."
  fi
fi

echo "==> Zipping -> $OUT_ZIP"
find "$WORK/template" -name ".DS_Store" -delete 2>/dev/null || true
rm -f "$OUT_ZIP"
( cd "$WORK/template" && zip -q -r -X "$OUT_ZIP" "$APP_NAME" -x "*.DS_Store" )

if [[ "$REQUIRE_EXE_PATCH" == "1" ]] &&
   ! unzip -Z1 "$OUT_ZIP" | grep -F "$APP_NAME/$APP_NAME.exe" >/dev/null; then
  echo "ERROR: output zip does not contain the verified Windows executable." >&2
  exit 1
fi

echo "Done. $(du -h "$OUT_ZIP" | cut -f1)  $OUT_ZIP"
