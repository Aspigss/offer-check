@echo off
setlocal
cd /d "%~dp0"
powershell.exe -NoLogo -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0scripts\Demo.ps1" -Action Stop
if errorlevel 1 (
  pause
  exit /b 1
)
