"""Tests for platform_notes: how tags are paired, which topics are one-sided, which tags are malformed, in Java and in
Python comments. No sources of the project are needed.

    python test_platform_notes.py
"""

import collections
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import platform_notes  # noqa: E402  (the path line above has to come first)


def parsed(*lines, name="Adapter.java"):
    """Runs one file's comment lines through parse; returns (notes, malformed)."""
    notes = collections.defaultdict(lambda: collections.defaultdict(list))
    malformed = []
    platform_notes.parse(list(lines), name, notes, malformed)
    return notes, malformed


class PairingTest(unittest.TestCase):
    def test_a_paper_and_a_neoforge_note_with_one_topic_are_paired(self):
        notes, malformed = parsed("// @platform.paper shield-block: cancels the event",
                                  "// @platform.neoforge shield-block: reads the damage source")
        self.assertEqual(list(notes), ["shield-block"])
        self.assertEqual(notes["shield-block"]["paper"], [["cancels the event", "Adapter.java"]])
        self.assertEqual(notes["shield-block"]["neoforge"], [["reads the damage source", "Adapter.java"]])
        self.assertEqual(malformed, [])

    def test_a_star_comment_line_is_read_like_a_slash_comment(self):
        notes, _ = parsed("     * @platform.both sleeping: both adapters see it")
        self.assertEqual(notes["sleeping"]["both"], [["both adapters see it", "Adapter.java"]])

    def test_a_note_with_a_different_topic_is_not_paired(self):
        notes, _ = parsed("// @platform.paper alpha: a", "// @platform.neoforge beta: b")
        self.assertEqual(sorted(notes), ["alpha", "beta"])


class ContinuationTest(unittest.TestCase):
    def test_a_line_indented_four_spaces_past_the_tag_continues_the_note(self):
        notes, _ = parsed("// @platform.paper topic: first part", "//     second part")
        self.assertEqual(notes["topic"]["paper"][0][0], "first part second part")

    def test_a_line_not_indented_does_not_continue_the_note(self):
        notes, _ = parsed("// @platform.paper topic: first part", "// ordinary comment")
        self.assertEqual(notes["topic"]["paper"][0][0], "first part")

    def test_a_code_line_ends_the_note(self):
        notes, _ = parsed("// @platform.paper topic: first part", "int x = 1;", "//     stray")
        self.assertEqual(notes["topic"]["paper"][0][0], "first part")

    def test_an_indented_line_that_is_the_next_tag_is_not_a_continuation(self):
        notes, _ = parsed("// @platform.paper topic: one", "//     @platform.neoforge topic: two")
        self.assertEqual(notes["topic"]["paper"][0][0], "one")
        self.assertEqual(notes["topic"]["neoforge"][0][0], "two")


class OneSidedTopicsTest(unittest.TestCase):
    def one_sided(self, *lines):
        return platform_notes.one_sided_topics(parsed(*lines)[0])

    def test_a_topic_with_both_platforms_is_not_one_sided(self):
        self.assertEqual(self.one_sided("// @platform.paper t: a", "// @platform.neoforge t: b"), [])

    def test_a_topic_with_only_paper_is_one_sided(self):
        self.assertEqual(self.one_sided("// @platform.paper t: a"), ["t"])

    def test_a_topic_with_only_neoforge_is_one_sided(self):
        self.assertEqual(self.one_sided("// @platform.neoforge t: a"), ["t"])

    def test_a_both_note_covers_the_topic(self):
        self.assertEqual(self.one_sided("// @platform.both t: a"), [])

    def test_one_sided_topics_are_listed_in_order(self):
        self.assertEqual(self.one_sided("// @platform.paper zeta: a", "// @platform.paper alpha: a"),
                         ["alpha", "zeta"])


