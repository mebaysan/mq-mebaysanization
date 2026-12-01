#!/usr/bin/env bash
# Build a verified portable Windows package on macOS without attempting the impossible:
# jpackage cannot create a Windows PE executable while running on macOS.
#
# This script first tries to reuse a trusted launch4j .exe and bundled Windows JRE from an existing
# MQ-mebaysanization-*-win.zip. When no compatible template exists, it delegates to
# generate-windows-template-mac.sh, which downloads a checksummed Temurin Windows JRE and
# cross-compiles a Go launcher into a fresh Windows PE executable.
#
# A reused template must have a JAR filename with the same length as the new one. For example:
# mq-mebaysanization-1.1.5.jar -> mq-mebaysanization-1.1.9.jar (works)
# mq-mebaysanization-1.1.9.jar -> mq-mebaysanization-1.1.10.jar (cannot be safely binary-patched)
#
# A prior template is optional. The from-scratch path additionally requires Go, curl, plutil and
# shasum; generated artifacts are kept outside the repository.

set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
APP_NAME="MQ mebaysanization"
JAR_NAME_PATTERN='mq-mebaysanization-*.jar'
TEMPLATE_ZIP="${MQM_WIN_TEMPLATE:-}"
TEMPLATE_EXPLICIT=0
if [[ -n "$TEMPLATE_ZIP" ]]; then
  TEMPLATE_EXPLICIT=1
fi
FAT_JAR=""
OUT_ZIP=""
FORCE_BUILD=0
JRE_ZIP=""
REFRESH_JRE=0

usage() {
  cat <<'EOF'
Usage:
  scripts/generate-windows-exe-mac.sh [options]

Options:
  --build                 Run mvn clean package before packaging.
  --jar PATH              Use this pre-built fat JAR instead of target/.
  --template PATH         Use this known-good MQ-mebaysanization-*-win.zip.
                          By default, compatible templates in ~/Desktop are considered.
  --output PATH           Output zip. Defaults to
                          ~/Desktop/MQ-mebaysanization-<version>-win.zip.
  --jre-zip PATH          On the no-template path, use this Temurin 21 Windows
                          x64 JRE zip instead of downloading one.
  --refresh-jre           Re-download the cached Windows JRE on the
                          no-template path.
  -h, --help              Show this help.
EOF
}

