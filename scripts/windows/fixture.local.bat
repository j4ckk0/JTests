@echo off
rem The small shop the project's tests drive (browser\src\test\java\org\jtools\jtests\browser\FixtureApplication.java),
rem served on its own to try JTests on with nothing leaving the computer: a login, a home page, orders, a profile, on
rem 127.0.0.1 only. The project's JDK runs it straight from its source: no build needed, only scripts\windows\setup.bat.
rem   scripts\windows\fixture.local.bat               - http://127.0.0.1:18080/
rem   scripts\windows\fixture.local.bat --port 18090
rem The twin of scripts/linux/fixture.local.sh.
setlocal
set "PROJECT=%~dp0..\.."
set "JAVA=%PROJECT%\external\jdk\bin\java.exe"
if not exist "%JAVA%" (
  echo No JDK in external\jdk: run scripts\windows\setup.bat first. 1>&2
  exit /b 1
)
"%JAVA%" "%PROJECT%\browser\src\test\java\org\jtools\jtests\browser\FixtureApplication.java" %*
