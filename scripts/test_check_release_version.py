"""Tests for check_release_version, and for the places that must stay in step with it.

    python scripts/test_check_release_version.py

Jars are made by each test: a zip with a plugin.yml in it. The last class reads the repository's own files: the
build and plugin.yml must take the version from VERSION, and the release workflow must start on a tag only and use
the same pinned actions and Java as checks.yml.
"""

import contextlib
import io
import re
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import check_release_version as check  # noqa: E402  (the path line above has to come first)

ROOT = Path(__file__).resolve().parent.parent
OWNERS = "dev.hallonia.spike.paper.CompanionPlugin"
CHECKS = "dev.hallonia.spike.paper.SpikePlugin"


COMMIT = "abcdef1" + "0" * 33
OTHER_COMMIT = "1234567" + "0" * 33


def descriptor(main=OWNERS, version="0.1.0+abcdef1"):
    return f"name: Hallonia\nversion: {version}\nmain: {main}\napi-version: '26.3'\n"


class TagTest(unittest.TestCase):
    def test_a_matching_tag_passes(self):
        self.assertEqual([], check.tag_problems("v0.1.0", "0.1.0"))

    def test_another_version_is_refused(self):
        self.assertEqual(1, len(check.tag_problems("v0.1.1", "0.1.0")))

    def test_a_tag_that_is_no_three_numbers_is_refused(self):
        for tag in ("0.1.0", "v0.1", "v0.1.0-rc1", "v0.1.0.1", "vv0.1.0", "v0.1.0\n", "latest", ""):
            with self.subTest(tag=tag):
                self.assertEqual(1, len(check.tag_problems(tag, "0.1.0")))

    def test_a_number_is_compared_whole_not_as_a_prefix(self):
        self.assertEqual(1, len(check.tag_problems("v0.1.10", "0.1.1")))


class JarTest(unittest.TestCase):
    def test_the_owners_jar_with_its_version_and_commit_passes(self):
        self.assertEqual([], check.jar_problems(descriptor(), "0.1.0", COMMIT))

    def test_the_checks_jar_is_refused(self):
        self.assertEqual(1, len(check.jar_problems(descriptor(main=CHECKS), "0.1.0", COMMIT)))

    def test_a_dirty_build_is_refused(self):
        self.assertEqual(1, len(check.jar_problems(descriptor(version="0.1.0+abcdef1-dirty"), "0.1.0", COMMIT)))

    def test_another_well_formed_commit_is_refused(self):
        self.assertEqual(1, len(check.jar_problems(descriptor(version="0.1.0+1234567"), "0.1.0", COMMIT)))
        self.assertEqual([], check.jar_problems(descriptor(version="0.1.0+1234567"), "0.1.0", OTHER_COMMIT))

    def test_an_unknown_commit_is_refused(self):
        self.assertEqual(1, len(check.jar_problems(descriptor(version="0.1.0+unknown"), "0.1.0", COMMIT)))

    def test_another_version_is_refused(self):
        self.assertEqual(1, len(check.jar_problems(descriptor(version="0.0.1+abcdef1"), "0.1.0", COMMIT)))

    def test_a_descriptor_with_no_main_and_no_version_gives_both_reasons(self):
        self.assertEqual(2, len(check.jar_problems("name: Hallonia\n", "0.1.0", COMMIT)))


