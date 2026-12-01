#!/usr/bin/env bash
# Generate a new portable Windows package on macOS from scratch.
#
# No prior template or pre-built Windows .exe is required. The script:
#   1. extracts the Spring Boot fat JAR;
#   2. downloads and checksum-verifies an Eclipse Temurin 21 Windows x64 JRE;
#   3. cross-compiles scripts/windows-launcher/main.go into a Windows amd64 PE executable;
#   4. assembles the same MQ mebaysanization/ app, jre, launcher, batch and README layout;
#   5. verifies java.exe, the PE header, and the archive contents.
#
# This is the slow first-run path. The generated -win.zip can then be reused as a template for later
# versions with generate-windows-exe-mac.sh.

set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
APP_NAME="MQ mebaysanization"
JAR_NAME_PATTERN='mq-mebaysanization-*.jar'
GO_WINRES_VERSION="v0.3.3"
FAT_JAR=""
OUT_ZIP=""
JRE_ZIP=""
REFRESH_JRE=0
FORCE_BUILD=0

usage() {
  cat <<'EOF'
Usage:
  scripts/generate-windows-template-mac.sh [options]

Options:
  --build                 Run mvn clean package before packaging.
  --jar PATH              Use this pre-built fat JAR instead of target/.
  --jre-zip PATH          Use a supplied Eclipse Temurin 21 Windows x64 JRE zip
                          instead of downloading the latest release.
  --refresh-jre           Re-download the cached Temurin Windows JRE.
  --output PATH           Output zip. Defaults to
                          ~/Desktop/MQ-mebaysanization-<version>-win.zip.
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
    --jre-zip)
      [[ $# -ge 2 ]] || die "--jre-zip requires a path."
      JRE_ZIP="$2"
      shift 2
      ;;
    --refresh-jre)
      REFRESH_JRE=1
      shift
      ;;
    --output)
      [[ $# -ge 2 ]] || die "--output requires a path."
      OUT_ZIP="$2"
      shift 2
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

for tool in java go curl plutil unzip zip shasum; do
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

if [[ -z "$OUT_ZIP" ]]; then
  OUT_ZIP="$HOME/Desktop/MQ-mebaysanization-${NEW_VER}-win.zip"
fi
mkdir -p "$(dirname "$OUT_ZIP")"

WORK="$(mktemp -d "${TMPDIR:-/tmp}/mqm-template.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT
APPIMG="$WORK/$APP_NAME"
mkdir -p "$APPIMG/app" "$APPIMG/jre"

if [[ -z "$JRE_ZIP" ]]; then
  CACHE_DIR="${MQM_WINDOWS_JRE_CACHE_DIR:-$HOME/Library/Caches/mq-mebaysanization/windows-jre}"
  mkdir -p "$CACHE_DIR"
  METADATA="$WORK/adoptium.json"
  API_URL="https://api.adoptium.net/v3/assets/latest/21/hotspot?architecture=x64&heap_size=normal&image_type=jre&os=windows"

  echo "==> Resolving latest Eclipse Temurin 21 Windows x64 JRE..."
  curl -fsSL "$API_URL" -o "$METADATA"
  JRE_URL="$(plutil -extract '0.binary.package.link' raw -o - "$METADATA")"
  JRE_SHA256="$(plutil -extract '0.binary.package.checksum' raw -o - "$METADATA")"
  JRE_FILE_NAME="$(basename "$JRE_URL")"
  JRE_ZIP="$CACHE_DIR/$JRE_FILE_NAME"

  if [[ "$REFRESH_JRE" == "1" || ! -f "$JRE_ZIP" ]] ||
     [[ "$(shasum -a 256 "$JRE_ZIP" | awk '{print $1}')" != "$JRE_SHA256" ]]; then
    echo "==> Downloading and verifying $JRE_FILE_NAME..."
    DOWNLOAD="$WORK/$JRE_FILE_NAME"
    curl -fL --retry 3 --output "$DOWNLOAD" "$JRE_URL"
    ACTUAL_SHA256="$(shasum -a 256 "$DOWNLOAD" | awk '{print $1}')"
    [[ "$ACTUAL_SHA256" == "$JRE_SHA256" ]] ||
      die "Temurin checksum mismatch: expected $JRE_SHA256, got $ACTUAL_SHA256."
    mv "$DOWNLOAD" "$JRE_ZIP"
  else
    echo "==> Using verified cached Windows JRE: $JRE_ZIP"
  fi
fi

[[ -f "$JRE_ZIP" ]] || die "Windows JRE zip not found: $JRE_ZIP"

echo "==> Unpacking Windows JRE..."
unzip -q "$JRE_ZIP" -d "$WORK/jre-contents"
JRE_SOURCE="$(
  find "$WORK/jre-contents" -mindepth 1 -maxdepth 1 -type d -print |
    head -1
)"
[[ -n "$JRE_SOURCE" && -f "$JRE_SOURCE/bin/java.exe" ]] ||
  die "The supplied archive is not a Windows JRE zip with bin/java.exe."
cp -R "$JRE_SOURCE/" "$APPIMG/jre/"

echo "==> Extracting Spring Boot fast-start layout..."
java -Djarmode=tools -jar "$FAT_JAR" extract --destination "$WORK/extract" >/dev/null
cp "$WORK/extract/$NEW_JAR" "$APPIMG/app/"
cp -R "$WORK/extract/lib" "$APPIMG/app/lib"

echo "==> Cross-compiling Windows launcher..."
LAUNCHER_SOURCE="$WORK/windows-launcher"
mkdir -p "$LAUNCHER_SOURCE"
cp "$PROJECT_DIR/scripts/windows-launcher/go.mod" \
   "$PROJECT_DIR/scripts/windows-launcher/main.go" "$LAUNCHER_SOURCE/"
(
  cd "$LAUNCHER_SOURCE"
  go run "github.com/tc-hib/go-winres@$GO_WINRES_VERSION" simply \
    --arch amd64 \
    --out rsrc \
    --manifest cli \
    --product-version "$NEW_VER.0" \
    --file-version "$NEW_VER.0" \
    --file-description "MQ mebaysanization Windows launcher" \
    --product-name "MQ mebaysanization" \
    --original-filename "$APP_NAME.exe" \
    --icon "$PROJECT_DIR/scripts/app-icon.ico"
  CGO_ENABLED=0 GOOS=windows GOARCH=amd64 go build -trimpath \
    -ldflags "-s -w -X main.jarName=$NEW_JAR -X main.appVersion=$NEW_VER" \
    -o "$APPIMG/$APP_NAME.exe" .
)

LAUNCHER="$APPIMG/$APP_NAME.exe"
MAGIC="$(od -An -tx1 -N2 "$LAUNCHER" | tr -d ' \n')"
[[ "$MAGIC" == "4d5a" ]] ||
  die "Cross-compiled launcher does not have an MZ/PE header: $LAUNCHER"
file "$LAUNCHER" | grep -Eqi 'PE32\+|PE32' ||
  die "Cross-compiled launcher is not recognised as a Windows PE executable."
RESOURCE_CHECK="$WORK/launcher-resources"
(
  cd "$LAUNCHER_SOURCE"
  go run "github.com/tc-hib/go-winres@$GO_WINRES_VERSION" extract \
    --dir "$RESOURCE_CHECK" "$LAUNCHER"
)
find "$RESOURCE_CHECK" -maxdepth 1 -type f -iname '*.ico' -print -quit |
  grep -F '.' >/dev/null ||
  die "Windows launcher was generated without the repository icon."

cat > "$APPIMG/Baslat-yedek.bat" <<'BAT'
@echo off
REM MQ mebaysanization Windows launcher. The bundled Go .exe also applies this setting.
setlocal
if not defined MQMANAGER_DATA_DIR (
  if exist "%~dp0data\" (
    set "MQMANAGER_DATA_DIR=%~dp0data"
  ) else (
    set "MQMANAGER_DATA_DIR=%LOCALAPPDATA%\MQmebaysanization\data"
  )
)
if not exist "%MQMANAGER_DATA_DIR%" mkdir "%MQMANAGER_DATA_DIR%" 2>nul
"%~dp0MQ mebaysanization.exe" %*
echo.
echo ============================================================
echo  Uygulama kapandi. Yukarida hata varsa oku.
echo  Veri klasoru: %MQMANAGER_DATA_DIR%
echo ============================================================
pause
BAT

