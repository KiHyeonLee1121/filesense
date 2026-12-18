@echo off
cd /d "%~dp0"
if exist "runtime\bin\javaw.exe" (
    start "" "runtime\bin\javaw.exe" -cp "dist/FileSense.jar;lib/*" filesense.App
    exit /b
)
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0run.ps1"
if errorlevel 1 pause
