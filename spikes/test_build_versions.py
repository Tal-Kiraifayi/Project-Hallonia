"""Tests for build_versions: the six places agree, each kind of difference is found and named, and a value that
cannot be read stops the script. Each test writes a small repository of its own in a temporary folder.

    python test_build_versions.py
"""

import pathlib
import re
import subprocess
import sys
import tempfile
import unittest

SCRIPT = pathlib.Path(__file__).parent / 'build_versions.py'

WRAPPER = ('distributionBase=GRADLE_USER_HOME\n'
           'distributionSha256Sum=0123\n'
           'distributionUrl=https\\://services.gradle.org/distributions/gradle-{version}-bin.zip\n')
BUILD = ('plugins {{\n    java\n}}\n\n// An old toolchain, quoted: JavaLanguageVersion.of(17)\n'
         'java {{\n    toolchain {{\n        languageVersion = JavaLanguageVersion.of({java})\n    }}\n}}\n')
WORKFLOW = ('jobs:\n  build-and-unit-tests:\n    steps:\n      - uses: actions/setup-java@abc # v6\n        with:\n'
            "          distribution: temurin\n          java-version: '{java}'\n"
            '  neoforge-build:\n    steps:\n      - uses: actions/setup-java@abc # v6\n        with:\n'
            "          distribution: temurin\n          java-version: '{java}'\n")

PAPER_WRAPPER = 'spikes/body-paper/gradle/wrapper/gradle-wrapper.properties'
NEOFORGE_WRAPPER = 'spikes/body-neoforge/gradle/wrapper/gradle-wrapper.properties'
PAPER_BUILD = 'spikes/body-paper/build.gradle.kts'
NEOFORGE_BUILD = 'spikes/body-neoforge/build.gradle.kts'
CORE_BUILD = 'core/build.gradle.kts'
CI = '.github/workflows/checks.yml'


class BuildVersionsTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.root = pathlib.Path(self.temporary.name)
        self.write(PAPER_WRAPPER, WRAPPER.format(version='9.8.2'))
        self.write(NEOFORGE_WRAPPER, WRAPPER.format(version='9.8.2'))
        for build in (PAPER_BUILD, NEOFORGE_BUILD, CORE_BUILD):
            self.write(build, BUILD.format(java=25))
        self.write(CI, WORKFLOW.format(java=25))

    def tearDown(self):
        self.temporary.cleanup()

    def write(self, name, text):
        path = self.root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding='utf-8')

    def run_script(self):
        return subprocess.run([sys.executable, str(SCRIPT), str(self.root)], capture_output=True, text=True)

    def test_all_six_the_same_passes_and_says_what_was_compared(self):
        result = self.run_script()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(result.stdout, 'Gradle 9.8.2 in both wrappers; Java 25 in the three builds and the workflow\n')

    def test_a_wrapper_on_another_gradle_fails_and_names_both_files(self):
        self.write(NEOFORGE_WRAPPER, WRAPPER.format(version='9.8.3'))
        result = self.run_script()
        self.assertEqual(result.returncode, 1)
        self.assertIn(f'Gradle differs: {PAPER_WRAPPER} 9.8.2, {NEOFORGE_WRAPPER} 9.8.3', result.stdout)

    def test_a_build_on_another_java_fails_and_names_it(self):
        self.write(CORE_BUILD, BUILD.format(java=24))
        result = self.run_script()
        self.assertEqual(result.returncode, 1)
        self.assertIn(f'Java differs: {PAPER_BUILD} 25, {NEOFORGE_BUILD} 25, {CORE_BUILD} 24, {CI} 25', result.stdout)

    def test_the_workflow_on_another_java_fails(self):
        self.write(CI, WORKFLOW.format(java=25).replace("'25'", "'24'", 1))
        result = self.run_script()
        self.assertEqual(result.returncode, 1)
        self.assertIn('Java differs:', result.stdout)

    def test_every_different_java_of_the_workflow_is_compared_once_in_order(self):
        """build_versions.py:10 and 86: every java-version of the workflow is compared, each different one once, in the
        order they come. Here the workflow's three are 25, 24, 25 against builds on 25: one Java line, on which the
        workflow is named with 25 and then with 24, and no more, wherever on the line it stands."""
        first_job, second_job = WORKFLOW.format(java=25).rsplit("'25'", 1)
        text = first_job + "'24'" + second_job
        text += "      - uses: actions/setup-java@abc # v6\n        with:\n          java-version: '25'\n"
        self.write(CI, text)
        result = self.run_script()
        self.assertEqual(result.returncode, 1)
        java_lines = [line for line in result.stdout.splitlines() if line.startswith('Java differs')]
        self.assertEqual(len(java_lines), 1)
        self.assertEqual(re.findall(re.escape(CI) + r'\s+(\d+)', java_lines[0]), ['25', '24'])

    def test_both_kinds_of_difference_are_listed(self):
        self.write(PAPER_WRAPPER, WRAPPER.format(version='9.9'))
        self.write(NEOFORGE_BUILD, BUILD.format(java=26))
        lines = self.run_script().stdout.splitlines()
        self.assertEqual([line.split(':')[0] for line in lines], ['Gradle differs', 'Java differs'])

    def test_wrappers_with_different_checksums_still_agree(self):
        """build_versions.py:15: "Not compared: the wrappers' distributionSha256Sum". Only the checksum differs."""
        wrapper = WRAPPER.format(version='9.8.2')
        other_checksum = wrapper.replace('distributionSha256Sum=0123', 'distributionSha256Sum=4567')
        self.assertNotEqual(other_checksum, wrapper)
        self.write(NEOFORGE_WRAPPER, other_checksum)
        result = self.run_script()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_a_commented_out_toolchain_is_not_read(self):
        self.write(PAPER_BUILD, BUILD.format(java=25) + '//        languageVersion = JavaLanguageVersion.of(24)\n')
        self.assertEqual(self.run_script().returncode, 0)

    def test_an_indented_comment_line_of_a_build_file_is_not_read(self):
        """build_versions.py:17 and 35: "Comment lines are not read, so an old value quoted or commented out does not
        count"; a comment line is known by its "first non-blank characters", "//" in Kotlin. Here it is indented."""
        for indent in ('    ', '\t', ' '):
            with self.subTest(indent=repr(indent)):
                old = f'{indent}// languageVersion = JavaLanguageVersion.of(24)\n'
                self.write(NEOFORGE_BUILD, BUILD.format(java=25) + old)
                result = self.run_script()
                self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_a_missing_value_stops_with_2(self):
        self.write(CORE_BUILD, 'plugins {\n    `java-library`\n}\n')
        result = self.run_script()
        self.assertEqual(result.returncode, 2)
        self.assertIn(CORE_BUILD, result.stderr)

    def test_a_value_twice_on_live_lines_stops_with_2(self):
        self.write(PAPER_BUILD, BUILD.format(java=25) + BUILD.format(java=25))
        result = self.run_script()
        self.assertEqual(result.returncode, 2)
        self.assertIn(PAPER_BUILD, result.stderr)

    def test_a_workflow_with_no_java_version_stops_with_2_and_names_it(self):
        """build_versions.py:10 and 19-21: a value that is not found means nothing was compared. A java-version only in
        a comment is not read (line 17), so this is "missing", not a difference."""
        self.write(CI, 'jobs:\n  build:\n    steps:\n      # java-version: 25\n      - run: echo hello\n')
        result = self.run_script()
        self.assertEqual(result.returncode, 2)
        self.assertEqual(result.stdout, '')
        self.assertIn(CI, result.stderr)

    def test_an_ambiguous_value_stops_before_any_difference_is_printed(self):
        """build_versions.py:19-21: a value found more than once on live lines means nothing was compared, even when
        another kind of value (the core's Java) differs."""
        self.write(PAPER_WRAPPER, WRAPPER.format(version='9.8.2') + WRAPPER.format(version='9.8.2'))
        self.write(CORE_BUILD, BUILD.format(java=24))
        result = self.run_script()
        self.assertEqual(result.returncode, 2)
        self.assertEqual(result.stdout, '')
        self.assertIn(PAPER_WRAPPER, result.stderr)

    def test_a_missing_file_stops_with_2(self):
        (self.root / NEOFORGE_WRAPPER).unlink()
        result = self.run_script()
        self.assertEqual(result.returncode, 2)
        self.assertIn(NEOFORGE_WRAPPER, result.stderr)

    def test_no_argument_stops_with_2(self):
        result = subprocess.run([sys.executable, str(SCRIPT)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 2)


class ThisRepositoryTest(unittest.TestCase):
    def test_this_repository_agrees(self):
        root = pathlib.Path(__file__).parent.parent
        result = subprocess.run([sys.executable, str(SCRIPT), str(root)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)


if __name__ == '__main__':
    unittest.main()
