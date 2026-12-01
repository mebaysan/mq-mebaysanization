# Generates a Windows-native executable package for MQ mebaysanization.
#
# Run this on Windows. jpackage can only create a Windows executable while it is running on Windows.
# By default it produces a portable app-image: an .exe plus the bundled JRE and application files,
# then packages the whole image into dist\MQ-mebaysanization-<version>-win.zip. Use -Type exe to
# produce one installer .exe instead (requires WiX Toolset); use -Type msi for an MSI installer.
#
# The script reuses package-windows.ps1 for the real packaging work. It adds repository-aware defaults:
#   - uses -Jar when supplied;
#   - otherwise finds the newest target\mq-mebaysanization-*.jar;
#   - otherwise runs "mvn clean package" automatically when Maven is available;
#   - verifies Java and jpackage are available before doing any work;
#   - verifies that the expected .exe was actually produced.
#
# Examples:
#   powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\generate-windows-exe.ps1
#   powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\generate-windows-exe.ps1 -BuildJar
#   powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\generate-windows-exe.ps1 -Type exe
#
# The portable folder/zip must remain together: the .exe uses the JRE and app directory next to it.
# Copy the zip, unzip it, and launch MQ mebaysanization.exe (or BASLAT.bat on a locked-down VDI).

[CmdletBinding()]
param(
  [string]$Jar = "",
  [switch]$BuildJar,
  [ValidateSet("app-image", "msi", "exe")]
  [string]$Type = "app-image",
  [string]$Icon = (Join-Path $PSScriptRoot "app-icon.ico")
)

$ErrorActionPreference = "Stop"
$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$PackageScript = Join-Path $PSScriptRoot "package-windows.ps1"
$AppName = "MQ mebaysanization"

function Assert-Windows {
  if ([System.Environment]::OSVersion.Platform -ne [System.PlatformID]::Win32NT) {
    throw "jpackage cannot create a Windows executable on this OS. Run this script on Windows."
  }
}

function Assert-Java21 {
  if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
    throw "java was not found. Install JDK 21 and put its bin directory on PATH."
  }
  if (-not (Get-Command jpackage -ErrorAction SilentlyContinue)) {
    throw "jpackage was not found. Install a JDK 21 (not only a JRE) and put its bin directory on PATH."
  }

  $javaOutput = & java -XshowSettings:properties -version 2>&1
  if ($LASTEXITCODE -ne 0) {
    throw "Could not run java -version."
  }

  $javaMajor = $null
  foreach ($line in $javaOutput) {
    $match = [regex]::Match([string]$line,
      'java\.specification\.version\s*=\s*"?([0-9]+)')
    if ($match.Success) {
      $javaMajor = [int]$match.Groups[1].Value
      break
    }
  }
  if ($null -eq $javaMajor) {
    throw "Could not determine the Java version selected by PATH."
  }
  if ($javaMajor -lt 21) {
    throw "JDK 21 or newer is required; PATH currently selects Java $javaMajor."
  }

  & jpackage --version | Out-Null
  if ($LASTEXITCODE -ne 0) {
    throw "Could not run jpackage. Confirm that PATH selects a complete JDK 21 installation."
  }
  Write-Host "Using Java $javaMajor and jpackage."
}

function Find-FatJar {
  $searchDirs = @(
    (Join-Path $RepoRoot "target"),
    $PSScriptRoot,
    (Get-Location).Path
  ) | Select-Object -Unique

  foreach ($directory in $searchDirs) {
    if (-not (Test-Path -LiteralPath $directory)) {
      continue
    }
    $candidate = Get-ChildItem -LiteralPath $directory `
      -Filter "mq-mebaysanization-*.jar" -File |
      Where-Object { $_.Name -notlike "*-original.jar" } |
      Sort-Object LastWriteTimeUtc -Descending |
      Select-Object -First 1
    if ($null -ne $candidate) {
      return $candidate.FullName
    }
  }
  return $null
}

Assert-Windows
Assert-Java21

if ($BuildJar) {
  if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) {
    throw "Maven was not found. Install Maven 3.9+ or omit -BuildJar and provide -Jar <path>."
  }
  Write-Host "Building the fat JAR..."
  Push-Location $RepoRoot
  try {
    & mvn clean package
    if ($LASTEXITCODE -ne 0) {
      throw "mvn clean package failed (exit $LASTEXITCODE)."
    }
  } finally {
    Pop-Location
  }
  $Jar = ""
}

if (-not [string]::IsNullOrWhiteSpace($Jar)) {
  if (-not (Test-Path -LiteralPath $Jar -PathType Leaf)) {
    throw "JAR not found: $Jar"
  }
  $Jar = (Resolve-Path -LiteralPath $Jar).Path
} else {
  $Jar = Find-FatJar
  if ([string]::IsNullOrWhiteSpace($Jar) -and
      (Get-Command mvn -ErrorAction SilentlyContinue)) {
    Write-Host "No fat JAR found; building one with Maven..."
    Push-Location $RepoRoot
    try {
      & mvn clean package
      if ($LASTEXITCODE -ne 0) {
        throw "mvn clean package failed (exit $LASTEXITCODE)."
      }
    } finally {
      Pop-Location
    }
    $Jar = Find-FatJar
  }
}

if ([string]::IsNullOrWhiteSpace($Jar)) {
  throw ("Fat JAR not found. Pass -Jar <path>, run with -BuildJar, or copy " +
         "mq-mebaysanization-<version>.jar into scripts\.")
}
if (-not (Test-Path -LiteralPath $PackageScript -PathType Leaf)) {
  throw "Packaging script not found: $PackageScript"
}

Write-Host ""
Write-Host "JAR      : $Jar"
Write-Host "Type     : $Type"
Write-Host "Icon     : $Icon"
Write-Host ""

$packageParameters = @{
  Jar = $Jar
  Type = $Type
  Icon = $Icon
}
& $PackageScript @packageParameters

$DistDir = Join-Path $PSScriptRoot "dist"
if ($Type -eq "app-image") {
  $Exe = Join-Path (Join-Path $DistDir $AppName) "$AppName.exe"
  if (-not (Test-Path -LiteralPath $Exe -PathType Leaf)) {
    throw "Packaging finished but the expected executable was not created: $Exe"
  }
  $Zip = Get-ChildItem -LiteralPath $DistDir -Filter "MQ-mebaysanization-*-win.zip" -File |
    Sort-Object LastWriteTimeUtc -Descending |
    Select-Object -First 1

  Write-Host ""
  Write-Host "Windows executable: $Exe"
  if ($null -ne $Zip) {
    Write-Host "Portable hand-off : $($Zip.FullName)"
  }
  Write-Host "Keep the .exe together with the app/ and runtime/ folders beside it."
  Write-Host "For the VDI, distribute the zip and launch BASLAT.bat after extraction."
} elseif ($Type -eq "exe") {
  $Installer = Get-ChildItem -LiteralPath $DistDir -Filter "*.exe" -File |
    Sort-Object LastWriteTimeUtc -Descending |
    Select-Object -First 1
  if ($null -eq $Installer) {
    throw "jpackage reported success but no installer .exe was found in $DistDir."
  }
  Write-Host ""
  Write-Host "Windows installer: $($Installer.FullName)"
} else {
  $Installer = Get-ChildItem -LiteralPath $DistDir -Filter "*.msi" -File |
    Sort-Object LastWriteTimeUtc -Descending |
    Select-Object -First 1
  if ($null -eq $Installer) {
    throw "jpackage reported success but no MSI was found in $DistDir."
  }
  Write-Host ""
  Write-Host "Windows MSI: $($Installer.FullName)"
}
