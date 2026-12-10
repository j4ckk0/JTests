@echo off
rem JTests' own externals, called by scripts\windows\setup.bat once the devkit's are deployed (EXT, DL, FORCE, CURL,
rem AUTH and externals.conf's keys at hand): Playwright's driver, unpacked from the jar externals.conf names
rem (PLAYWRIGHT_DRIVER), and the Chromium it drives, installed by that driver with the project's own Node.js - both
rem under external\playwright, never in the user's profile. Then what the distributions carry, in external\dist\:
rem Node.js for each platform, and with --model llama.cpp for each platform and the model, checked against
rem MODEL_SHA256. The twin of scripts/linux/setup.local.sh.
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

rem what the distributions carry, in external\dist\: each platform's Node.js; with --model, llama.cpp and the model
set "DIST=%EXT%\dist"
if not exist "%DIST%" mkdir "%DIST%"
call :keep node-linux.tar.gz "%NODE_LINUX%" || exit /b 1
call :keep node-windows.zip "%NODE_WINDOWS%" || exit /b 1
set "WITH_MODEL=0"
for %%a in (%*) do if /i "%%~a"=="--model" set "WITH_MODEL=1"
if "%WITH_MODEL%"=="0" exit /b 0
call :keep llm-linux.tar.gz "%LLM_LINUX%" || exit /b 1
call :keep llm-windows.zip "%LLM_WINDOWS%" || exit /b 1
rem the licences, each under its own name: several are named LICENSE where they come from
"%CURL%" -fsSL -o "%DIST%\llm-LICENSE" "%LLM_LICENSE%" || exit /b 1
"%CURL%" -fsSL -o "%DIST%\llm-LICENSE-cpp-httplib" "%LLM_LICENSE_HTTPLIB%" || exit /b 1
"%CURL%" -fsSL -o "%DIST%\llm-LICENSE-jsonhpp" "%LLM_LICENSE_JSON%" || exit /b 1
"%CURL%" -fsSL -o "%DIST%\llm-LICENSE-BoringSSL" "%LLM_LICENSE_BORINGSSL%" || exit /b 1
"%CURL%" -fsSL -o "%DIST%\model-LICENSE" "%MODEL_LICENSE%" || exit /b 1
call :keep model.gguf "%MODEL%" || exit /b 1
set "HASH="
for /f "skip=1 delims=" %%h in ('certutil -hashfile "%DIST%\model.gguf" SHA256 ^| findstr /v /c:"CertUtil"') do if not defined HASH set "HASH=%%h"
set "HASH=!HASH: =!"
if /i not "!HASH!"=="%MODEL_SHA256%" (
  echo %DIST%\model.gguf is not the model externals.conf names ^(MODEL_SHA256^) 1>&2
  del "%DIST%\model.gguf"
  exit /b 1
)
echo == the model checked (SHA-256)
exit /b 0

rem ---- keep <name> <URL>: the download under that name in external\dist\, unless it came from that URL already
:keep
set "KEEP_STAMP="
if exist "%EXT%\.dist-%~1.url" set /p KEEP_STAMP=<"%EXT%\.dist-%~1.url"
if exist "%DIST%\%~1" if "%FORCE%"=="0" if "!KEEP_STAMP!"=="%~2" (
  echo == %DIST%\%~1 present
  exit /b 0
)
for %%f in ("%~2") do set "KEEP_NAME=%%~nxf"
set "KEEP_SRC=%~2"
if defined MIRROR set "KEEP_SRC=%MIRROR%/!KEEP_NAME!"
if not exist "%DL%\!KEEP_NAME!" (
  echo == downloading !KEEP_NAME!
  "%CURL%" -fL !AUTH! -o "%DL%\!KEEP_NAME!.part" "!KEEP_SRC!" || exit /b 1
  move /y "%DL%\!KEEP_NAME!.part" "%DL%\!KEEP_NAME!" >nul || exit /b 1
)
copy /y "%DL%\!KEEP_NAME!" "%DIST%\%~1" >nul || exit /b 1
>"%EXT%\.dist-%~1.url" echo %~2
echo == %DIST%\%~1 deployed
exit /b 0
