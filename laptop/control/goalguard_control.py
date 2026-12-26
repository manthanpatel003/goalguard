#!/usr/bin/env python3
"""GoalGuard Control: a page on this computer for the GoalGuard app on a phone connected by USB.

It runs only on this computer (127.0.0.1). There is no account and no cloud, and nothing leaves the cable: the page
talks to this small server, and the server talks to the phone through Android's adb.

Needs Python 3.9 or newer and adb (Android platform-tools). No other packages.

    python goalguard_control.py            open the page
    python goalguard_control.py --demo     try the page without a phone
"""
from __future__ import annotations

import argparse
import base64
import json
import os
import re
import secrets
import shutil
import subprocess
import sys
import threading
import time
import webbrowser
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit

VERSION = "0.5.0"
PACKAGE = "com.goalguard.app"
RECEIVER = PACKAGE + "/.LaptopReceiver"
ADMIN = PACKAGE + "/.AdminReceiver"
DEFAULT_PORT = 4747
HERE = Path(__file__).resolve().parent
WEB = HERE / "web"
SETTINGS = HERE / "settings.json"
MESSAGE_MAX = 2000
DEFAULT_FILTER = "family.cloudflare-dns.com"
# The filter service's own harmless page for checking that adult websites are refused.
FILTER_TEST_HOST = "nudity.testcategory.com"
DEMO_STAGES = ("ready", "no_adb", "no_phone", "unauthorized", "offline", "choose", "not_installed", "no_answer", "old_app")
STATIC = {
    "/app.css": "text/css; charset=utf-8",
    "/tokens.css": "text/css; charset=utf-8",
    "/app.js": "text/javascript; charset=utf-8",
    "/mark.svg": "image/svg+xml",
}


class Problem(Exception):
    """Something the owner can read and act on."""


def limits_problem(daily: int, session: int, rest: int) -> str | None:
    """The same rules as the phone, so a mistake is caught before anything is sent."""
    if not 1 <= daily <= 1440:
        return "Daily limit must be 1 to 1440 minutes"
    if not 1 <= session <= daily:
        return "One session must be 1 minute up to the daily limit"
    if not 1 <= rest <= 720:
        return "The break must be 1 to 720 minutes"
    return None


def find_adb(explicit: str | None = None) -> str | None:
    """Looks in the usual places. The first one that exists wins."""
    exe = "adb.exe" if os.name == "nt" else "adb"
    places: list[str | Path | None] = [explicit, os.environ.get("GOALGUARD_ADB"), read_settings().get("adb")]
    for name in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        if os.environ.get(name):
            places.append(Path(os.environ[name]) / "platform-tools" / exe)
    places.append(HERE / "platform-tools" / exe)
    places.append(shutil.which("adb"))
    home = Path.home()
    places += [
        home / "AppData/Local/Android/Sdk/platform-tools" / exe,
        home / "Library/Android/sdk/platform-tools" / exe,
        home / "Android/Sdk/platform-tools" / exe,
    ]
    for place in places:
        if place and Path(place).is_file():
            return str(place)
    return None


def read_settings() -> dict:
    try:
        return json.loads(SETTINGS.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}


def parse_devices(text: str) -> list[dict]:
    """Reads the answer of "adb devices -l"."""
    found = []
    for line in text.splitlines():
        parts = line.split()
        if len(parts) < 2 or line.startswith(("List of", "*", "adb")):
            continue
        state = "no permissions" if parts[1] == "no" else parts[1]
        model = next((p[6:].replace("_", " ") for p in parts[2:] if p.startswith("model:")), "")
        found.append({"serial": parts[0], "state": state, "model": model})
    return found


def parse_answer(output: str) -> str | None:
    """GoalGuard answers a command as the broadcast's result: ... data="the answer". None if it did not answer."""
    match = re.search(r'data="(.*)"', output, re.S)
    return match.group(1) if match else None


