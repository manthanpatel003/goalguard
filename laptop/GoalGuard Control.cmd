@echo off
rem Opens GoalGuard Control, the page for changing your limits. It runs only on this computer.
setlocal
pushd "%~dp0control" || goto nofolder

rem Python's own launcher first, then a python on the PATH. Each must really run and be new enough: a launcher can be
rem left behind without any Python, and Windows calls its shortcut to the Microsoft Store python too.
set "PY="
py -3 -c "import sys; sys.exit(0 if sys.version_info >= (3, 9) else 1)" >nul 2>nul
if not errorlevel 1 set "PY=py -3"
if defined PY goto run
python -c "import sys; sys.exit(0 if sys.version_info >= (3, 9) else 1)" >nul 2>nul
if not errorlevel 1 set "PY=python"
if defined PY goto run

echo GoalGuard Control needs Python 3.9 or newer, and found none on this computer.
echo Get it from https://www.python.org/downloads/ and start this file again.
popd
pause
exit /b 1

:run
%PY% goalguard_control.py %*
set "CODE=%errorlevel%"
popd
if not "%CODE%"=="0" pause
exit /b %CODE%

:nofolder
echo The "control" folder that belongs next to this file is missing. Unzip GoalGuard Control again.
pause
exit /b 1
