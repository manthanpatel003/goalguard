@echo off
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0goalguard.ps1" %*
if "%~1"=="" pause
