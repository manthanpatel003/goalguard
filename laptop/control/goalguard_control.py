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
import socket
import socketserver
import subprocess
import threading
import time
import webbrowser
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit

VERSION = "0.5.1"
PACKAGE = "com.goalguard.app"
RECEIVER = PACKAGE + "/.LaptopReceiver"
ADMIN = PACKAGE + "/.AdminReceiver"
# The one Android setting the website filter needs. adb gives it, and takes it back.
SECURE_SETTINGS = "android.permission.WRITE_SECURE_SETTINGS"
DEFAULT_PORT = 4747
HERE = Path(__file__).resolve().parent
WEB = HERE / "web"
SETTINGS = HERE / "settings.json"
MESSAGE_MAX = 2000
DEFAULT_FILTER = "family.cloudflare-dns.com"
# The filter service's own harmless page for checking that adult websites are refused, and an ordinary name of the same
# service that is never refused. The second shows that the phone can look names up at all.
FILTER_TEST_HOST = "nudity.testcategory.com"
FILTER_CONTROL_HOST = "one.one.one.one"
DEMO_STAGES = ("ready", "no_adb", "adb_failed", "no_phone", "unauthorized", "no_permission", "offline", "choose",
               "not_installed", "no_answer", "old_app")
STATIC = {
    "/app.css": "text/css; charset=utf-8",
    "/tokens.css": "text/css; charset=utf-8",
    "/app.js": "text/javascript; charset=utf-8",
    "/mark.svg": "image/svg+xml",
}
CONTENT_POLICY = "default-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'"
OLD_APP = "The GoalGuard on this phone is too old for this page. Install the newest version."
GRANT_REFUSED = (
    "The phone would not let this computer give GoalGuard the setting that website blocking needs. On Xiaomi, Redmi and "
    "POCO phones, turn on \"USB debugging (Security settings)\" in Developer options. On Oppo, realme and OnePlus phones, "
    "turn on \"Disable permission monitoring\" there. Then try again."
)
# What Android says when it refuses an install, and what that means for the owner.
INSTALL_PROBLEMS = (
    ("INSTALL_FAILED_UPDATE_INCOMPATIBLE",
     "The GoalGuard on this phone was signed with a different key than this APK, so Android will not put one over the "
     "other. Remove GoalGuard from the phone with the button on this page, then install it again. The limits and the "
     "reminder go back to the defaults and have to be set again."),
    ("INSTALL_FAILED_VERSION_DOWNGRADE", "The GoalGuard on this phone is newer than the APK next to this program."),
    ("INSTALL_FAILED_USER_RESTRICTED", "The phone refused an install over USB. In Developer options, turn on \"Install via USB\", then try again."),
    ("INSTALL_FAILED_INSUFFICIENT_STORAGE", "The phone does not have enough free space for GoalGuard."),
)


class Problem(Exception):
    """Something the owner can read and act on."""


class OldApp(Problem):
    """The GoalGuard on the phone does not know a command this page needs."""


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
    places: list = [explicit, os.environ.get("GOALGUARD_ADB"), read_settings().get("adb")]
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
        if isinstance(place, (str, Path)) and place and Path(place).is_file():
            return str(place)
    return None


def read_settings() -> dict:
    try:
        settings = json.loads(SETTINGS.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}
    return settings if isinstance(settings, dict) else {}


def parse_devices(text: str) -> list[dict] | None:
    """Reads the answer of "adb devices -l". None if adb did not give its list at all, so adb itself is in trouble."""
    lines = text.splitlines()
    start = next((i for i, line in enumerate(lines) if line.startswith("List of devices")), None)
    if start is None:
        return None
    found = []
    for line in lines[start + 1:]:
        parts = line.split()
        if len(parts) < 2 or line.startswith(("*", "adb")):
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
    # Counted the way the phone and the page's text box count: an emoji is two.
    if not text or len(text.encode("utf-16-le", "surrogatepass")) // 2 > MESSAGE_MAX or "\x00" in text:
        raise Problem("The reminder must be 1 to %d characters" % MESSAGE_MAX)
    return base64.urlsafe_b64encode(text.encode("utf-8")).decode("ascii")