def encode_message(text: str) -> str:
    """URL-safe base64, so quotes, new lines and other alphabets survive the command line."""
    text = text.strip()
    if not text or len(text) > MESSAGE_MAX or "\x00" in text:
        raise Problem("The reminder must be 1 to %d characters" % MESSAGE_MAX)
    return base64.urlsafe_b64encode(text.encode("utf-8")).decode("ascii")


def read_filter_test(blocked_ping: str, control_ping: str) -> dict:
    """Decides from two lookups on the phone whether the filter refuses adult websites."""
    def address(out: str) -> str | None:
        match = re.search(r"\(([0-9a-fA-F:.]+)\)", out)
        return match.group(1) if match else None

    control = address(control_ping)
    if control is None:
        return {"result": "unknown", "text": "The phone has no internet right now, so the filter can't be checked."}
    blocked = address(blocked_ping)
    # The filter answers "nowhere" (0.0.0.0) for a blocked name. Android's ping shows that as this phone itself.
    if blocked is None or blocked in ("0.0.0.0", "::", "127.0.0.1", "::1"):
        return {"result": "blocked", "text": "Working. The phone refused the filter's test page for adult websites."}
    return {"result": "open", "text": "Not blocking. The phone could reach the filter's test page for adult websites."}


class Adb:
    """Runs adb and returns what it printed. [run] can be swapped out in tests."""

    def __init__(self, path: str, run=subprocess.run):
        self.path = path
        self.run = run

    def call(self, *args: str, serial: str | None = None, timeout: float = 20) -> str:
        command = [self.path] + (["-s", serial] if serial else []) + list(args)
        options = {}
        if os.name == "nt":
            options["creationflags"] = 0x08000000  # No console window flashing up.
        try:
            done = self.run(command, capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=timeout, **options)
        except subprocess.TimeoutExpired:
            return ""
        except OSError as error:
            raise Problem("adb could not be started: %s" % error)
        return (done.stdout or "") + (done.stderr or "")


