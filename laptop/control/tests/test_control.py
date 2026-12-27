"""Tests for GoalGuard Control. They use a pretend adb, so no phone is needed.

    python -m unittest discover -s laptop/control/tests
"""
import base64
import contextlib
import http.client
import io
import json
import subprocess
import sys
import threading
import unittest
import urllib.error
import urllib.request
from pathlib import Path
from types import SimpleNamespace

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import goalguard_control as gc  # noqa: E402

STATUS = {
    "app": "0.5.3", "now": 1767979200000, "daily": 60, "session": 5, "break": 30, "resetHour": 3, "usedMs": 1020000,
    "sessionUsedMs": 132000, "inUse": False, "block": "NONE", "breakUntil": 0, "resetAt": 1768014000000, "counting": True,
    "watching": True, "mode": "filter", "filter": "family.cloudflare-dns.com", "paused": False, "admin": True, "missing": [],
    "message": 'He said "stop".\nNow.', "week": [None, 38, 47, 63, 41, 52, 17], "error": None,
}
ONE_PHONE = "R1\tdevice product:x model:SM_S711B device:y transport_id:1"
POST_ROUTES = ("/api/limits", "/api/message", "/api/filter", "/api/filter/test", "/api/choose", "/api/install", "/api/remove")


class FakeAdb:
    """Answers like adb would, and remembers every command it was given."""

    def __init__(self, devices=ONE_PHONE, installed=True, status=STATUS, **answers):
        self.devices = devices
        self.installed = installed
        self.status = status
        # What the fake says to other commands, by a word of the command. An exception is raised instead of answered.
        self.answers = {"set-active-admin": "Success: Active admin set to component {com.goalguard.app/com.goalguard.app.AdminReceiver}",
                        "list-owners": "no owners", "uninstall": "Success", "install": "Performing Streamed Install\nSuccess\n",
                        "private_dns_mode": "opportunistic", "private_dns_specifier": "null", **answers}
        self.complaints = ""
        self.commands = []

    def __call__(self, command, **options):
        args = command[1:]
        self.commands.append(args)
        if args[0] == "-s":
            args = args[2:]
        if args[0] == "devices" and isinstance(self.devices, BaseException):
            raise self.devices
        out = ""
        for word, answer in self.answers.items():
            if word in args:
                if isinstance(answer, BaseException):
                    raise answer
                out = answer
        if args[0] == "devices" and "devices" not in self.answers:
            out = "List of devices attached\n" + self.devices + "\n"
        elif args[:3] == ["shell", "pm", "path"]:
            out = "package:/data/app/x/base.apk\n" if self.installed else ""
        elif args[:3] == ["shell", "am", "broadcast"] and "broadcast" not in self.answers:
            action = args[args.index("-a") + 1].rsplit(".", 1)[1]
            out = "Broadcasting: Intent { act=%s }\nBroadcast completed: result=0" % action
            if self.status is not None and self.installed:
                answer = {
                    "STATUS": self.status if isinstance(self.status, str) else json.dumps(self.status), "MESSAGE": "message=12",
                    "FILTER_ON": "filter=family.cloudflare-dns.com", "FILTER_OFF": "filter=off",
                }.get(action)
                answer = self.answers.get(action, answer)
                if action == "LIMITS":
                    values = {args[i + 1]: args[i + 2] for i, a in enumerate(args) if a == "--ei"}
                    answer = "daily=%s session=%s break=%s" % (values["daily"], values["session"], values["break"])
                out += ', data="%s"' % answer
        elif args[:2] == ["shell", "ping"] and "ping" not in self.answers:
            out = "PING nudity.testcategory.com (0.0.0.0) 56(84) bytes" if "nudity" in args[-1] else "PING one.one.one.one (1.1.1.1) 56(84) bytes"
        elif args[0] == "uninstall" and out == "Success":
            self.installed = False
        return SimpleNamespace(stdout=out, stderr=self.complaints)

    def sent(self, words):
        """The commands that had these words in them, each as one line."""
        return [line for line in (" ".join(c) for c in self.commands) if words in line]


def phone(serial=None, **options):
    fake = FakeAdb(**options)
    return gc.Phone(gc.Adb("adb", run=fake), serial), fake


