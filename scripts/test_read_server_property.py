"""Tests for read_server_property: it prints only the keys on its list, and nothing when asked for any other.

    python scripts/test_read_server_property.py

The properties file is made by each test. The value under the key that is off the list is a dummy
built at run time from parts, so no file in the repository holds anything shaped like a secret.
"""

import contextlib
import io
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import read_server_property  # noqa: E402  (the path line above has to come first)

READER = Path(__file__).resolve().with_name("read_server_property.py")
OFF_LIST_KEY = "management-server-secret"
PORT, ADDRESS, LEVEL = "25601", "127.0.0.1", "test-level"


def dummy_value():
    return "-".join(("canary", "dummy", "value", str(os.getpid())))


def properties_text(dummy):
    return "\n".join([
        "#Minecraft server properties",
        f"{OFF_LIST_KEY}={dummy}",
        "motd=A test server",
        f"server-port={PORT}",
        f"server-ip={ADDRESS}",
        f"level-name={LEVEL}",
        "",
    ])


class ReadServerPropertyTest(unittest.TestCase):
    def setUp(self):
        self.dummy = dummy_value()
        self.folder = tempfile.TemporaryDirectory()
        self.properties = Path(self.folder.name, "server.properties")
        self.properties.write_text(properties_text(self.dummy), encoding="utf-8")

    def tearDown(self):
        self.folder.cleanup()

    def read(self, *keys):
        return subprocess.run([sys.executable, str(READER), str(self.properties), *keys],
                              capture_output=True, text=True, timeout=60)

    def assertNothingFromTheFile(self, done):
        self.assertEqual(done.stdout, "")
        for value in (self.dummy, PORT, ADDRESS, LEVEL):
            self.assertNotIn(value, done.stdout + done.stderr)

    def test_the_three_keys_on_the_list_are_printed_in_the_order_asked(self):
        done = self.read("level-name", "server-port", "server-ip")
        self.assertEqual(done.returncode, 0, done.stderr)
        self.assertEqual(done.stdout.splitlines(),
                         [f"level-name={LEVEL}", f"server-port={PORT}", f"server-ip={ADDRESS}"])
        self.assertEqual(done.stderr, "")

    def test_a_key_off_the_list_is_refused_and_its_value_appears_nowhere(self):
        done = self.read(OFF_LIST_KEY)
        self.assertEqual(done.returncode, 2)
        self.assertIn(OFF_LIST_KEY, done.stderr)
        self.assertNothingFromTheFile(done)

    def test_an_unknown_key_is_refused_the_same_way(self):
        done = self.read("no-such-key")
        self.assertEqual(done.returncode, 2)
        self.assertIn("no-such-key", done.stderr)
        self.assertNothingFromTheFile(done)

    def test_when_one_key_is_refused_no_allowed_key_is_printed_either(self):
        done = self.read("server-port", OFF_LIST_KEY, "level-name")
        self.assertEqual(done.returncode, 2)
        self.assertIn(OFF_LIST_KEY, done.stderr)
        self.assertNothingFromTheFile(done)

    def test_an_allowed_key_absent_from_the_file_gives_status_1_and_prints_nothing(self):
        self.properties.write_text(f"{OFF_LIST_KEY}={self.dummy}\nserver-port={PORT}\n", encoding="utf-8")
        done = self.read("server-port", "level-name")
        self.assertEqual(done.returncode, 1)
        self.assertIn("level-name", done.stderr)
        self.assertIn("absent", done.stderr)
        self.assertNothingFromTheFile(done)

    def test_a_later_key_wins(self):
        # read_properties' docstring (read_server_property.py line 53): "a later key wins".
        self.properties.write_text("server-port=20001\nserver-port=20002\n", encoding="utf-8")
        done = self.read("server-port")
        self.assertEqual(done.returncode, 0, done.stderr)
        self.assertEqual(done.stdout.splitlines(), ["server-port=20002"])
        self.assertEqual(done.stderr, "")

    def test_a_key_off_the_list_is_refused_before_the_file_is_read(self):
        # The usage text (read_server_property.py line 9): "2 a key asked for is not on the list (nothing is read
        # from the file)". The reader is made to fail the test if it is called.
        out, err = io.StringIO(), io.StringIO()
        with mock.patch.object(read_server_property, "read_properties",
                               side_effect=AssertionError("the file was read before the refusal")) as reader:
            with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
                status = read_server_property.main([str(self.properties), "server-port", "no-such-key"])
        self.assertEqual(status, 2)
        self.assertEqual(out.getvalue(), "")
        reader.assert_not_called()


if __name__ == "__main__":
    unittest.main()
