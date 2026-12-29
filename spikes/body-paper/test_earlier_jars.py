"""Tests for earlier_jars.py: no Minecraft server, no Gradle.

    python test_earlier_jars.py
"""

import os
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import earlier_jars  # noqa: E402


class TakeOutTest(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.plugins = Path(self._tmp.name) / "plugins"
        self.kept = Path(self._tmp.name) / "earlier-plugins"
        self.plugins.mkdir()

    def test_both_earlier_jars_are_kept_outside_the_plugins_folder(self):
        for name in earlier_jars.EARLIER_JARS:
            (self.plugins / name).write_text(name, encoding="utf-8")
        (self.plugins / "hallonia.jar").write_text("new", encoding="utf-8")
        earlier_jars.take_out(self.plugins, self.kept)
        self.assertEqual(["hallonia.jar"], sorted(p.name for p in self.plugins.iterdir()))
        self.assertEqual(sorted(earlier_jars.EARLIER_JARS), sorted(p.name for p in self.kept.iterdir()))
        self.assertEqual("hallonia-body-spike.jar", (self.kept / "hallonia-body-spike.jar").read_text(encoding="utf-8"))

    def test_nothing_to_take_out_makes_no_folder(self):
        self.assertEqual([], earlier_jars.take_out(self.plugins, self.kept))
        self.assertFalse(self.kept.exists())

    def test_a_jar_that_cannot_be_moved_fails_with_a_plain_message(self):
        (self.plugins / "hallonia-body-spike.jar").write_text("x", encoding="utf-8")
        with mock.patch.object(earlier_jars.os, "replace", side_effect=PermissionError("locked")):
            with self.assertRaises(SystemExit) as stopped:
                earlier_jars.take_out(self.plugins, self.kept)
        self.assertIn("could not be moved out of the plugins folder", str(stopped.exception))

    def test_a_jar_that_is_still_there_after_the_move_fails(self):
        (self.plugins / "hallonia-body-spike-checks.jar").write_text("x", encoding="utf-8")
        with mock.patch.object(earlier_jars.os, "replace"):
            with self.assertRaises(SystemExit) as stopped:
                earlier_jars.take_out(self.plugins, self.kept)
        self.assertIn("is still in the plugins folder", str(stopped.exception))

    def test_a_second_earlier_jar_does_not_overwrite_the_first_one_kept(self):
        (self.plugins / "hallonia-body-spike.jar").write_text("first", encoding="utf-8")
        earlier_jars.take_out(self.plugins, self.kept)
        (self.plugins / "hallonia-body-spike.jar").write_text("second", encoding="utf-8")
        earlier_jars.take_out(self.plugins, self.kept)
        self.assertEqual(2, len(list(self.kept.iterdir())))

    def test_a_kept_jar_is_never_overwritten_whatever_the_clock_says(self):
        self.kept.mkdir()
        (self.kept / "hallonia-body-spike.jar").write_text("kept", encoding="utf-8")
        (self.kept / "hallonia-body-spike.jar.1").write_text("kept too", encoding="utf-8")
        (self.plugins / "hallonia-body-spike.jar").write_text("new one", encoding="utf-8")
        earlier_jars.take_out(self.plugins, self.kept)
        self.assertEqual("kept", (self.kept / "hallonia-body-spike.jar").read_text(encoding="utf-8"))
        self.assertEqual("kept too", (self.kept / "hallonia-body-spike.jar.1").read_text(encoding="utf-8"))
        self.assertEqual("new one", (self.kept / "hallonia-body-spike.jar.2").read_text(encoding="utf-8"))

    def test_a_move_that_took_effect_and_then_failed_keeps_the_only_copy(self):
        (self.plugins / "hallonia-body-spike.jar").write_text("earlier", encoding="utf-8")
        real = os.replace

        def moves_then_fails(source, target):
            real(source, target)
            raise OSError("reported after the move")
        with mock.patch.object(earlier_jars.os, "replace", side_effect=moves_then_fails):
            with self.assertRaises(SystemExit) as stopped:
                earlier_jars.take_out(self.plugins, self.kept)
        self.assertEqual("earlier", (self.kept / "hallonia-body-spike.jar").read_text(encoding="utf-8"))
        self.assertIn(str(self.kept / "hallonia-body-spike.jar"), str(stopped.exception))


if __name__ == "__main__":
    unittest.main()