class Parsing(unittest.TestCase):
    def test_devices(self):
        text = "List of devices attached\nR1   device product:a model:SM_S711B device:b\nR2\tunauthorized\nR3 no permissions (udev); see [http://x]\n\n"
        self.assertEqual(
            gc.parse_devices(text),
            [{"serial": "R1", "state": "device", "model": "SM S711B"}, {"serial": "R2", "state": "unauthorized", "model": ""},
             {"serial": "R3", "state": "no permissions", "model": ""}],
        )
        self.assertEqual(gc.parse_devices("* daemon not running; starting now at tcp:5037\n* daemon started successfully\nList of devices attached\n"), [])

    def test_devices_ignores_adb_noise(self):
        trouble = ("* daemon not running; starting now at tcp:5037\nADB server didn't ACK\nFull server startup log: C:\\Temp\\adb.log\n"
                   "Server had pid: 4242\n* failed to start daemon\nadb: failed to check server version: cannot connect to daemon\n")
        self.assertIsNone(gc.parse_devices(trouble), "no list at all is not the same as an empty list")
        self.assertIsNone(gc.parse_devices(""))
        device, fake = phone()
        fake.answers["devices"] = trouble
        state = device.snapshot()
        self.assertEqual((state["stage"], state["devices"]), ("adb_failed", []))
        self.assertIn("adb is not working", state["problem"])

    def test_answer_keeps_quotes_inside(self):
        out = 'Broadcasting: Intent { }\nBroadcast completed: result=0, data="{"message":"He said \\"stop\\""}"\n'
        self.assertEqual(json.loads(gc.parse_answer(out))["message"], 'He said "stop"')
        self.assertIsNone(gc.parse_answer("Broadcast completed: result=0"))

    def test_limits_follow_the_phone_rules(self):
        self.assertIsNone(gc.limits_problem(60, 5, 30))
        self.assertIsNone(gc.limits_problem(1440, 1440, 720))
        self.assertIn("Daily", gc.limits_problem(0, 5, 30))
        self.assertIn("Daily", gc.limits_problem(1441, 5, 30))
        self.assertIn("session", gc.limits_problem(10, 11, 30))
        self.assertIn("break", gc.limits_problem(60, 5, 0))
        self.assertIn("break", gc.limits_problem(60, 5, 721))

    def test_message_travels_as_base64(self):
        text = 'Mom\'s "words"; $(rm -rf) \n\u0aae\u0abe'
        encoded = gc.encode_message("  " + text + "  ")
        self.assertRegex(encoded, r"^[A-Za-z0-9_=-]+$")
        self.assertEqual(base64.urlsafe_b64decode(encoded).decode("utf-8"), text)
        for bad in ("", "   ", "x" * 2001, "a\x00b"):
            with self.assertRaises(gc.Problem):
                gc.encode_message(bad)

    def test_message_at_the_limit_in_other_alphabets(self):
        for text in ("\u0aae" * 2000, "\U0001F525" * 1000):
            encoded = gc.encode_message(text)
            self.assertRegex(encoded, r"^[A-Za-z0-9_=-]+$")
            self.assertEqual(base64.urlsafe_b64decode(encoded).decode("utf-8"), text)
        with self.assertRaises(gc.Problem, msg="the phone counts an emoji as two, and so does this"):
            gc.encode_message("\U0001F525" * 1001)

    def test_filter_test_reading(self):
        ok = "PING one.one.one.one (1.1.1.1) 56(84) bytes of data."
        self.assertEqual(gc.read_filter_test("PING nudity.testcategory.com (0.0.0.0) 56(84)", ok)["result"], "blocked")
        self.assertEqual(gc.read_filter_test("ping: unknown host nudity.testcategory.com", ok)["result"], "blocked")
        self.assertEqual(gc.read_filter_test("PING nudity.testcategory.com (127.0.0.1) 56(84) bytes", ok)["result"], "blocked", "as Android prints it")
        self.assertEqual(gc.read_filter_test("PING nudity.testcategory.com (104.18.4.35) 56(84)", ok)["result"], "open")
        self.assertEqual(gc.read_filter_test("ping: unknown host", "ping: unknown host")["result"], "unknown")
        self.assertEqual(gc.read_filter_test("", ok)["result"], "unknown", "no answer is never read as a refusal")

    def test_versions_are_compared_as_numbers(self):
        self.assertLess(gc.version_tuple("0.5.0"), gc.version_tuple("0.5.1"))
        self.assertLess(gc.version_tuple("0.9.9"), gc.version_tuple("0.10.0"))
        self.assertEqual(gc.version_tuple(gc.VERSION), gc.version_tuple(STATUS["app"]))