cat > "$APPIMG/OKU.txt" <<EOF
MQ mebaysanization $NEW_VER - Windows

1. BASLAT.bat veya Baslat-yedek.bat dosyasini cift tiklayin.
2. "MQ mebaysanization.exe" dosyasini tek basina kopyalamayin; app/ ve jre/ klasorleri yaninda
   kalmalidir.
3. Uygulama acildiginda http://localhost:48080 adresine gidin.
4. Yaninda bir data klasoru varsa baglanti verileri ondan okunur/yazilir. Yoksa
   %LOCALAPPDATA%\\MQmebaysanization\\data kullanilir.

Bu paket IBM MQ istemcisini icerir ve yalnizca organizasyon ici kullanim icin tasarlanmistir.
EOF

cp "$APPIMG/Baslat-yedek.bat" "$APPIMG/BASLAT.bat"

rm -f "$OUT_ZIP"
(
  cd "$WORK"
  zip -q -r -X "$OUT_ZIP" "$APP_NAME" -x '*.DS_Store'
)

unzip -Z1 "$OUT_ZIP" | grep -F "$APP_NAME/$APP_NAME.exe" >/dev/null ||
  die "Generated zip does not contain the Windows executable."
unzip -Z1 "$OUT_ZIP" | grep -F "$APP_NAME/jre/bin/java.exe" >/dev/null ||
  die "Generated zip does not contain the bundled Windows JRE."

echo
echo "Generated portable Windows template without a prior template:"
echo "  $OUT_ZIP"
echo "Executable inside: $APP_NAME/$APP_NAME.exe"
echo "Bundled JRE       : $JRE_ZIP"