def read_filter_test(blocked_ping: str, control_ping: str) -> dict:
    """Decides from two lookups on the phone whether the filter refuses adult websites."""
    def address(out: str) -> str | None:
        match = re.search(r"\(([0-9a-fA-F:.]+)\)", out)
        return match.group(1) if match else None

    if address(control_ping) is None:
        return {"result": "unknown", "text": "The phone has no internet right now, so website blocking can't be checked."}
    blocked = address(blocked_ping)
    # The filter answers "nowhere" (0.0.0.0) for a blocked name. Android's ping shows that as this phone itself.
    # Other filter services say the name does not exist.
    if blocked in ("0.0.0.0", "::", "127.0.0.1", "::1") or (blocked is None and re.search(r"unknown host|bad address|not known", blocked_ping, re.I)):
        return {"result": "blocked", "text": "Working. The phone refused the test page for adult websites."}
    if blocked is None:
        return {"result": "unknown", "text": "The phone did not finish the test. Try it again."}
    return {"result": "open", "text": "Not blocking. The phone could reach the test page for adult websites."}


def version_tuple(text) -> tuple:
    """"0.5.1" as (0, 5, 1), for telling an older app from a newer one."""
    return tuple(int(part) for part in re.findall(r"\d+", str(text))[:3])


def last_line(text: str, default: str = "no answer") -> str:
    lines = [line.strip() for line in text.splitlines() if line.strip()]
    return lines[-1] if lines else default


class Adb:
    """Runs adb and returns what it printed. [run] can be swapped out in tests."""

    def __init__(self, path: str, run=subprocess.run):
        self.path = path
        self.run = run

    def both(self, *args: str, serial: str | None = None, timeout: float = 20) -> tuple[str, str]:
        """What adb printed as its answer, and what it printed as complaints."""
        command = [self.path] + (["-s", serial] if serial else []) + list(args)
        # adb never gets the keyboard. Started in the background of a terminal, it would otherwise be stopped for reading it.
        options = {"stdin": subprocess.DEVNULL}
        if os.name == "nt":
            options["creationflags"] = 0x08000000  # No console window flashing up.
        try:
            done = self.run(command, capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=timeout, **options)
        except subprocess.TimeoutExpired:
            raise Problem("The phone took too long to answer. Unlock it and check the cable.") from None
        except OSError as error:
            raise Problem("adb could not be started: %s" % error) from None
        return done.stdout or "", done.stderr or ""

    def call(self, *args: str, **options) -> str:
        """Everything adb printed, complaints included. For answers a person reads, or that are searched for one word."""
        out, complaints = self.both(*args, **options)
        return out + complaints

    def out(self, *args: str, **options) -> str:
        """The answer alone. For answers this program takes apart, which a stray warning must not spoil."""
        return self.both(*args, **options)[0]