class Contract(unittest.TestCase):
    """phone_status.json is the answer the phone app's own tests promise to give. The page reads these names."""

    def test_the_phones_answer_is_understood(self):
        line = (Path(__file__).parent / "phone_status.json").read_text(encoding="utf-8").strip()
        self.assertTrue(line.isascii() and "\n" not in line)
        phone = json.loads(gc.parse_answer('Broadcast completed: result=0, data="%s"\n' % line))
        self.assertEqual(set(phone), set(STATUS))
        self.assertEqual(phone["message"], 'He said "stop".\nNow, caf\u00e9.')
        self.assertEqual((phone["daily"], phone["session"], phone["break"], phone["block"]), (60, 5, 30, "BREAK"))
        self.assertEqual(phone["week"], [None, 38, 47, 63, 41, 52, 17])
        self.assertEqual(set(gc.DemoPhone().snapshot()["phone"]), set(phone), "the demo phone answers the same way")

    def test_the_demo_knows_every_step(self):
        real = set(phone()[0].snapshot())
        for stage in gc.DEMO_STAGES:
            state = gc.DemoPhone(stage).snapshot()
            self.assertEqual((state["stage"], set(state)), (stage, real), stage)

    def test_the_page_and_the_program_agree_on_the_steps(self):
        script = (gc.WEB / "app.js").read_text(encoding="utf-8")
        for stage in gc.DEMO_STAGES:
            self.assertRegex(script, r"\b%s: " % stage, "the page has no words for " + stage)


class Connecting(unittest.TestCase):
    def stage(self, **options):
        return phone(**options)[0].snapshot()["stage"]

    def test_every_step_of_connecting_is_recognised(self):
        self.assertEqual(gc.Phone(None).snapshot()["stage"], "no_adb")
        self.assertEqual(self.stage(devices=""), "no_phone")
        self.assertEqual(self.stage(devices="R1\tunauthorized"), "unauthorized")
        self.assertEqual(self.stage(devices="R1\toffline"), "offline")
        self.assertEqual(self.stage(devices="R1 no permissions (missing udev rules? user is in the plugdev group); see [http://x]"), "no_permission")
        self.assertEqual(self.stage(devices="R1\tdevice\nR2\tdevice"), "choose")
        self.assertEqual(self.stage(status=None, installed=False), "not_installed")
        self.assertEqual(self.stage(status=None), "no_answer")
        self.assertEqual(self.stage(status="error: unknown command"), "old_app")
        self.assertEqual(self.stage(), "ready")

    def test_ready_carries_the_phone_and_asks_for_the_week_once(self):
        device, fake = phone()
        first = device.snapshot()
        self.assertEqual(first["serial"], "R1")
        self.assertEqual(first["phone"]["week"][-1], 17)
        fake.status = dict(STATUS, week=None)
        second = device.snapshot()
        self.assertEqual(second["phone"]["week"][-1], 17, "the week is remembered between questions")
        broadcasts = [c for c in fake.commands if "broadcast" in c]
        self.assertIn("week", broadcasts[0])
        self.assertNotIn("week", broadcasts[1])

    def test_a_chosen_phone_is_used_when_two_are_connected(self):
        device, fake = phone(devices="R1\tdevice\nR2\tdevice")
        device.choose("R2")
        self.assertEqual(device.snapshot()["serial"], "R2")
        self.assertEqual([c for c in fake.commands if "broadcast" in c][0][:2], ["-s", "R2"])
        with self.assertRaises(gc.Problem):
            device.choose("R2; reboot")

    def test_a_named_phone_is_never_swapped_for_another(self):
        device, fake = phone(serial="R9")
        state = device.snapshot()
        self.assertEqual((state["stage"], state["serial"], state["wanted"]), ("choose", None, "R9"))
        with self.assertRaisesRegex(gc.Problem, "not connected"):
            device.set_limits(60, 5, 30)
        self.assertEqual(fake.sent("broadcast"), [], "nothing was sent to the phone that happened to be there")

    def test_one_phone_never_shows_another_phones_week(self):
        device, fake = phone(devices="R1\tdevice\nR2\tdevice")
        device.choose("R1")
        self.assertEqual(device.snapshot()["phone"]["week"][-1], 17)
        fake.status = dict(STATUS, week=None)
        device.choose("R2")
        self.assertIsNone(device.snapshot()["phone"]["week"])

    def test_a_garbled_answer_is_not_a_crash(self):
        for answer in ('{"app": "0.5.1"', "[1, 2]", "42"):
            state = phone(status=answer)[0].snapshot()
            self.assertEqual(state["stage"], "no_answer", answer)
            self.assertIn("could not be read", state["problem"])
        # A warning adb prints beside the answer, even one with quotes in it, does not get into the answer.
        device, fake = phone()
        fake.complaints = 'WARNING: linker: Warning: failed to find generated linker configuration from "/linkerconfig/ld.config.txt"\n'
        self.assertEqual(device.snapshot()["stage"], "ready")

    def test_a_problem_on_the_phone_is_not_called_an_old_app(self):
        state = phone(status="error: SecurityException")[0].snapshot()
        self.assertEqual(state["stage"], "no_answer")
        self.assertIn("SecurityException", state["problem"])
        self.assertNotIn("too old", state["problem"])

    def test_adb_that_cannot_start_or_answer_is_reported(self):
        for trouble, words in ((OSError("Permission denied"), "could not be started"), (subprocess.TimeoutExpired("adb", 10), "too long")):
            state = phone(devices=trouble)[0].snapshot()
            self.assertEqual(state["stage"], "adb_failed")
            self.assertIn(words, state["problem"])
        state = phone(broadcast=subprocess.TimeoutExpired("adb", 20))[0].snapshot()
        self.assertEqual(state["stage"], "no_answer")


