@echo off
setlocal
cd /d "%~dp0"
powershell.exe -NoLogo -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0scripts\Demo.ps1" -Action Start
if errorlevel 1 (
  echo.
  echo Startup failed. Check that Java 17+ and MySQL Server 8 are installed.
  pause
  exit /b 1
)
