@echo off
REM ============================================================================
REM  Double-click this on the VDI (Windows) to build the self-contained app.
REM
REM  It runs generate-windows-exe.ps1, which finds (or builds) the fat JAR,
REM  extracts it, trains a CDS archive and calls jpackage, producing:
REM       dist\MQ-mebaysanization-<version>-win.zip
REM  Unzip that anywhere and double-click the .exe inside.
REM
REM  Needs: JDK 21 with jpackage on PATH. Maven is only needed when a fat JAR is
REM  not already in target\ and the script must build it. Pass options through:
REM       build-windows-app.bat -BuildJar
REM       build-windows-app.bat -Type exe
REM       build-windows-app.bat -Type msi
REM ============================================================================
setlocal
cd /d "%~dp0"

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0generate-windows-exe.ps1" %*
set "RC=%ERRORLEVEL%"

echo.
echo ============================================================
if "%RC%"=="0" (
  echo  DONE. Output is in the  dist\  folder next to this file.
) else (
  echo  FAILED (exit %RC%). Read the messages above -- usually JDK 21
  echo  or jpackage is missing from PATH, or the JAR could not be built.
)
echo ============================================================
echo.
pause