class Phone:
    """Everything the page can ask of the phone. Each method is one or two adb commands."""

    def __init__(self, adb: Adb | None, serial: str | None = None):
        self.adb = adb
        self.serial = serial
        self.lock = threading.Lock()
        self.week: list | None = None
        self.week_at = 0.0
        self.week_serial: str | None = None

    # Reading

    def devices(self) -> list[dict]:
        return parse_devices(self.adb.call("devices", "-l", timeout=10))

    def send(self, serial: str, action: str, *extras: str) -> str | None:
        # -f 32 also reaches GoalGuard if Android had stopped it.
        return parse_answer(self.adb.call(
            "shell", "am", "broadcast", "-f", "32", "-n", RECEIVER, "-a", PACKAGE + "." + action, *extras, serial=serial,
        ))

    def installed(self, serial: str) -> bool:
        return "package:" in self.adb.call("shell", "pm", "path", PACKAGE, serial=serial)

    def status(self, serial: str) -> dict | None:
        """The phone's own account of itself, or None if GoalGuard did not answer."""
        stale = self.week is None or self.week_serial != serial or time.time() - self.week_at > 300
        answer = self.send(serial, "STATUS", *(["--ez", "week", "true"] if stale else []))
        if answer is None:
            return None
        if not answer.startswith("{"):
            raise Problem("The GoalGuard on this phone is too old for this page. Install the newest version.")
        phone = json.loads(answer)
        if phone.get("week") is not None:
            self.week, self.week_at, self.week_serial = phone["week"], time.time(), serial
        else:
            phone["week"] = self.week
        return phone

    def snapshot(self) -> dict:
        """One picture of where things stand, including which step of connecting comes next."""
        state = {"version": VERSION, "stage": "no_adb", "adb": self.adb.path if self.adb else None, "devices": [], "serial": None,
                 "phone": None, "apk": apk_path() is not None, "demo": False}
        if self.adb is None:
            return state
        with self.lock:
            devices = self.devices()
            state["devices"] = devices
            ready = [d["serial"] for d in devices if d["state"] == "device"]
            chosen = self.serial if self.serial in ready else (ready[0] if len(ready) == 1 else None)
            state["serial"] = chosen
            if not devices:
                state["stage"] = "no_phone"
            elif not ready:
                state["stage"] = "unauthorized" if any(d["state"] == "unauthorized" for d in devices) else "offline"
            elif chosen is None:
                state["stage"] = "choose"
            else:
                try:
                    phone = self.status(chosen)
                except Problem as problem:
                    state["stage"], state["problem"] = "old_app", str(problem)
                    return state
                if phone is None:
                    state["stage"] = "no_answer" if self.installed(chosen) else "not_installed"
                else:
                    state["stage"], state["phone"] = "ready", phone
        return state

    # Changing

    def _ready(self) -> str:
        ready = [d["serial"] for d in self.devices() if d["state"] == "device"]
        chosen = self.serial if self.serial in ready else (ready[0] if len(ready) == 1 else None)
        if chosen is None:
            raise Problem("No phone is connected. Plug it in and unlock it.")
        return chosen

    def _command(self, action: str, *extras: str) -> str:
        answer = self.send(self._ready(), action, *extras)
        if answer is None:
            raise Problem("GoalGuard did not answer. Unlock the phone and check the cable.")
        if answer.startswith("error:"):
            raise Problem(answer[6:].strip())
        return answer

    def set_limits(self, daily: int, session: int, rest: int) -> str:
        problem = limits_problem(daily, session, rest)
        if problem:
            raise Problem(problem)
        with self.lock:
            return self._command("LIMITS", "--ei", "daily", str(daily), "--ei", "session", str(session), "--ei", "break", str(rest))

    def set_message(self, text: str) -> str:
        encoded = encode_message(text)
        with self.lock:
            return self._command("MESSAGE", "--es", "text64", encoded)

    def set_filter(self, on: bool) -> str:
        with self.lock:
            serial = self._ready()
            if on:
                # The screen lock needs GoalGuard to be a device admin, and the filter needs one setting. Turning the
                # filter off takes the setting back and leaves the screen lock as it is.
                self.adb.call("shell", "dpm", "set-active-admin", "--user", "0", ADMIN, serial=serial)
                self.adb.call("shell", "pm", "grant", PACKAGE, "android.permission.WRITE_SECURE_SETTINGS", serial=serial)
                return self._command("FILTER_ON", "--es", "host", DEFAULT_FILTER)
            answer = self._command("FILTER_OFF")
            self.adb.call("shell", "pm", "revoke", PACKAGE, "android.permission.WRITE_SECURE_SETTINGS", serial=serial)
            return answer

    def test_filter(self) -> dict:
        with self.lock:
            serial = self._ready()
            blocked = self.adb.call("shell", "ping", "-c", "1", "-W", "3", FILTER_TEST_HOST, serial=serial)
            control = self.adb.call("shell", "ping", "-c", "1", "-W", "3", DEFAULT_FILTER, serial=serial)
        return read_filter_test(blocked, control)

    def choose(self, serial: str) -> None:
        if not re.fullmatch(r"[A-Za-z0-9._:-]{1,64}", serial):
            raise Problem("That is not a phone this computer can see.")
        self.serial = serial

    def install(self) -> str:
        apk = apk_path()
        if apk is None:
            raise Problem("Put the GoalGuard APK next to this program first, named GoalGuard.apk.")
        with self.lock:
            out = self.adb.call("install", "-r", "-t", str(apk), serial=self._ready(), timeout=180)
        if "Success" not in out:
            raise Problem("Android refused the install: " + (out.strip().splitlines() or ["no answer"])[-1])
        return "installed"


def apk_path() -> Path | None:
    for place in (HERE / "GoalGuard.apk", HERE.parent / "GoalGuard.apk"):
        if place.is_file():
            return place
    return None


