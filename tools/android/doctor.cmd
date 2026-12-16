@echo off
rem Runs doctor.ps1 regardless of the PowerShell execution policy (ASCII only: cmd.exe reads this file in the OEM code page)
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0doctor.ps1" %*
exit /b %ERRORLEVEL%