class Phone:
    """Everything the page can ask of the phone. Each method is a few adb commands."""

    def __init__(self, adb: Adb | None, serial: str | None = None):
        self.adb = adb
        self.serial = serial
        self.lock = threading.Lock()
        self.week: list | None = None
        self.week_at = 0.0
        self.week_serial: str | None = None

    # Reading

    def devices(self) -> list[dict]:
        out, complaints = self.adb.both("devices", "-l", timeout=10)
        found = parse_devices(out)
        if found is None:
            raise Problem("adb is not working on this computer. It said: " + last_line(complaints or out, "nothing"))
        return found

    def pick(self, devices: list[dict]) -> str | None:
        """The phone to talk to. A phone that was named or chosen is never swapped for another one."""
        ready = [d["serial"] for d in devices if d["state"] == "device"]
        if self.serial:
            return self.serial if self.serial in ready else None
        return ready[0] if len(ready) == 1 else None

    def send(self, serial: str, action: str, *extras: str) -> str | None:
        # -f 32 also reaches GoalGuard if Android had stopped it.
        return parse_answer(self.adb.out(
            "shell", "am", "broadcast", "-f", "32", "-n", RECEIVER, "-a", PACKAGE + "." + action, *extras, serial=serial,
        ))

    def installed(self, serial: str) -> bool:
        return "package:" in self.adb.out("shell", "pm", "path", PACKAGE, serial=serial)

    def status(self, serial: str) -> dict | None:
        """The phone's own account of itself, or None if GoalGuard did not answer."""
        if self.week_serial != serial:
            self.week, self.week_at, self.week_serial = None, 0.0, serial
        stale = self.week is None or time.time() - self.week_at > 300
        answer = self.send(serial, "STATUS", *(["--ez", "week", "true"] if stale else []))
        if answer is None:
            return None
        if answer.startswith("error:"):
            reason = answer[6:].strip()
            if reason == "unknown command":
                raise OldApp(OLD_APP)
            raise Problem("GoalGuard on the phone ran into a problem (%s). Open GoalGuard on the phone once." % reason)
        try:
            phone = json.loads(answer)
        except ValueError:
            phone = None
        if not isinstance(phone, dict):
            raise Problem("GoalGuard's answer could not be read. Open GoalGuard on the phone once.")
        if phone.get("week") is not None:
            self.week, self.week_at = phone["week"], time.time()
        else:
            phone["week"] = self.week
        return phone

    def snapshot(self) -> dict:
        """One picture of where things stand, including which step of connecting comes next."""
        state = {"version": VERSION, "stage": "no_adb", "adb": self.adb.path if self.adb else None, "devices": [], "serial": None,
                 "wanted": self.serial, "phone": None, "apk": apk_path() is not None, "demo": False, "problem": None}
        if self.adb is None:
            return state
        with self.lock:
            try:
                devices = self.devices()
            except Problem as problem:
                state["stage"], state["problem"] = "adb_failed", str(problem)
                return state
            state["devices"] = devices
            states = {d["state"] for d in devices}
            chosen = self.pick(devices)
            state["serial"] = chosen
            if not devices:
                state["stage"] = "no_phone"
            elif "device" not in states:
                state["stage"] = "unauthorized" if "unauthorized" in states else "no_permission" if "no permissions" in states else "offline"
            elif chosen is None:
                state["stage"] = "choose"
            else:
                try:
                    phone = self.status(chosen)
                    if phone is None:
                        state["stage"] = "no_answer" if self.installed(chosen) else "not_installed"
                    else:
                        state["stage"], state["phone"] = "ready", phone
                except OldApp as problem:
                    state["stage"], state["problem"] = "old_app", str(problem)
                except Problem as problem:
                    state["stage"], state["problem"] = "no_answer", str(problem)
        return state

    # Changing

    def _ready(self) -> str:
        chosen = self.pick(self.devices())
        if chosen is None:
            raise Problem("The phone you chose is not connected. Plug it in and unlock it." if self.serial else "No phone is connected. Plug it in and unlock it.")
        return chosen

    def _command(self, serial: str, action: str, *extras: str) -> str:
        answer = self.send(serial, action, *extras)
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
            return self._command(self._ready(), "LIMITS", "--ei", "daily", str(daily), "--ei", "session", str(session), "--ei", "break", str(rest))

    def set_message(self, text: str) -> str:
        encoded = encode_message(text)
        with self.lock:
            return self._command(self._ready(), "MESSAGE", "--es", "text64", encoded)

    def set_filter(self, on: bool) -> str:
        with self.lock:
            serial = self._ready()
            if not on:
                answer = self._command(serial, "FILTER_OFF")
                # Turning the filter off takes the setting back and leaves the screen lock as it is.
                self.adb.call("shell", "pm", "revoke", PACKAGE, SECURE_SETTINGS, serial=serial)
                return answer
            # The filter needs one setting, which only adb can give. Some phones refuse that until a developer switch is on.
            refused = self.adb.call("shell", "pm", "grant", PACKAGE, SECURE_SETTINGS, serial=serial)
            if "Exception" in refused or "Error" in refused:
                raise Problem(GRANT_REFUSED)
            try:
                answer = self._command(serial, "FILTER_ON", "--es", "host", DEFAULT_FILTER)
            except Problem as problem:
                raise Problem(GRANT_REFUSED if "permission is missing" in str(problem) else str(problem)) from None
            # The screen lock needs GoalGuard to be a device admin. Only once blocking is on, so a refusal above leaves nothing behind.
            admin = self.adb.call("shell", "dpm", "set-active-admin", "--user", "0", ADMIN, serial=serial)
            if "Success" not in admin:
                raise Problem("Website blocking is on, but Android did not let GoalGuard lock the screen. It said: " + last_line(admin))
            return answer

    def test_filter(self) -> dict:
        with self.lock:
            serial = self._ready()

            def lookup(host: str) -> str:
                try:
                    return self.adb.call("shell", "ping", "-c", "1", "-W", "3", host, serial=serial)
                except Problem:
                    return ""  # Too slow counts as no answer, never as a refusal.
            return read_filter_test(lookup(FILTER_TEST_HOST), lookup(FILTER_CONTROL_HOST))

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
            known = next((text for code, text in INSTALL_PROBLEMS if code in out), None)
            raise Problem(known or "Android refused the install: " + last_line(out))
        return "installed"

    def remove(self) -> str:
        """Takes GoalGuard off the phone: website blocking off, the screen lock given back, the app uninstalled."""
        with self.lock:
            serial = self._ready()
            if not self.installed(serial):
                raise Problem("GoalGuard is not on this phone.")
            try:
                phone = self.status(serial) or {}
            except Problem:
                phone = {}
            # The full lock is set up and undone with its own command, which also puts back everything it changed.
            if phone.get("mode") == "owner" or PACKAGE in self.adb.call("shell", "dpm", "list-owners", serial=serial):
                raise Problem('GoalGuard manages this phone (full lock). Undo that first, in Windows PowerShell: & ".\\GoalGuard limits.cmd" release')
            # GoalGuard puts the Private DNS setting back the way it found it. For that it needs the same permission as for
            # turning blocking on, so it is given once more in case it was taken away.
            self.adb.call("shell", "pm", "grant", PACKAGE, SECURE_SETTINGS, serial=serial)
            try:
                undone = self.send(serial, "FILTER_OFF") == "filter=off"
            except Problem:
                undone = False  # A GoalGuard that cannot answer is still removed. The check after the uninstall covers the setting.
            # Works because GoalGuard is marked test-only. Without this step Android refuses the uninstall.
            self.adb.call("shell", "dpm", "remove-active-admin", "--user", "0", ADMIN, serial=serial)
            out = self.adb.call("uninstall", PACKAGE, serial=serial, timeout=60)
            if "Success" not in out:
                raise Problem("Android would not uninstall GoalGuard. It said: " + last_line(out))
            self.week = None
            if undone:
                return "removed"  # GoalGuard put the phone's own Private DNS setting back itself. It is not touched again.
            # GoalGuard could not answer, so blocking must not stay behind without it. A setting the owner chose is theirs.
            try:
                mode = self.adb.out("shell", "settings", "get", "global", "private_dns_mode", serial=serial).strip()
                host = self.adb.out("shell", "settings", "get", "global", "private_dns_specifier", serial=serial).strip()
                if mode == "hostname" and host == DEFAULT_FILTER:
                    self.adb.call("shell", "settings", "put", "global", "private_dns_mode", "opportunistic", serial=serial)
            except Problem:
                return "removed, dns unknown"  # The app is gone all the same. The page says what to look at on the phone.
        return "removed"


