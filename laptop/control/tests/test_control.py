"""Tests for GoalGuard Control. They use a pretend adb, so no phone is needed.

    python -m unittest discover -s laptop/control/tests
"""
import base64
import json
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
    "app": "0.5.0", "now": 1767979200000, "daily": 60, "session": 5, "break": 30, "resetHour": 3, "usedMs": 1020000,
    "sessionUsedMs": 132000, "inUse": False, "block": "NONE", "breakUntil": 0, "resetAt": 1768014000000, "counting": True,
    "watching": True, "mode": "filter", "filter": "family.cloudflare-dns.com", "admin": True, "missing": [],
    "message": 'He said "stop".\nNow.', "week": [None, 38, 47, 63, 41, 52, 17], "error": None,
}


class FakeAdb:
    """Answers like adb would, and remembers every command it was given."""

    def __init__(self, devices="R1\tdevice product:x model:SM_S711B device:y transport_id:1", installed=True, status=STATUS):
        self.devices = devices
        self.installed = installed
        self.status = status
        self.commands = []

    def __call__(self, command, **options):
        args = command[1:]
        self.commands.append(args)
        if args[0] == "-s":
            args = args[2:]
        out = ""
        if args[0] == "devices":
            out = "List of devices attached\n" + self.devices + "\n"
        elif args[:3] == ["shell", "pm", "path"]:
            out = "package:/data/app/x/base.apk\n" if self.installed else ""
        elif args[:3] == ["shell", "am", "broadcast"]:
            action = args[args.index("-a") + 1].rsplit(".", 1)[1]
            out = "Broadcasting: Intent { act=%s }\nBroadcast completed: result=0" % action
            if self.status is not None:
                answer = {
                    "STATUS": json.dumps(self.status), "MESSAGE": "message=12", "FILTER_ON": "filter=family.cloudflare-dns.com",
                    "FILTER_OFF": "filter=off",
                }.get(action)
                if action == "LIMITS":
                    values = {args[i + 1]: args[i + 2] for i, a in enumerate(args) if a == "--ei"}
                    answer = "daily=%s session=%s break=%s" % (values["daily"], values["session"], values["break"])
                out += ', data="%s"' % answer
        elif args[:2] == ["shell", "ping"]:
            out = "PING nudity.testcategory.com (0.0.0.0) 56(84) bytes" if "nudity" in args[-1] else "PING family.cloudflare-dns.com (1.1.1.3) 56(84) bytes"
        elif args[0] == "install":
            out = "Performing Streamed Install\nSuccess\n"
        return SimpleNamespace(stdout=out, stderr="")


def phone(**options):
    fake = FakeAdb(**options)
    return gc.Phone(gc.Adb("adb", run=fake)), fake


class Parsing(unittest.TestCase):
    def test_devices(self):
        text = "List of devices attached\nR1   device product:a model:SM_S711B device:b\nR2\tunauthorized\nR3 no permissions (udev); see [http://x]\n\n"
        self.assertEqual(
            gc.parse_devices(text),
            [{"serial": "R1", "state": "device", "model": "SM S711B"}, {"serial": "R2", "state": "unauthorized", "model": ""},
             {"serial": "R3", "state": "no permissions", "model": ""}],
        )
        self.assertEqual(gc.parse_devices("* daemon not running; starting now at tcp:5037\n* daemon started successfully\nList of devices attached\n"), [])

    def test_answer_keeps_quotes_inside(self):
        out = 'Broadcasting: Intent { }\nBroadcast completed: result=0, data="{"message":"He said \\"stop\\""}"\n'
        self.assertEqual(json.loads(gc.parse_answer(out))["message"], 'He said "stop"')
        self.assertIsNone(gc.parse_answer("Broadcast completed: result=0"))

    def test_limits_follow_the_phone_rules(self):
        self.assertIsNone(gc.limits_problem(60, 5, 30))
        self.assertIn("Daily", gc.limits_problem(0, 5, 30))
        self.assertIn("session", gc.limits_problem(10, 11, 30))
        self.assertIn("break", gc.limits_problem(60, 5, 0))

    def test_message_travels_as_base64(self):
        text = 'Mom\'s "words"; $(rm -rf) \n\u0aae\u0abe'
        encoded = gc.encode_message("  " + text + "  ")
        self.assertRegex(encoded, r"^[A-Za-z0-9_=-]+$")
        self.assertEqual(base64.urlsafe_b64decode(encoded).decode("utf-8"), text)
        for bad in ("", "   ", "x" * 2001):
            with self.assertRaises(gc.Problem):
                gc.encode_message(bad)

    def test_filter_test_reading(self):
        ok = "PING family.cloudflare-dns.com (1.1.1.3) 56(84) bytes of data."
        self.assertEqual(gc.read_filter_test("PING nudity.testcategory.com (0.0.0.0) 56(84)", ok)["result"], "blocked")
        self.assertEqual(gc.read_filter_test("ping: unknown host nudity.testcategory.com", ok)["result"], "blocked")
        self.assertEqual(gc.read_filter_test("PING nudity.testcategory.com (127.0.0.1) 56(84) bytes", ok)["result"], "blocked", "as Android prints it")
        self.assertEqual(gc.read_filter_test("PING nudity.testcategory.com (104.18.4.35) 56(84)", ok)["result"], "open")
        self.assertEqual(gc.read_filter_test("ping: unknown host", "ping: unknown host")["result"], "unknown")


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