class Commands(unittest.TestCase):
    def test_limits_are_checked_then_sent(self):
        device, fake = phone()
        self.assertEqual(device.set_limits(90, 10, 20), "daily=90 session=10 break=20")
        sent = [c for c in fake.commands if "broadcast" in c][-1]
        self.assertEqual(sent[sent.index("-a") + 1], "com.goalguard.app.LIMITS")
        self.assertEqual(sent[-9:], ["--ei", "daily", "90", "--ei", "session", "10", "--ei", "break", "20"])
        before = len(fake.commands)
        with self.assertRaises(gc.Problem):
            device.set_limits(10, 20, 5)
        self.assertEqual(len(fake.commands), before, "a mistake never reaches the phone")

    def test_message_is_sent_encoded(self):
        device, fake = phone()
        device.set_message('Say "no" & go')
        sent = [c for c in fake.commands if "broadcast" in c][-1]
        self.assertEqual(base64.urlsafe_b64decode(sent[-1]).decode(), 'Say "no" & go')
        self.assertNotIn('"', sent[-1])

    def test_filter_on_grants_then_off_takes_back(self):
        device, fake = phone()
        device.set_filter(True)
        joined = [" ".join(c) for c in fake.commands]
        order = [next(i for i, c in enumerate(joined) if word in c) for word in ("pm grant com.goalguard.app android.permission.WRITE_SECURE_SETTINGS", "FILTER_ON", "set-active-admin")]
        self.assertEqual(order, sorted(order), "the permission, then the filter, then the screen lock")
        device.set_filter(False)
        joined = [" ".join(c) for c in fake.commands]
        self.assertLess(max(i for i, c in enumerate(joined) if "FILTER_OFF" in c), max(i for i, c in enumerate(joined) if "pm revoke" in c))
        self.assertEqual(fake.sent("remove-active-admin"), [], "turning the filter off leaves the screen lock alone")

    def test_filter_on_reports_a_refused_grant(self):
        refusal = ("Exception occurred while executing 'grant':\njava.lang.SecurityException: grantRuntimePermission: Neither user 2000 nor "
                   "current process has android.permission.GRANT_RUNTIME_PERMISSIONS.")
        device, fake = phone(grant=refusal)
        with self.assertRaisesRegex(gc.Problem, "Developer options"):
            device.set_filter(True)
        self.assertEqual(fake.sent("set-active-admin") + fake.sent("FILTER_ON"), [], "nothing is left half done")
        # A phone that takes the command but does not give the permission says so itself.
        device, fake = phone(FILTER_ON="error: the permission is missing")
        with self.assertRaisesRegex(gc.Problem, "Developer options"):
            device.set_filter(True)
        self.assertEqual(fake.sent("set-active-admin"), [])

    def test_filter_on_says_when_the_screen_lock_was_refused(self):
        device, _ = phone(**{"set-active-admin": "java.lang.SecurityException: not allowed"})
        with self.assertRaisesRegex(gc.Problem, "blocking is on, but"):
            device.set_filter(True)

    def test_both_halves_of_a_change_go_to_the_same_phone(self):
        device, fake = phone(devices="R1\tdevice\nR2\tdevice")
        device.choose("R2")
        device.set_filter(True)
        for command in fake.commands:
            if command[0] != "devices":
                self.assertEqual(command[:2], ["-s", "R2"], command)

    def test_errors_from_the_phone_are_passed_on(self):
        device, _ = phone(status=None)
        with self.assertRaisesRegex(gc.Problem, "did not answer"):
            device.set_message("x")
        device, _ = phone(devices="")
        with self.assertRaisesRegex(gc.Problem, "No phone"):
            device.set_limits(60, 5, 30)
        device, _ = phone(broadcast=subprocess.TimeoutExpired("adb", 20))
        with self.assertRaisesRegex(gc.Problem, "too long"):
            device.set_limits(60, 5, 30)

    def test_adb_never_gets_the_keyboard(self):
        # Started in the background of a terminal, an adb that reads the keyboard is stopped, and every command times out.
        seen = {}

        def run(command, **options):
            seen.update(options)
            return SimpleNamespace(stdout="", stderr="")
        gc.Adb("adb", run=run).call("devices")
        self.assertIs(seen["stdin"], subprocess.DEVNULL)

    def test_filter_test(self):
        self.assertEqual(phone()[0].test_filter()["result"], "blocked")
        self.assertEqual(phone(ping=subprocess.TimeoutExpired("adb", 20))[0].test_filter()["result"], "unknown", "too slow is not a refusal")

    def test_install_explains_what_android_refused(self):
        device, _ = phone(install="adb: failed to install GoalGuard.apk: Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE: Existing package com.goalguard.app signatures do not match newer version]")
        real, gc.apk_path = gc.apk_path, lambda: Path("GoalGuard.apk")
        try:
            with self.assertRaisesRegex(gc.Problem, "different key"):
                device.install()
            device, _ = phone(install="Failure [INSTALL_FAILED_SOMETHING_ELSE]")
            with self.assertRaisesRegex(gc.Problem, "INSTALL_FAILED_SOMETHING_ELSE"):
                device.install()
            self.assertEqual(phone()[0].install(), "installed")
        finally:
            gc.apk_path = real