class DemoPhone:
    """A pretend phone, for trying the page, for screenshots and for working on the design."""

    def __init__(self, stage: str = "ready"):
        self.stage = stage
        self.started = time.time()
        self.limits = {"daily": 60, "session": 5, "break": 30}
        self.message = ("You will remember none of these reels tomorrow.\n\nYou are not resting. You are hiding from the work "
                        "that changes things.\n\nPut it down. Go and build.")
        self.filter = DEFAULT_FILTER

    def snapshot(self) -> dict:
        if self.stage != "ready":
            waiting = self.stage in ("unauthorized", "offline")
            devices = [] if self.stage in ("no_adb", "no_phone") else [
                {"serial": "DEMO", "state": self.stage if waiting else "device", "model": "" if waiting else "Demo phone"}]
            if self.stage == "choose":
                devices.append({"serial": "DEMO2", "state": "device", "model": "Second phone"})
            return {"version": VERSION, "stage": self.stage, "adb": None if self.stage == "no_adb" else "demo", "devices": devices,
                    "serial": None, "phone": None, "apk": False, "demo": True, "problem": "The GoalGuard on this phone is too old for this page. Install the newest version."}
        now = int(time.time() * 1000)
        used = 17 * 60000 + int((time.time() - self.started) * 1000) % 60000
        phone = {
            "app": VERSION, "now": now, "resetHour": 3, **self.limits,
            "usedMs": used, "sessionUsedMs": 132000 + int((time.time() - self.started) * 1000) % 60000, "inUse": True,
            "block": "NONE", "breakUntil": 0, "resetAt": now + 9 * 3600000 + 40 * 60000,
            "counting": True, "watching": True, "mode": "filter" if self.filter else "basic", "filter": self.filter,
            "admin": True, "missing": [], "message": self.message, "week": [None, 38, 47, 63, 41, 52, 17], "error": None,
        }
        return {"version": VERSION, "stage": "ready", "adb": "demo", "devices": [{"serial": "DEMO", "state": "device", "model": "Demo phone"}],
                "serial": "DEMO", "phone": phone, "apk": False, "demo": True}

    def set_limits(self, daily: int, session: int, rest: int) -> str:
        problem = limits_problem(daily, session, rest)
        if problem:
            raise Problem(problem)
        self.limits = {"daily": daily, "session": session, "break": rest}
        return "saved"

    def set_message(self, text: str) -> str:
        encode_message(text)
        self.message = text.strip()
        return "saved"

    def set_filter(self, on: bool) -> str:
        self.filter = DEFAULT_FILTER if on else None
        return "saved"

    def test_filter(self) -> dict:
        return read_filter_test("PING (0.0.0.0)" if self.filter else "PING (203.0.113.5)", "PING (198.51.100.7)")

    def choose(self, serial: str) -> None:
        pass

    def install(self) -> str:
        raise Problem("This is the demo. There is no phone to install on.")


def number(body: dict, key: str) -> int:
    value = body.get(key)
    if isinstance(value, bool) or not isinstance(value, int):
        raise Problem("Minutes must be whole numbers")
    return value