def apk_path() -> Path | None:
    for place in (HERE / "GoalGuard.apk", HERE.parent / "GoalGuard.apk"):
        if place.is_file():
            return place
    return None


class DemoPhone:
    """A pretend phone, for trying the page, for screenshots and for working on the design."""

    PROBLEMS = {
        "old_app": OLD_APP,
        "adb_failed": "adb is not working on this computer. It said: cannot connect to daemon",
    }

    def __init__(self, stage: str = "ready"):
        self.stage = stage
        self.started = time.time()
        self.limits = {"daily": 60, "session": 5, "break": 10}
        self.message = ("You will remember none of these reels tomorrow.\n\nYou are not resting. You are hiding from the work "
                        "that changes things.\n\nPut it down. Go and build.")
        self.filter = DEFAULT_FILTER

    def snapshot(self) -> dict:
        if self.stage != "ready":
            waiting = self.stage in ("unauthorized", "offline", "no_permission")
            devices = [] if self.stage in ("no_adb", "adb_failed", "no_phone") else [
                {"serial": "DEMO", "state": self.stage.replace("no_permission", "no permissions") if waiting else "device", "model": "" if waiting else "Demo phone"}]
            if self.stage == "choose":
                devices.append({"serial": "DEMO2", "state": "device", "model": "Second phone"})
            return {"version": VERSION, "stage": self.stage, "adb": None if self.stage == "no_adb" else "demo", "devices": devices,
                    "serial": None, "wanted": None, "phone": None, "apk": self.stage in ("not_installed", "old_app"), "demo": True,
                    "problem": self.PROBLEMS.get(self.stage)}
        now = int(time.time() * 1000)
        used = 17 * 60000 + int((time.time() - self.started) * 1000) % 60000
        phone = {
            "app": VERSION, "now": now, "resetHour": 3, **self.limits,
            "usedMs": used, "sessionUsedMs": 132000 + int((time.time() - self.started) * 1000) % 60000, "inUse": True,
            "block": "NONE", "breakUntil": 0, "resetAt": now + 9 * 3600000 + 40 * 60000,
            "counting": True, "watching": True, "mode": "filter" if self.filter else "basic", "filter": self.filter,
            "paused": False, "admin": True, "missing": [], "message": self.message, "week": [None, 38, 47, 63, 41, 52, 17], "error": None,
        }
        return {"version": VERSION, "stage": "ready", "adb": "demo", "devices": [{"serial": "DEMO", "state": "device", "model": "Demo phone"}],
                "serial": "DEMO", "wanted": None, "phone": phone, "apk": False, "demo": True, "problem": None}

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
        if self.stage == "ready":
            raise Problem("This is the demo. There is no phone to install on.")
        self.stage = "ready"
        return "installed"

    def remove(self) -> str:
        self.stage = "not_installed"
        return "removed"