class Removing(unittest.TestCase):
    def test_remove_undoes_everything_in_order(self):
        device, fake = phone()
        self.assertEqual(device.remove(), "removed")
        joined = [" ".join(c) for c in fake.commands]
        order = [next(i for i, c in enumerate(joined) if word in c) for word in ("FILTER_OFF", "dpm remove-active-admin --user 0 com.goalguard.app/.AdminReceiver", "uninstall com.goalguard.app")]
        self.assertEqual(order, sorted(order), "the filter off, then the screen lock given back, then the app")
        self.assertEqual(fake.sent("settings put"), [], "the phone's own DNS setting is left alone")
        self.assertEqual(device.snapshot()["stage"], "not_installed")

    def test_remove_never_leaves_the_filter_behind(self):
        # GoalGuard could not answer, so it could not put the setting back itself.
        device, fake = phone(status=None, private_dns_mode="hostname", private_dns_specifier="family.cloudflare-dns.com")
        device.remove()
        self.assertEqual(len(fake.sent("settings put global private_dns_mode opportunistic")), 1)
        # A Private DNS the owner chose is theirs.
        device, fake = phone(status=None, private_dns_mode="hostname", private_dns_specifier="dns.example.net")
        device.remove()
        self.assertEqual(fake.sent("settings put"), [])

    def test_remove_leaves_a_dns_setting_the_owner_made_themselves(self):
        # GoalGuard answered, so it put back what it had found. If that was the owner's own Cloudflare for Families, it stays.
        device, fake = phone(private_dns_mode="hostname", private_dns_specifier="family.cloudflare-dns.com")
        self.assertEqual(device.remove(), "removed")
        self.assertEqual(fake.sent("settings"), [], "the setting is neither read nor written")

    def test_remove_is_done_even_if_the_phone_goes_quiet_right_after(self):
        device, fake = phone(status=None, private_dns_mode=subprocess.TimeoutExpired("adb", 20))
        self.assertEqual(device.remove(), "removed, dns unknown")
        self.assertFalse(fake.installed)
        self.assertIn("'removed'", (gc.WEB / "app.js").read_text(encoding="utf-8"), "the page tells the two answers apart")

    def test_an_app_too_old_for_this_page_can_still_be_removed(self):
        # The way out when Android refuses to put a new version over an old one that was signed with another key.
        device, fake = phone(status="error: unknown command")
        self.assertEqual(device.snapshot()["stage"], "old_app")
        self.assertEqual(device.remove(), "removed")
        self.assertEqual(len(fake.sent("FILTER_OFF")), 1)
        self.assertEqual(len(fake.sent("uninstall com.goalguard.app")), 1)
        self.assertEqual(device.snapshot()["stage"], "not_installed")

    def test_remove_refuses_the_full_lock(self):
        for options in ({"status": dict(STATUS, mode="owner")}, {"list-owners": "User  0: admin=com.goalguard.app/.AdminReceiver,DeviceOwner"}):
            device, fake = phone(**options)
            with self.assertRaisesRegex(gc.Problem, "release"):
                device.remove()
            self.assertEqual(fake.sent("uninstall") + fake.sent("remove-active-admin") + fake.sent("FILTER_OFF"), [])

    def test_remove_says_when_android_refuses(self):
        device, _ = phone(uninstall="Failure [DELETE_FAILED_DEVICE_POLICY_MANAGER]")
        with self.assertRaisesRegex(gc.Problem, "DELETE_FAILED_DEVICE_POLICY_MANAGER"):
            device.remove()
        device, fake = phone(installed=False)
        with self.assertRaisesRegex(gc.Problem, "not on this phone"):
            device.remove()
        self.assertEqual(fake.sent("uninstall"), [])