die() {
  echo "ERROR: $*" >&2
  exit 1
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --build)
      FORCE_BUILD=1
      shift
      ;;
    --jar)
      [[ $# -ge 2 ]] || die "--jar requires a path."
      FAT_JAR="$2"
      shift 2
      ;;
    --template)
      [[ $# -ge 2 ]] || die "--template requires a path."
      TEMPLATE_ZIP="$2"
      TEMPLATE_EXPLICIT=1
      shift 2
      ;;
    --output)
      [[ $# -ge 2 ]] || die "--output requires a path."
      OUT_ZIP="$2"
      shift 2
      ;;
    --jre-zip)
      [[ $# -ge 2 ]] || die "--jre-zip requires a path."
      JRE_ZIP="$2"
      shift 2
      ;;
    --refresh-jre)
      REFRESH_JRE=1
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      die "Unknown option: $1"
      ;;
  esac
done

for tool in java unzip zip perl; do
  command -v "$tool" >/dev/null 2>&1 || die "Required tool not found: $tool"
done

if [[ -z "$FAT_JAR" && "$FORCE_BUILD" == "0" ]]; then
  FAT_JAR="$(find "$PROJECT_DIR/target" -maxdepth 1 -type f -name "$JAR_NAME_PATTERN" \
    ! -name '*-original.jar' -print 2>/dev/null | sort | tail -1 || true)"
fi

if [[ "$FORCE_BUILD" == "1" || -z "$FAT_JAR" ]]; then
  command -v mvn >/dev/null 2>&1 || die \
    "No fat JAR was found and Maven is not available. Pass --jar PATH."
  echo "==> Building fat JAR..."
  (
    cd "$PROJECT_DIR"
    mvn clean package
  )
  FAT_JAR="$(find "$PROJECT_DIR/target" -maxdepth 1 -type f -name "$JAR_NAME_PATTERN" \
    ! -name '*-original.jar' -print | sort | tail -1)"
fi

[[ -f "$FAT_JAR" ]] || die "Fat JAR not found: $FAT_JAR"
NEW_JAR="$(basename "$FAT_JAR")"
NEW_VER="$(printf '%s' "$NEW_JAR" | sed -E 's/^mq-mebaysanization-(.+)\.jar$/\1/')"
[[ "$NEW_VER" != "$NEW_JAR" && -n "$NEW_VER" ]] || die \
  "Unexpected fat JAR filename '$NEW_JAR'; expected mq-mebaysanization-<version>.jar."

template_jar_name() {
  local zip_path="$1"
  unzip -Z1 "$zip_path" 2>/dev/null |
    sed -n -E 's#^.*/app/(mq-mebaysanization-[^/]+\.jar)$#\1#p'
}

if [[ -z "$TEMPLATE_ZIP" ]]; then
  TEMPLATE_ZIP="$(
    while IFS= read -r candidate; do
      old_jar="$(template_jar_name "$candidate")"
      if [[ -n "$old_jar" && ${#old_jar} -eq ${#NEW_JAR} ]]; then
        printf '%s\t%s\n' "$(stat -f '%m' "$candidate")" "$candidate"
      fi
    done < <(find "$HOME/Desktop" -maxdepth 1 -type f \
      -name 'MQ-mebaysanization-*-win.zip' -print 2>/dev/null) |
      sort -nr -k1,1 |
      head -1 |
      cut -f2-
  )"
fi

if [[ -z "$OUT_ZIP" ]]; then
  OUT_ZIP="$HOME/Desktop/MQ-mebaysanization-${NEW_VER}-win.zip"
fi
mkdir -p "$(dirname "$OUT_ZIP")"

if [[ -z "$TEMPLATE_ZIP" ]]; then
  echo "No compatible Windows template found. Generating one from scratch..."
  freshArgs=(--jar "$FAT_JAR" --output "$OUT_ZIP")
  if [[ -n "$JRE_ZIP" ]]; then
    freshArgs+=(--jre-zip "$JRE_ZIP")
  fi
  if [[ "$REFRESH_JRE" == "1" ]]; then
    freshArgs+=(--refresh-jre)
  fi
  "$PROJECT_DIR/scripts/generate-windows-template-mac.sh" "${freshArgs[@]}"
  exit 0
fi

[[ -f "$TEMPLATE_ZIP" ]] || die "Template zip not found: $TEMPLATE_ZIP"

OLD_JAR="$(template_jar_name "$TEMPLATE_ZIP")"
[[ -n "$OLD_JAR" ]] || die "Template does not contain an app/mq-mebaysanization-*.jar: $TEMPLATE_ZIP"
if [[ ${#OLD_JAR} -ne ${#NEW_JAR} && "$TEMPLATE_EXPLICIT" == "1" ]]; then
  die "'$OLD_JAR' and '$NEW_JAR' differ in length; the launch4j .exe cannot be patched safely. " \
      "Omit --template to generate a fresh executable instead."
fi

echo "Fat JAR           : $FAT_JAR"
echo "Compatible template: $TEMPLATE_ZIP"
echo "Launcher JAR       : $OLD_JAR -> $NEW_JAR"
echo "Output             : $OUT_ZIP"

REQUIRE_EXE_PATCH=1 \
  "$PROJECT_DIR/scripts/repackage-win.sh" "$FAT_JAR" "$TEMPLATE_ZIP" "$OUT_ZIP"

unzip -Z1 "$OUT_ZIP" | grep -F "$APP_NAME/$APP_NAME.exe" >/dev/null ||
  die "The generated zip does not contain the expected Windows executable."

echo
echo "Verified Windows executable package:"
echo "  $OUT_ZIP"
echo "The .exe inside is the bundled Windows launcher, repointed and verified for:"
echo "  $NEW_JAR"
