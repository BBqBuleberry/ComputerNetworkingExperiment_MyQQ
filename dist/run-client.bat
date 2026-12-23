@echo off
setlocal
cd /d "%~dp0"
set "JAVA_EXE=java"
if exist "%~dp0runtime\bin\java.exe" set "JAVA_EXE=%~dp0runtime\bin\java.exe"
"%JAVA_EXE%" -jar "%~dp0myqq-client.jar" %*
if errorlevel 1 (
  echo.
  echo MyQQ client could not start. Check Java and the message above.
  pause
)
endlocal