def make_handler(phone, token: str, port: int):
    hosts = {"127.0.0.1:%d" % port, "localhost:%d" % port}

    class Handler(BaseHTTPRequestHandler):
        server_version = "GoalGuardControl/" + VERSION
        protocol_version = "HTTP/1.1"

        def log_message(self, *args):  # Quiet: nothing about the phone is written to the console.
            pass

        def reply(self, status: int, body: bytes, kind: str) -> None:
            self.send_response(status)
            self.send_header("Content-Type", kind)
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-Content-Type-Options", "nosniff")
            self.send_header("Referrer-Policy", "no-referrer")
            self.send_header("Content-Security-Policy", "default-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'")
            self.end_headers()
            self.wfile.write(body)

        def answer(self, data, status: int = 200) -> None:
            self.reply(status, json.dumps(data).encode("utf-8"), "application/json; charset=utf-8")

        def allowed(self, api: bool) -> bool:
            # Only this computer's own page may talk to the phone: the address must be ours, and the page must know the
            # secret made when this program started. Another website open in the browser can do neither.
            if self.headers.get("Host", "") not in hosts:
                self.answer({"error": "This page only works at http://127.0.0.1:%d" % port}, 403)
                return False
            if api and not secrets.compare_digest(self.headers.get("X-GoalGuard-Token", ""), token):
                self.answer({"error": "Reload the page"}, 403)
                return False
            return True

        def do_GET(self):
            path = urlsplit(self.path).path
            if not self.allowed(api=path.startswith("/api/")):
                return
            if path == "/api/state":
                try:
                    self.answer(phone.snapshot())
                except Problem as problem:
                    self.answer({"error": str(problem)}, 500)
            elif path == "/":
                page = (WEB / "index.html").read_text(encoding="utf-8").replace("{{token}}", token)
                self.reply(200, page.encode("utf-8"), "text/html; charset=utf-8")
            elif path in STATIC:
                self.reply(200, (WEB / path[1:]).read_bytes(), STATIC[path])
            else:
                self.answer({"error": "Not found"}, 404)

        def do_POST(self):
            path = urlsplit(self.path).path
            try:
                length = int(self.headers.get("Content-Length", "0"))
            except ValueError:
                length = -1
            if not 0 <= length <= 65536:
                self.close_connection = True
                return self.answer({"error": "Bad request"}, 400)
            # Read what was sent before answering anything, so a refused request leaves nothing behind on the connection.
            sent = self.rfile.read(length)
            if not self.allowed(api=True):
                return
            try:
                if self.headers.get("Content-Type", "").split(";")[0].strip() != "application/json":
                    raise Problem("Bad request")
                body = json.loads(sent or b"{}")
                if not isinstance(body, dict):
                    raise Problem("Bad request")
                if path == "/api/limits":
                    result = phone.set_limits(number(body, "daily"), number(body, "session"), number(body, "break"))
                elif path == "/api/message":
                    result = phone.set_message(str(body.get("text", "")))
                elif path == "/api/filter":
                    result = phone.set_filter(body.get("on") is True)
                elif path == "/api/filter/test":
                    result = phone.test_filter()
                elif path == "/api/choose":
                    result = phone.choose(str(body.get("serial", "")))
                elif path == "/api/install":
                    result = phone.install()
                else:
                    return self.answer({"error": "Not found"}, 404)
                self.answer({"ok": True, "result": result})
            except Problem as problem:
                self.answer({"error": str(problem)}, 400)
            except ValueError:
                self.answer({"error": "Bad request"}, 400)

    return Handler


def serve(phone, port: int = DEFAULT_PORT, tries: int = 10) -> tuple[ThreadingHTTPServer, str]:
    """Starts on this computer only. If the port is taken, the next ones are tried."""
    token = secrets.token_urlsafe(24)
    last: OSError | None = None
    for candidate in range(port, port + tries):
        try:
            server = ThreadingHTTPServer(("127.0.0.1", candidate), make_handler(phone, token, candidate))
            server.daemon_threads = True
            return server, token
        except OSError as error:
            last = error
    raise SystemExit("No free port from %d to %d: %s" % (port, port + tries - 1, last))


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="A page on this computer for GoalGuard on your phone. Local only.")
    parser.add_argument("--port", type=int, default=DEFAULT_PORT)
    parser.add_argument("--adb", help="where adb is, if it is not found by itself")
    parser.add_argument("--serial", help="which phone, if more than one is connected")
    parser.add_argument("--demo", nargs="?", const="ready", choices=DEMO_STAGES, metavar="STEP",
                        help="try the page without a phone; add a step of connecting to see it (%s)" % ", ".join(DEMO_STAGES))
    parser.add_argument("--no-browser", action="store_true", help="do not open the page")
    args = parser.parse_args(argv)

    if args.demo:
        phone = DemoPhone(args.demo)
    else:
        path = find_adb(args.adb)
        phone = Phone(Adb(path) if path else None, args.serial)
    server, _ = serve(phone, args.port)
    address = "http://127.0.0.1:%d/" % server.server_address[1]
    print("GoalGuard Control is open at " + address)
    print("It runs only on this computer. Close this window to stop it.")
    if not args.no_browser:
        threading.Timer(0.4, webbrowser.open, [address]).start()
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