class Page(unittest.TestCase):
    """The page is served to this computer only, and only the page itself may give orders."""

    @classmethod
    def setUpClass(cls):
        cls.demo = gc.DemoPhone()
        # Any free port: a fixed one can be taken on the computer that runs the tests, which ended the whole run.
        cls.server, cls.token = gc.serve(cls.demo, port=0)
        cls.port = cls.server.server_address[1]
        threading.Thread(target=cls.server.serve_forever, daemon=True).start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()

    def ask(self, path, body=None, token=True, host=None, kind="application/json", port=None):
        port = port or self.port
        headers = {"Host": host or "127.0.0.1:%d" % port}
        if token:
            headers["X-GoalGuard-Token"] = self.token if token is True else token
        data = None
        if body is not None:
            data = body if isinstance(body, bytes) else json.dumps(body).encode()
            headers["Content-Type"] = kind
        request = urllib.request.Request("http://127.0.0.1:%d%s" % (port, path), data=data, headers=headers)
        try:
            with urllib.request.urlopen(request, timeout=5) as response:
                return response.status, response.read(), response.headers
        except urllib.error.HTTPError as error:
            return error.code, error.read(), error.headers

    def raw(self, method, path, headers=None):
        connection = http.client.HTTPConnection("127.0.0.1", self.port, timeout=5)
        try:
            connection.request(method, path, headers=headers or {})
            response = connection.getresponse()
            return response.status, response.read(), response.headers
        finally:
            connection.close()

    def test_listens_on_this_computer_only(self):
        self.assertEqual(self.server.server_address[0], "127.0.0.1")

    def test_a_second_copy_gets_its_own_port(self):
        # Two copies on one port would let the page of one give orders to the other.
        other, token = gc.serve(gc.DemoPhone("no_phone"), port=self.port)
        try:
            second = other.server_address[1]
            self.assertNotEqual(second, self.port)
            threading.Thread(target=other.serve_forever, daemon=True).start()
            status, body, _ = self.ask("/api/state", token=token, port=second)
            self.assertEqual((status, json.loads(body)["stage"]), (200, "no_phone"))
            self.assertEqual(self.ask("/api/state", token=token)[0], 403, "the first copy does not know the second one's secret")
        finally:
            other.shutdown()
            other.server_close()

    def test_the_computer_may_pick_the_port(self):
        server, token = gc.serve(gc.DemoPhone(), port=0)
        try:
            port = server.server_address[1]
            self.assertGreater(port, 0)
            threading.Thread(target=server.serve_forever, daemon=True).start()
            self.assertEqual(self.ask("/api/state", token=token, port=port)[0], 200)
        finally:
            server.shutdown()
            server.server_close()
        with self.assertRaises(SystemExit), contextlib.redirect_stderr(io.StringIO()):
            gc.main(["--port", "70000"])

    def test_page_and_files_are_served(self):
        status, body, headers = self.ask("/", token=False)
        self.assertEqual(status, 200)
        self.assertIn(self.token.encode(), body)
        self.assertNotIn(b"{{token}}", body)
        self.assertIn("default-src 'self'", headers["Content-Security-Policy"])
        for path in gc.STATIC:
            self.assertEqual(self.ask(path, token=False)[0], 200, path)
        self.assertEqual(self.ask("/../goalguard_control.py", token=False)[0], 404)

    def test_page_loads_nothing_from_the_internet(self):
        for name in ("index.html", "app.css", "tokens.css", "app.js"):
            text = (gc.WEB / name).read_text(encoding="utf-8")
            self.assertNotRegex(text.replace("http://www.w3.org/2000/svg", ""), r"https?://", name)

    def test_page_never_builds_html_from_text(self):
        # Words from the phone are only ever shown as text, so a reminder can't smuggle a script into the page.
        script = (gc.WEB / "app.js").read_text(encoding="utf-8")
        for risky in ("innerHTML", "outerHTML", "insertAdjacentHTML", "document.write", "eval(", "new Function"):
            self.assertNotIn(risky, script)

    def test_page_starts_with_nothing_to_type_into(self):
        page = (gc.WEB / "index.html").read_text(encoding="utf-8")
        self.assertIn('class="controls locked"', page)
        self.assertNotIn("<fieldset>", page, "every group of controls waits for a phone")

    def test_orders_need_the_secret_and_our_own_address(self):
        self.assertEqual(self.ask("/api/state", token=False)[0], 403)
        self.assertEqual(self.ask("/api/state", token="wrong")[0], 403)
        self.assertEqual(self.ask("/api/state", host="evil.example:%d" % self.port)[0], 403)
        self.assertEqual(self.ask("/api/limits", {"daily": 30, "session": 5, "break": 10}, token=False)[0], 403)
        self.assertEqual(self.ask("/api/limits", {"daily": 30, "session": 5, "break": 10}, kind="text/plain")[0], 400)
        self.assertEqual(self.demo.limits["daily"], 60, "nothing changed")

    def test_the_page_is_not_given_to_another_address(self):
        # The page carries the secret. A website that points its own name at this computer must not be handed it.
        status, body, _ = self.ask("/", token=False, host="evil.example:%d" % self.port)
        self.assertEqual(status, 403)
        self.assertNotIn(self.token.encode(), body)
        self.assertIn(self.token.encode(), self.ask("/", token=False)[1])

    def test_an_address_that_cannot_be_read_is_not_a_fault(self):
        self.assertEqual(self.raw("GET", "//[", {"Host": "127.0.0.1:%d" % self.port})[0], 404)
        self.assertEqual(gc.path_of("//["), "")
        self.assertEqual(gc.path_of("/api/state?x=1"), "/api/state")

    def test_port_80_is_known_without_its_number(self):
        self.assertEqual(gc.own_names(4747), {"127.0.0.1:4747", "localhost:4747"})
        self.assertEqual(gc.own_names(80), {"127.0.0.1:80", "localhost:80", "127.0.0.1", "localhost"})

    def test_every_order_is_refused_without_the_secret(self):
        before = (dict(self.demo.limits), self.demo.message, self.demo.filter, self.demo.stage)
        body = {"daily": 30, "session": 5, "break": 10, "text": "x", "on": False, "serial": "R1"}
        for route in POST_ROUTES:
            for options in ({"token": False}, {"token": "wrong"}, {"token": "wr\u00f6ng"}, {"host": "localhost.evil.example:%d" % self.port},
                            {"host": "127.0.0.1:%d" % (self.port + 1)}):
                status, answer, _ = self.ask(route, body, **options)
                self.assertEqual(status, 403, (route, options))
                self.assertIn("error", json.loads(answer))
        self.assertEqual((dict(self.demo.limits), self.demo.message, self.demo.filter, self.demo.stage), before, "nothing changed")

    def test_every_route_of_the_page_exists_here(self):
        script = (gc.WEB / "app.js").read_text(encoding="utf-8")
        for route in POST_ROUTES:
            self.assertIn("'%s'" % route, script, "the page never uses " + route)

    def test_every_answer_carries_the_safety_headers(self):
        answers = [self.ask("/", token=False), self.ask("/api/state"), self.ask("/api/state", token=False), self.ask("/nothing", token=False),
                   self.ask("/api/limits", {"daily": 1}), self.raw("HEAD", "/"), self.raw("OPTIONS", "/api/limits"), self.raw("PUT", "/api/limits")]
        self.assertEqual([a[0] for a in answers], [200, 200, 403, 404, 400, 501, 501, 501])
        for status, _, headers in answers:
            self.assertIn("default-src 'self'", headers["Content-Security-Policy"] or "", status)
            self.assertEqual((headers["X-Content-Type-Options"], headers["Cache-Control"], headers["Referrer-Policy"]), ("nosniff", "no-store", "no-referrer"), status)

    def test_bad_requests_are_turned_away(self):
        self.assertEqual(self.ask("/api/limits", b"[1, 2]")[0], 400)
        self.assertEqual(self.ask("/api/limits", b"{not json")[0], 400)
        # Too much is refused on its announced size alone, before any of it is read.
        announced = {"Host": "127.0.0.1:%d" % self.port, "X-GoalGuard-Token": self.token, "Content-Type": "application/json"}
        self.assertEqual(self.raw("POST", "/api/message", dict(announced, **{"Content-Length": "70000"}))[0], 400)
        self.assertEqual(self.raw("POST", "/api/message", dict(announced, **{"Content-Length": "many"}))[0], 400)

    def test_blocking_is_only_turned_off_by_a_plain_no(self):
        for body in ({}, {"on": "true"}, {"on": 1}, {"on": None}, {"on": "false"}):
            self.assertEqual(self.ask("/api/filter", body)[0], 400, body)
            self.assertIsNotNone(self.demo.filter, "blocking stayed on")
        self.assertEqual(self.ask("/api/filter", {"on": False})[0], 200)
        self.assertIsNone(self.demo.filter)
        self.assertEqual(self.ask("/api/filter", {"on": True})[0], 200)
        self.assertEqual(self.demo.filter, gc.DEFAULT_FILTER)

    def test_state_and_changes(self):
        status, body, _ = self.ask("/api/state")
        self.assertEqual((status, json.loads(body)["stage"]), (200, "ready"))
        self.assertEqual(self.ask("/api/limits", {"daily": 45, "session": 5, "break": 15})[0], 200)
        self.assertEqual(json.loads(self.ask("/api/state")[1])["phone"]["daily"], 45)
        status, body, _ = self.ask("/api/limits", {"daily": 45, "session": 50, "break": 15})
        self.assertEqual(status, 400)
        self.assertIn("session", json.loads(body)["error"])
        self.assertEqual(self.ask("/api/limits", {"daily": "45", "session": 5, "break": 15})[0], 400)
        self.assertEqual(self.ask("/api/limits", {"daily": True, "session": 5, "break": 15})[0], 400)
        self.assertEqual(self.ask("/api/message", {"text": "Go and build."})[0], 200)
        self.assertEqual(self.demo.message, "Go and build.")
        self.assertEqual(self.ask("/api/message", {"text": "  "})[0], 400)
        self.assertEqual(self.ask("/api/nothing", {})[0], 404)
        self.demo.set_limits(60, 5, 10)

    def test_the_demo_can_be_removed_and_installed_again(self):
        self.assertEqual(self.ask("/api/remove", {})[0], 200)
        self.assertEqual(json.loads(self.ask("/api/state")[1])["stage"], "not_installed")
        self.assertEqual(self.ask("/api/install", {})[0], 200)
        self.assertEqual(json.loads(self.ask("/api/state")[1])["stage"], "ready")

    def test_a_fault_reaches_the_page_as_words(self):
        real, self.demo.snapshot = self.demo.snapshot, lambda: 1 / 0
        try:
            status, body, _ = self.ask("/api/state")
        finally:
            self.demo.snapshot = real
        self.assertEqual(status, 500)
        self.assertIn("problem", json.loads(body)["error"])


class Starting(unittest.TestCase):
    def test_settings_that_are_not_settings_are_ignored(self):
        real = gc.SETTINGS
        try:
            for text in ("[1, 2]", "nonsense", '{"adb": 5}'):
                gc.SETTINGS = SimpleNamespace(read_text=lambda encoding, text=text: text)
                self.assertIsInstance(gc.read_settings(), dict)
                gc.find_adb("/no/such/adb")  # Must not raise.
        finally:
            gc.SETTINGS = real

    def test_the_versions_in_the_project_agree(self):
        root = Path(__file__).resolve().parents[3]
        build = root / "app" / "build.gradle.kts"
        if build.is_file():  # Not there in a download of GoalGuard Control alone.
            self.assertIn('versionName = "%s"' % gc.VERSION, build.read_text(encoding="utf-8"))
            self.assertIn("\n## %s" % gc.VERSION, (root / "CHANGELOG.md").read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