class CommandTest(unittest.TestCase):
    def run_main(self, tag, version="0.1.0", text=None, commit=COMMIT):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            (root / "VERSION").write_text(version + "\n", encoding="utf-8")
            argv = [tag]
            if text is not None:
                argv += ["--commit", commit]
                jar = root / "hallonia.jar"
                with zipfile.ZipFile(jar, "w") as made:
                    made.writestr("plugin.yml", text)
                argv += ["--jar", str(jar)]
            err = io.StringIO()
            with mock.patch.object(check, "ROOT", root), contextlib.redirect_stderr(err), \
                    contextlib.redirect_stdout(io.StringIO()):
                return check.main(argv), err.getvalue()

    def test_tag_and_jar_match(self):
        self.assertEqual(0, self.run_main("v0.1.0", text=descriptor())[0])

    def test_a_tag_that_does_not_match_VERSION_exits_1(self):
        status, message = self.run_main("v0.2.0")
        self.assertEqual(1, status)
        self.assertIn("VERSION holds 0.1.0", message)

    def test_a_jar_of_the_checks_exits_1(self):
        self.assertEqual(1, self.run_main("v0.1.0", text=descriptor(main=CHECKS))[0])

    def test_a_jar_of_another_commit_exits_1(self):
        self.assertEqual(1, self.run_main("v0.1.0", text=descriptor(), commit=OTHER_COMMIT)[0])

    def test_a_short_or_missing_commit_exits_1(self):
        self.assertEqual(1, self.run_main("v0.1.0", text=descriptor(), commit="abcdef1")[0])
        with tempfile.TemporaryDirectory() as folder, contextlib.redirect_stderr(io.StringIO()):
            Path(folder, "VERSION").write_text("0.1.0\n", encoding="utf-8")
            with mock.patch.object(check, "ROOT", Path(folder)):
                self.assertEqual(1, check.main(["v0.1.0", "--jar", "x.jar"]))

    def test_a_bad_VERSION_exits_2(self):
        self.assertEqual(2, self.run_main("v0.1.0", version="0.1")[0])

    def test_a_file_that_is_no_jar_exits_2(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            (root / "VERSION").write_text("0.1.0\n", encoding="utf-8")
            (root / "hallonia.jar").write_text("plain text", encoding="utf-8")
            with mock.patch.object(check, "ROOT", root), contextlib.redirect_stderr(io.StringIO()):
                self.assertEqual(2, check.main(["v0.1.0", "--commit", COMMIT, "--jar", str(root / "hallonia.jar")]))


class RepositoryTest(unittest.TestCase):
    def read(self, relative):
        return (ROOT / relative).read_text(encoding="utf-8")

    def test_VERSION_holds_three_numbers(self):
        self.assertRegex(self.read("VERSION").strip(), r"^[0-9]+\.[0-9]+\.[0-9]+$")

    def test_the_build_reads_VERSION_and_holds_no_version_of_its_own(self):
        build = self.read("spikes/body-paper/build.gradle.kts")
        self.assertIn('"../../VERSION"', build)
        self.assertIsNone(re.search(r'^\s*version\s*=\s*"', build, re.MULTILINE))

    def test_plugin_yml_takes_the_version_from_the_build(self):
        self.assertRegex(self.read("spikes/body-paper/src/main/resources/plugin.yml"),
                         r"(?m)^version: \$\{pluginVersion\}\+\$\{buildCommit\}$")

    def test_the_release_workflow_starts_on_a_version_tag_only(self):
        workflow = self.read(".github/workflows/release.yml")
        trigger = re.search(r"(?ms)^on:\n(.*?)^\S", workflow).group(1)
        self.assertEqual(["push", "tags", "'v*'"], re.findall(r"[\w'*]+", trigger.replace("-", " ")))
        self.assertNotIn("pull_request", workflow.split("\njobs:")[0])
        self.assertNotIn("workflow_dispatch", workflow)

    def test_the_release_workflow_uses_the_pins_and_java_of_the_checks(self):
        pins = lambda text: dict(re.findall(r"uses: (actions/[\w-]+|gradle/actions/[\w-]+)@([0-9a-f]{40})", text))
        checks, release = pins(self.read(".github/workflows/checks.yml")), pins(self.read(".github/workflows/release.yml"))
        self.assertEqual({}, {name: sha for name, sha in release.items() if name in checks and checks[name] != sha})
        for name in ("actions/checkout", "actions/setup-java", "gradle/actions/setup-gradle"):
            self.assertIn(name, release)
        java = lambda text: set(re.findall(r"java-version: '(\d+)'", text))
        self.assertEqual(java(self.read(".github/workflows/checks.yml")), java(self.read(".github/workflows/release.yml")))

    def test_every_action_is_pinned_to_a_commit(self):
        for line in self.read(".github/workflows/release.yml").splitlines():
            if "uses:" in line:
                self.assertRegex(line, r"@[0-9a-f]{40} # v", line)

    def test_publishing_is_done_by_the_script_and_the_jobs_stay_apart(self):
        workflow = self.read(".github/workflows/release.yml")
        self.assertIn("python3 scripts/publish_release.py", workflow)
        self.assertNotIn("gh release", workflow)
        self.assertNotIn("--clobber", workflow)
        self.assertIn("!github.event.deleted", workflow)
        self.assertGreaterEqual(workflow.count("commits/refs/tags/$TAG"), 1)
        self.assertNotIn("commits/tags/", workflow)
        self.assertIn("--event push --branch main", workflow)
        self.assertIn('--commit "$GITHUB_SHA"', workflow)
        publish = workflow.split("\n  publish:")[1]
        self.assertIn("persist-credentials: false", publish)
        self.assertIn("contents: write", publish)
        self.assertNotIn("contents: write", workflow.split("\n  publish:")[0])
        self.assertIn("HOW TO PUBLISH", workflow)

    def test_the_notes_are_named_for_the_version(self):
        version = self.read("VERSION").strip()
        self.assertIn(f"v{version}", self.read(f"docs/release-notes-v{version}.md").splitlines()[0])

    def test_only_the_owners_jar_goes_up(self):
        workflow = self.read(".github/workflows/release.yml")
        self.assertNotIn("hallonia-checks.jar", re.sub(r"(?m)^\s*#.*$", "", workflow))
        self.assertIn("spikes/body-paper/build/libs/hallonia.jar", workflow)


if __name__ == "__main__":
    unittest.main()
