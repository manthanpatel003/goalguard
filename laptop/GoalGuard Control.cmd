@echo off
rem Opens GoalGuard Control, the page for changing your limits. It runs only on this computer.
cd /d "%~dp0control"
where py >nul 2>nul && (py -3 goalguard_control.py %*) || (python goalguard_control.py %*)
if errorlevel 1 pause