def number(body: dict, key: str) -> int:
    value = body.get(key)
    if isinstance(value, bool) or not isinstance(value, int):
        raise Problem("Minutes must be whole numbers")
    return value


def path_of(target: str) -> str:
    """The path of a request, or one that matches nothing when the request line cannot be read as an address."""
    try:
        return urlsplit(target).path
    except ValueError:
        return ""


def own_names(port: int) -> set:
    """What a browser on this computer sends as Host for this page. It leaves the port out when it is 80."""
    names = {"127.0.0.1:%d" % port, "localhost:%d" % port}
    return names | {"127.0.0.1", "localhost"} if port == 80 else names


def make_handler(phone, token: str, hosts: set):
    secret = token.encode("ascii")

    class Handler(BaseHTTPRequestHandler):
        server_version = "GoalGuardControl/" + VERSION
        protocol_version = "HTTP/1.1"

        def log_message(self, *args):  # Quiet: nothing about the phone is written to the console.
            pass

        def end_headers(self):
            # On every answer, including the ones Python writes by itself for a request it does not understand.
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-Content-Type-Options", "nosniff")
            self.send_header("Referrer-Policy", "no-referrer")
            self.send_header("Content-Security-Policy", CONTENT_POLICY)
            super().end_headers()

        def reply(self, status: int, body: bytes, kind: str) -> None:
            self.send_response(status)
            self.send_header("Content-Type", kind)
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def answer(self, data, status: int = 200) -> None:
            self.reply(status, json.dumps(data).encode("utf-8"), "application/json; charset=utf-8")

        def allowed(self, api: bool) -> bool:
            # Only this computer's own page may talk to the phone: the address must be ours, and the page must know the
            # secret made when this program started. Another website open in the browser can do neither.
            if self.headers.get("Host", "") not in hosts:
                self.answer({"error": "This page only works at http://127.0.0.1:%d" % self.server.server_address[1]}, 403)
                return False
            if api and not secrets.compare_digest(self.headers.get("X-GoalGuard-Token", "").encode("utf-8", "replace"), secret):
                self.answer({"error": "This page is from an earlier start of GoalGuard Control. Reload it."}, 403)
                return False
            return True

        def do_GET(self):
            path = path_of(self.path)
            if not self.allowed(api=path.startswith("/api/")):
                return
            if path == "/api/state":
                try:
                    state = phone.snapshot()
                except Exception as error:  # Whatever went wrong, the page gets words it can show, not a dropped connection.
                    return self.answer({"error": "GoalGuard Control ran into a problem: %s" % (str(error) or type(error).__name__)}, 500)
                self.answer(state)
            elif path == "/":
                page = (WEB / "index.html").read_text(encoding="utf-8").replace("{{token}}", token)
                self.reply(200, page.encode("utf-8"), "text/html; charset=utf-8")
            elif path in STATIC:
                self.reply(200, (WEB / path[1:]).read_bytes(), STATIC[path])
            else:
                self.answer({"error": "Not found"}, 404)

        def do_POST(self):
            path = path_of(self.path)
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
                    # Anything that is not a plain yes or no is refused, so a mistake can never turn blocking off.
                    if not isinstance(body.get("on"), bool):
                        raise Problem("Bad request")
                    result = phone.set_filter(body["on"])
                elif path == "/api/filter/test":
                    result = phone.test_filter()
                elif path == "/api/choose":
                    result = phone.choose(str(body.get("serial", "")))
                elif path == "/api/install":
                    result = phone.install()
                elif path == "/api/remove":
                    result = phone.remove()
                else:
                    return self.answer({"error": "Not found"}, 404)
            except Problem as problem:
                return self.answer({"error": str(problem)}, 400)
            except ValueError:
                return self.answer({"error": "Bad request"}, 400)
            except Exception as error:
                return self.answer({"error": "GoalGuard Control ran into a problem: %s" % (str(error) or type(error).__name__)}, 500)
            self.answer({"ok": True, "result": result})

    return Handler