class MalformedTagTest(unittest.TestCase):
    def malformed(self, line):
        notes, malformed = parsed("// first line", line)
        self.assertEqual(len(notes), 0, "a malformed tag must not become a note")
        return malformed

    def test_a_mistyped_platform_is_reported_with_file_and_line(self):
        self.assertEqual(self.malformed("// @platform.papre topic: text"),
                         ["Adapter.java:2: @platform.papre topic: text"])

    def test_a_tag_without_a_colon_is_reported(self):
        self.assertEqual(len(self.malformed("// @platform.paper topic text")), 1)

    def test_a_tag_without_a_topic_is_reported(self):
        self.assertEqual(len(self.malformed("// @platform.paper: text")), 1)

    def test_a_tag_with_nothing_after_it_is_reported(self):
        self.assertEqual(len(self.malformed("// @platform.neoforge")), 1)

    def test_a_topic_in_capitals_is_reported(self):
        self.assertEqual(len(self.malformed("// @platform.both Shield-Block: text")), 1)

    def test_a_platform_name_with_a_suffix_is_reported(self):
        self.assertEqual(len(self.malformed("// @platform.paperx topic: text")), 1)

    def test_a_malformed_tag_ends_the_note_above_it(self):
        notes, malformed = parsed("// @platform.paper topic: one", "// @platform.neo topic: x", "//     more")
        self.assertEqual(notes["topic"]["paper"][0][0], "one")
        self.assertEqual(len(malformed), 1)

    def test_a_well_formed_tag_is_not_reported(self):
        self.assertEqual(parsed("// @platform.paper topic: text")[1], [])


class PythonCommentTest(unittest.TestCase):
    """A Python file's tags are # comment lines, read by the same rules as Java's."""

    def test_a_tag_and_its_continuation_are_collected_and_paired(self):
        notes, malformed = parsed("# @platform.paper layout: first part", "#     second part",
                                  "# @platform.neoforge layout: the other", name="tool.py")
        self.assertEqual(notes["layout"]["paper"], [["first part second part", "tool.py"]])
        self.assertEqual(notes["layout"]["neoforge"], [["the other", "tool.py"]])
        self.assertEqual(malformed, [])

    def test_a_malformed_tag_is_reported_with_file_and_line_without_the_comment_mark(self):
        notes, malformed = parsed("# first line", "# @platform.papre layout: text", name="tool.py")
        self.assertEqual(len(notes), 0)
        self.assertEqual(malformed, ["tool.py:2: @platform.papre layout: text"])

    def test_a_comment_that_is_not_a_tag_is_ignored(self):
        notes, malformed = parsed("# Each platform keeps this data elsewhere.", "#     It is moved below.",
                                  name="tool.py")
        self.assertEqual((len(notes), malformed), (0, []))


class CodeLineTest(unittest.TestCase):
    """Only a comment line of the file's kind is read: a code line is neither a note nor malformed, and ends a note."""
    KINDS = (("tool.py", "#", 'x = "@platform.{}"'), ("A.java", "//", 'String s = "@platform.{}";'))

    def test_a_tag_in_a_string_on_a_code_line_is_not_read(self):
        for name, mark, code in self.KINDS:
            notes, _ = parsed(f"{mark} @platform.paper t: a", code.format("neoforge t: b"), name=name)
            self.assertEqual(platform_notes.one_sided_topics(notes), ["t"], name)

    def test_a_malformed_mention_on_a_code_line_is_not_reported(self):
        for name, _, code in self.KINDS:
            self.assertEqual(parsed(code.format("papre"), name=name)[1], [], name)

    def test_the_other_kinds_comment_mark_is_no_comment_line(self):
        """platform_notes.py:6-7: "In Java a tag is a // or * comment line; in Python a # comment line" and "A tag
        outside a comment line of the file's kind is not read: such a line is neither a note nor malformed"."""
        for name, mark in (("A.java", "#"), ("tool.py", "//"), ("tool.py", "*")):
            with self.subTest(name=name, mark=mark):
                notes, malformed = parsed(f"{mark} @platform.paper t: a", f"{mark} @platform.papre t: b", name=name)
                self.assertEqual((len(notes), malformed), (0, []))

    def test_a_continuation_is_not_glued_across_a_code_line(self):
        for name, mark, code in self.KINDS:
            notes, _ = parsed(f"{mark} @platform.paper t: a", code.format("neoforge t: b"), f"{mark}     more", name=name)
            self.assertEqual(dict(notes["t"]), {"paper": [["a", name]]})


