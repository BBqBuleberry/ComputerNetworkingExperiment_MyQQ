@echo off
setlocal
cd /d "%~dp0"
set "JAVA_EXE=java"
if exist "%~dp0runtime\bin\java.exe" set "JAVA_EXE=%~dp0runtime\bin\java.exe"
"%JAVA_EXE%" -jar "%~dp0myqq-p2p.jar" %*
if errorlevel 1 (
  echo.
  echo MyQQ could not start. Install Java 8 or newer, or use the portable package.
  pause
)
endlocal