class Server(ThreadingHTTPServer):
    daemon_threads = True
    # On Windows "reuse the address" would let a second copy listen on the very same port, and the page of one copy would
    # then talk to the other. Elsewhere it only lets a copy that was just closed have its old port back at once.
    allow_reuse_address = os.name != "nt"

    def server_bind(self):
        if os.name == "nt":
            self.socket.setsockopt(socket.SOL_SOCKET, socket.SO_EXCLUSIVEADDRUSE, 1)
        socketserver.TCPServer.server_bind(self)
        self.server_name, self.server_port = "127.0.0.1", self.server_address[1]


def serve(phone, port: int = DEFAULT_PORT, tries: int = 10) -> tuple[Server, str]:
    """Starts on this computer only. If the port is taken, the next ones are tried. Port 0 lets the computer pick one."""
    token = secrets.token_urlsafe(24)
    hosts: set = set()
    handler = make_handler(phone, token, hosts)
    last: Exception | None = None
    for candidate in range(port, min(port + max(tries, 1), 65536)):
        try:
            server = Server(("127.0.0.1", candidate), handler)
        except (OSError, OverflowError) as error:
            last = error
            continue
        real = server.server_address[1]
        hosts.update(own_names(real))
        return server, token
    raise SystemExit("No free port from %d to %d: %s" % (port, min(port + tries, 65536) - 1, last))


def port_number(text: str) -> int:
    value = int(text)
    if not 0 <= value <= 65535:
        raise argparse.ArgumentTypeError("a port is a number from 0 to 65535")
    return value


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="A page on this computer for GoalGuard on your phone. Local only.")
    parser.add_argument("--port", type=port_number, default=DEFAULT_PORT, help="where the page is served on this computer (%d)" % DEFAULT_PORT)
    parser.add_argument("--adb", help="where adb is, if it is not found by itself")
    parser.add_argument("--serial", help="which phone, if more than one is connected")
    parser.add_argument("--demo", nargs="?", const="ready", choices=DEMO_STAGES, metavar="STEP",
                        help="try the page without a phone; add a step of connecting to see it (%s)" % ", ".join(DEMO_STAGES))
    parser.add_argument("--no-browser", action="store_true", help="do not open the page")
    parser.add_argument("--version", action="version", version="GoalGuard Control " + VERSION)
    args = parser.parse_args(argv)

    if args.demo:
        phone = DemoPhone(args.demo)
    else:
        if args.adb and not Path(args.adb).is_file():
            print("There is no adb at %s. Looking in the usual places instead." % args.adb)
        path = find_adb(args.adb)
        phone = Phone(Adb(path) if path else None, args.serial)
    server, _ = serve(phone, args.port)
    address = "http://127.0.0.1:%d/" % server.server_address[1]
    print("GoalGuard Control is open at " + address + (" (demo: no phone is changed)" if args.demo else ""))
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