class CommandLineTest(unittest.TestCase):
    def run_on(self, source, name="A.java", give_the_file=False):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / name
            path.write_text(source, encoding="utf-8")
            return subprocess.run([sys.executable, str(Path(platform_notes.__file__)),
                                   str(path) if give_the_file else folder],
                                  capture_output=True, text=True, encoding="utf-8")

    def test_a_python_file_in_a_folder_is_read_and_a_one_sided_topic_in_it_exits_one(self):
        done = self.run_on("# @platform.paper lonely: a\n", name="tool.py")
        self.assertEqual(done.returncode, 1)
        self.assertIn("1 topics, 1 notes; topics with one platform missing: lonely", done.stderr)

    def test_a_python_file_given_by_name_is_read(self):
        done = self.run_on("# @platform.paper t: a\n# @platform.neoforge t: b\n", name="tool.py", give_the_file=True)
        self.assertEqual(done.returncode, 0)
        self.assertIn("1 topics, 2 notes; topics with one platform missing: none", done.stderr)

    def test_a_file_given_by_name_that_is_neither_java_nor_python_exits_two(self):
        done = self.run_on("// @platform.paper t: a\n", name="notes.txt", give_the_file=True)
        self.assertEqual((done.returncode, done.stderr.strip()), (2, "not a Java or Python file: notes.txt"))

    def test_a_name_that_is_no_file_or_folder_exits_two(self):
        with tempfile.TemporaryDirectory() as folder:
            missing = Path(folder) / "tool.py"
            done = subprocess.run([sys.executable, str(Path(platform_notes.__file__)), str(missing)],
                                  capture_output=True, text=True, encoding="utf-8")
        self.assertEqual((done.returncode, done.stderr.strip()), (2, "no such file or folder: tool.py"))

    def test_a_name_that_is_neither_a_file_nor_a_folder_exits_two(self):
        # os.devnull is a device on Linux (/dev/null) and on Windows (nul): it exists, but is no file and no folder.
        done = subprocess.run([sys.executable, str(Path(platform_notes.__file__)), os.devnull],
                              capture_output=True, text=True, encoding="utf-8")
        self.assertEqual((done.returncode, done.stderr.strip()), (2, f"not a file or folder: {Path(os.devnull).name}"))

    def test_a_code_line_is_not_read_in_a_folder_or_in_a_file_given_by_name(self):
        for (name, mark, code), by_name in [(kind, by_name) for kind in CodeLineTest.KINDS for by_name in (False, True)]:
            source = f"{mark} @platform.paper t: a\n{code.format('neoforge t: b')}\n{mark}     more\n"
            done = self.run_on(source, name=name, give_the_file=by_name)
            self.assertEqual((done.returncode, "missing: t" in done.stderr, "more" in done.stdout), (1, True, False))
            done = self.run_on(code.format("papre") + "\n", name=name, give_the_file=by_name)
            self.assertEqual((done.returncode, "malformed" in done.stderr), (0, False), (name, by_name))

    def test_valid_notes_print_a_table_and_exit_zero(self):
        done = self.run_on("// @platform.paper t: a\n// @platform.neoforge t: b\n")
        self.assertEqual(done.returncode, 0)
        self.assertTrue(done.stdout.splitlines()[2].startswith("| t | "))
        self.assertIn("1 topics, 2 notes; topics with one platform missing: none", done.stderr)

    def test_a_malformed_tag_exits_one_and_names_file_and_line(self):
        done = self.run_on("// ok\n// @platform.papre t: a\n")
        self.assertEqual(done.returncode, 1)
        self.assertIn("A.java:2", done.stderr)

    def test_a_topic_with_one_platform_missing_exits_one_and_is_named(self):
        done = self.run_on("// @platform.paper lonely: a\n")
        self.assertEqual(done.returncode, 1)
        self.assertIn("topics with one platform missing: lonely", done.stderr)


if __name__ == "__main__":
    unittest.main()
