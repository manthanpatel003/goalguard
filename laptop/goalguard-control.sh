#!/bin/sh
# Opens GoalGuard Control, the page for changing your limits, on a Mac or on Linux. It runs only on this computer.
#
#     ./goalguard-control.sh            open the page
#     ./goalguard-control.sh --demo     try the page without a phone
cd "$(dirname "$0")/control" || { echo "The control folder that belongs next to this file is missing." >&2; exit 1; }
for python in python3 python; do
    if command -v "$python" >/dev/null 2>&1 && "$python" -c 'import sys; sys.exit(0 if sys.version_info >= (3, 9) else 1)' 2>/dev/null; then
        exec "$python" goalguard_control.py "$@"
    fi
done
echo "GoalGuard Control needs Python 3.9 or newer, and found none on this computer." >&2
echo "Get it from https://www.python.org/downloads/ or from your system's package manager." >&2
exit 1
