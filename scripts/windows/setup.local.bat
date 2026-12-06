@echo off
rem JTests' own externals, called by scripts\windows\setup.bat once the devkit's are deployed (EXT, DL, FORCE, CURL,
rem AUTH and externals.conf's keys at hand): Playwright's driver, unpacked from the jar externals.conf names
rem (PLAYWRIGHT_DRIVER), and the Chromium it drives, installed by that driver with the project's own Node.js - both
rem under external\playwright, never in the user's profile. The twin of scripts/linux/setup.local.sh.
setlocal EnableDelayedExpansion
set "PW=%EXT%\playwright"
for %%f in ("%PLAYWRIGHT_DRIVER%") do set "PW_JAR=%%~nxf"
set "PW_SRC=%PLAYWRIGHT_DRIVER%"
if defined MIRROR set "PW_SRC=%MIRROR%/%PW_JAR%"
if not defined CURL set "CURL=curl"

set "PW_STAMP="
if exist "%EXT%\.playwright.url" set /p PW_STAMP=<"%EXT%\.playwright.url"
if exist "%PW%\package\cli.js" if "%FORCE%"=="0" if "!PW_STAMP!"=="%PLAYWRIGHT_DRIVER%" (
  echo == %PW%\package present
  goto browsers
)
if not exist "%DL%\%PW_JAR%" (
  echo == downloading %PW_JAR% from !PW_SRC!
  "%CURL%" -fL !AUTH! -o "%DL%\%PW_JAR%.part" "!PW_SRC!" || exit /b 1
  move /y "%DL%\%PW_JAR%.part" "%DL%\%PW_JAR%" >nul || exit /b 1
)
if exist "%PW%\package" rmdir /s /q "%PW%\package"
if exist "%EXT%\playwright-unzip" rmdir /s /q "%EXT%\playwright-unzip"
mkdir "%EXT%\playwright-unzip"
rem the tar of Windows 10 and later reads a jar, a zip
tar -xf "%DL%\%PW_JAR%" -C "%EXT%\playwright-unzip" driver/package || exit /b 1
if not exist "%PW%" mkdir "%PW%"
move "%EXT%\playwright-unzip\driver\package" "%PW%\package" >nul || exit /b 1
rmdir /s /q "%EXT%\playwright-unzip"
>"%EXT%\.playwright.url" echo %PLAYWRIGHT_DRIVER%
echo == %PW%\package deployed

:browsers
rem Chromium alone, of the revision this driver expects: the driver's own install, which skips what is already there
set "PLAYWRIGHT_BROWSERS_PATH=%CD%\%PW%\browsers"
"%EXT%\node\node.exe" "%PW%\package\cli.js" install chromium || exit /b 1
echo == %PW%\browsers ready
exit /b 0