class Connecting(unittest.TestCase):
    def stage(self, **options):
        return phone(**options)[0].snapshot()["stage"]

    def test_every_step_of_connecting_is_recognised(self):
        self.assertEqual(gc.Phone(None).snapshot()["stage"], "no_adb")
        self.assertEqual(self.stage(devices=""), "no_phone")
        self.assertEqual(self.stage(devices="R1\tunauthorized"), "unauthorized")
        self.assertEqual(self.stage(devices="R1\toffline"), "offline")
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
        self.assertTrue(any("pm grant com.goalguard.app android.permission.WRITE_SECURE_SETTINGS" in c for c in joined))
        self.assertTrue(any("FILTER_ON" in c for c in joined))
        device.set_filter(False)
        joined = [" ".join(c) for c in fake.commands]
        self.assertLess(max(i for i, c in enumerate(joined) if "FILTER_OFF" in c), max(i for i, c in enumerate(joined) if "pm revoke" in c))

    def test_errors_from_the_phone_are_passed_on(self):
        device, _ = phone(status=None)
        with self.assertRaisesRegex(gc.Problem, "did not answer"):
            device.set_message("x")
        device, _ = phone(devices="")
        with self.assertRaisesRegex(gc.Problem, "No phone"):
            device.set_limits(60, 5, 30)

    def test_filter_test(self):
        self.assertEqual(phone()[0].test_filter()["result"], "blocked")


class Page(unittest.TestCase):
    """The page is served to this computer only, and only the page itself may give orders."""

    @classmethod
    def setUpClass(cls):
        cls.demo = gc.DemoPhone()
        cls.server, cls.token = gc.serve(cls.demo, port=47470)
        cls.port = cls.server.server_address[1]
        threading.Thread(target=cls.server.serve_forever, daemon=True).start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()

    def ask(self, path, body=None, token=True, host=None, kind="application/json"):
        headers = {"Host": host or "127.0.0.1:%d" % self.port}
        if token:
            headers["X-GoalGuard-Token"] = self.token if token is True else token
        data = None
        if body is not None:
            data = json.dumps(body).encode()
            headers["Content-Type"] = kind
        request = urllib.request.Request("http://127.0.0.1:%d%s" % (self.port, path), data=data, headers=headers)
        try:
            with urllib.request.urlopen(request, timeout=5) as response:
                return response.status, response.read(), response.headers
        except urllib.error.HTTPError as error:
            return error.code, error.read(), error.headers

    def test_listens_on_this_computer_only(self):
        self.assertEqual(self.server.server_address[0], "127.0.0.1")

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

    def test_orders_need_the_secret_and_our_own_address(self):
        self.assertEqual(self.ask("/api/state", token=False)[0], 403)
        self.assertEqual(self.ask("/api/state", token="wrong")[0], 403)
        self.assertEqual(self.ask("/api/state", host="evil.example:%d" % self.port)[0], 403)
        self.assertEqual(self.ask("/api/limits", {"daily": 30, "session": 5, "break": 10}, token=False)[0], 403)
        self.assertEqual(self.ask("/api/limits", {"daily": 30, "session": 5, "break": 10}, kind="text/plain")[0], 400)
        self.assertEqual(self.demo.limits["daily"], 60, "nothing changed")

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
        self.demo.set_limits(60, 5, 30)


if __name__ == "__main__":
    unittest.main()
