"""Tests of render_codex_package.py: the Codex sub-agent and skill are the Claude Code ones, but for the named changes.

    python ai/test_render_codex_package.py
"""

import contextlib
import io
import sys
import tempfile
import tomllib
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).parent))
import render_codex_package as render  # noqa: E402  (the path line above has to come first)

AGENT_SOURCE = "---\nname: a\ndescription: Says \"hi\".\nmodel: m\n---\n\nFirst.\nSend `%s`.\n" % render.CLAUDE_MODEL


def quietly(call, *arguments):
    with contextlib.redirect_stderr(io.StringIO()) as errors:
        return call(*arguments), errors.getvalue()


class CommittedFilesTest(unittest.TestCase):
    def test_the_committed_files_are_this_script_s_output(self):
        self.assertEqual(quietly(render.main, ["--check"]), (0, ""))

    def test_nothing_of_claude_code_is_left_in_them(self):
        for path, text in render.rendered().items():
            body = text.replace(render.CLAUDE_FOLDER, "")
            for word in ("claude", "haiku", "hallonia:companion", "plugin,", "turn limit"):
                with self.subTest(file=path.name, word=word):
                    self.assertNotIn(word, body.lower())

    def test_the_sub_agent_s_rules_differ_from_claude_code_s_in_the_model_s_name_only(self):
        _, source = render.split_front_matter(render.AGENT_SOURCE.read_text(encoding="utf-8"))
        rules = tomllib.loads(render.rendered()[render.AGENT_TARGET])["developer_instructions"]
        self.assertEqual(rules, source.replace(render.CLAUDE_MODEL, render.CODEX_MODEL))


class RenderTest(unittest.TestCase):
    def test_a_sub_agent_keeps_its_name_description_and_rules(self):
        agent = tomllib.loads(render.render_agent(AGENT_SOURCE))
        self.assertEqual((agent["name"], agent["description"]), ("a", 'Says "hi".'))
        self.assertEqual(agent["developer_instructions"], "First.\nSend `%s`.\n" % render.CODEX_MODEL)

    def test_a_named_change_whose_words_are_gone_from_the_source_is_refused(self):
        with self.assertRaisesRegex(ValueError, "no longer in the source"):
            render.render_agent(AGENT_SOURCE.replace(render.CLAUDE_MODEL, "another"))

    def test_rules_that_would_end_the_toml_string_early_are_refused(self):
        with self.assertRaisesRegex(ValueError, "'''"):
            render.render_agent(AGENT_SOURCE + "'''\n")

    def test_check_names_a_file_that_drifted_and_writes_nothing(self):
        with tempfile.TemporaryDirectory() as folder:
            target = Path(folder) / "SKILL.md"
            target.write_text("old", encoding="utf-8")
            with mock.patch.object(render, "rendered", return_value={target: "new"}):
                status, errors = quietly(render.main, ["--check"])
            self.assertEqual((status, target.read_text(encoding="utf-8")), (1, "old"))
            self.assertIn("SKILL.md", errors)

    def test_check_names_a_file_that_is_missing(self):
        with tempfile.TemporaryDirectory() as folder:
            with mock.patch.object(render, "rendered", return_value={Path(folder) / "gone.md": "new"}):
                self.assertEqual(quietly(render.main, ["--check"])[0], 1)


if __name__ == "__main__":
    unittest.main()
