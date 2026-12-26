"""Tests for verified_versions: each way the declaration and the build files or the README can differ, and the exit
status of each case. Each test writes a small repository of its own in a temporary folder.

    python test_verified_versions.py
"""

import json
import pathlib
import subprocess
import sys
import tempfile
import unittest

SCRIPT = pathlib.Path(__file__).parent / 'verified_versions.py'

PAPER_BUILD = ('// The version is the server\'s own: server/paper-26.3-273.jar.\n'
               'val paperApi = "io.papermc.paper:paper-api:26.3.build.273-stable"\n')
PAPER_README = '''# Spike: companion body on Paper

## How to run

1. Put `paper-26.3-273.jar` in `server/` (from papermc.io).
2. In `server/`, run `java -Dpaperclip.patchonly=true -jar paper-26.3-273.jar` once.
'''
PLUGIN_FILE = "name: HalloniaBodySpike\nversion: 0.0.1+${buildCommit}\napi-version: '26.3'\ncommands:\n  companion:\n"
NEOFORGE_PROPERTIES ='# Minecraft 26.3.\nneoforge.version=26.3.0.119\norg.gradle.jvmargs=-Xmx2g\n'
MOD_FILE = '''modLoader = "javafml"

[[mods]]
modId = "hallonia_spike"

[[dependencies.hallonia_spike]]
modId = "neoforge"
versionRange = "[26.2,26.3)"

[[dependencies.hallonia_spike]]
modId = "minecraft"
versionRange = "[26.3,26.4)"
'''
README = '''# Hallonia

## Verified versions

| What | Version | Status |
|---|---|---|
| Minecraft: Java Edition | 26.3 | the version both platforms build against |
| Paper | 26.3, build 273, stable | verified |
| NeoForge | 26.3.0.119 | built, not verified |

## Documents

| Paper | 99.9, build 1, beta | verified |
'''


def declaration():
    """A declaration that matches every file above; each test changes one thing in it."""
    return {
        'minecraft': '26.3',
        'declared_on': '2026-12-08',
        'paper': {
            'status': 'verified', 'version': '26.3', 'build': 273, 'channel': 'stable', 'api_version': '26.3',
            'checks': {'commit': 'abc1234', 'full_runs': 5, 'as_expected': 5, 'summary_line': '238 checks: 234 passed',
                       'total': 238, 'passed': 234, 'known_gaps': 4},
            'played_cases': [
                {'id': 'SES-09', 'document': 'docs/manualTest_companionBody.md', 'result': 'Pass', 'commit': 'def5678',
                 'played_on': '2026-12-08'},
                {'id': 'GTH-51', 'document': 'docs/manualTest_companionGathering.md', 'result': 'Pass',
                 'commit': '0a1b2c3', 'played_on': '2026-12-08'},
            ],
        },
        'neoforge': {
            'status': 'built, not verified', 'version': '26.3.0.119', 'built_by': 'CI',
            'checks': {'total': 35, 'last_recorded_run': '2026-12-08, at 5d8cbce',
                       'summary_line': '35 checks: 32 passed, 3 failed; 2 known gaps, 2 accepted either way',
                       'last_recorded_result': {'passed': 32, 'of': 35, 'known_gaps_failed': 2,
                                                'either_way_failed': 1, 'either_way_passed': 1}},
            'five_run_record': 'none', 'played_cases': 'none', 'since_last_run': 'run after its code last changed',
        },
    }


class RepositoryTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.root = pathlib.Path(self.temporary.name)
        self.write('spikes/body-paper/build.gradle.kts', PAPER_BUILD)
        self.write('spikes/body-paper/README.md', PAPER_README)
        self.write('spikes/body-paper/src/main/resources/plugin.yml', PLUGIN_FILE)
        self.write('spikes/body-neoforge/gradle.properties', NEOFORGE_PROPERTIES)
        self.write('spikes/body-neoforge/src/main/resources/META-INF/neoforge.mods.toml', MOD_FILE)
        self.write('README.md', README)
        self.declare(declaration())

    def tearDown(self):
        self.temporary.cleanup()

    def write(self, name, text):
        path = self.root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding='utf-8')

    def declare(self, declared):
        self.write('verified-versions.json', json.dumps(declared, indent=2))

    def edit(self, name, old, new):
        path = self.root / name
        text = path.read_text(encoding='utf-8')
        self.assertIn(old, text, 'the test edits text that is not there')
        path.write_text(text.replace(old, new), encoding='utf-8')

    def run_script(self):
        return subprocess.run([sys.executable, str(SCRIPT), str(self.root)], capture_output=True, text=True,
                              encoding='utf-8')

    def assert_differences(self, *lines):
        result = self.run_script()
        self.assertEqual(result.returncode, 1, result.stderr)
        self.assertEqual(result.stdout.splitlines(), list(lines))


class MatchingTest(RepositoryTest):
    def test_matching_files_pass_with_status_0(self):
        result = self.run_script()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(result.stdout, '')
        self.assertIn('0 difference(s) from verified-versions.json', result.stderr)


class BuildFileTest(RepositoryTest):
    def test_a_different_paper_api_version_fails_with_status_1(self):
        self.edit('spikes/body-paper/build.gradle.kts', 'paper-api:26.3.build', 'paper-api:26.4.build')
        self.assert_differences(
            'spikes/body-paper/build.gradle.kts: Paper API version 26.4, the declaration says 26.3')

    def test_a_different_paper_api_build_fails(self):
        self.edit('spikes/body-paper/build.gradle.kts', '.build.273-', '.build.274-')
        self.assert_differences('spikes/body-paper/build.gradle.kts: Paper API build 274, the declaration says 273')

    def test_a_different_paper_api_channel_fails(self):
        self.edit('spikes/body-paper/build.gradle.kts', '.build.273-stable"', '.build.273-beta"')
        self.assert_differences('spikes/body-paper/build.gradle.kts: Paper API channel beta, the declaration says stable')

    def test_a_paper_version_other_than_the_minecraft_version_fails(self):
        """The declaration, the mod file and the README all say Minecraft 26.4; only Paper's 26.3 is left."""
        declared = declaration()
        declared['minecraft'] = '26.4'
        self.declare(declared)
        self.edit('spikes/body-neoforge/src/main/resources/META-INF/neoforge.mods.toml', '"[26.3,26.4)"',
                  '"[26.4,26.5)"')
        self.edit('README.md', '| Minecraft: Java Edition | 26.3 |', '| Minecraft: Java Edition | 26.4 |')
        self.assert_differences('verified-versions.json: paper.version 26.3, the declaration says minecraft 26.4')

    def test_a_different_server_jar_fails_in_either_place(self):
        for name in ('spikes/body-paper/build.gradle.kts', 'spikes/body-paper/README.md'):
            with self.subTest(name=name):
                text = (self.root / name).read_text(encoding='utf-8')
                self.edit(name, 'paper-26.3-273.jar', 'paper-26.3-274.jar')
                result = self.run_script()
                self.write(name, text)
                self.assertEqual(result.returncode, 1, result.stderr)
                self.assertEqual(result.stdout.splitlines(),
                                 [f'{name}: server jar paper-26.3-274.jar, the declaration says paper-26.3-273.jar'])

    def test_a_different_plugin_api_version_fails(self):
        self.edit('spikes/body-paper/src/main/resources/plugin.yml', "api-version: '26.3'", "api-version: '26.4'")
        self.assert_differences(
            'spikes/body-paper/src/main/resources/plugin.yml: api-version 26.4, the declaration says 26.3')

    def test_a_plugin_api_version_without_quotes_is_read(self):
        self.edit('spikes/body-paper/src/main/resources/plugin.yml', "api-version: '26.3'", 'api-version: 26.3')
        self.assertEqual(self.run_script().returncode, 0)

    def test_a_different_neoforge_version_fails(self):
        self.edit('spikes/body-neoforge/gradle.properties', '=26.3.0.119', '=26.3.0.120')
        self.assert_differences(
            'spikes/body-neoforge/gradle.properties: neoforge.version 26.3.0.120, the declaration says 26.3.0.119')

    def test_a_different_start_of_the_minecraft_range_fails(self):
        self.edit('spikes/body-neoforge/src/main/resources/META-INF/neoforge.mods.toml', '"[26.3,26.4)"',
                  '"[26.4,26.5)"')
        self.assert_differences('spikes/body-neoforge/src/main/resources/META-INF/neoforge.mods.toml: '
                                'minecraft range starts at 26.4, the declaration says 26.3')

    def test_the_neoforge_range_is_not_taken_for_the_minecraft_one(self):
        """The fixture's neoforge dependency starts at 26.2: only the "minecraft" dependency's range counts."""
        self.assertEqual(self.run_script().returncode, 0)

    def test_every_difference_is_listed(self):
        self.edit('spikes/body-paper/build.gradle.kts', '.build.273-', '.build.274-')
        self.edit('spikes/body-neoforge/gradle.properties', '=26.3.0.119', '=26.3.0.120')
        self.assertEqual(len(self.run_script().stdout.splitlines()), 2)


PAPER_API_LINE = 'val paperApi = "io.papermc.paper:paper-api:26.3.build.273-stable"\n'
NEOFORGE_LINE = 'neoforge.version=26.3.0.119\n'
API_VERSION_LINE = "api-version: '26.3'\n"
MINECRAFT_RANGE_LINE = 'versionRange = "[26.3,26.4)"\n'


class CommentLineTest(RepositoryTest):
    """A comment line is not read: an old value quoted or commented out in it does not count. A second value in a live
    line still stops the script with status 2."""

    def assert_passes(self):
        result = self.run_script()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def assert_nothing_compared(self, message):
        result = self.run_script()
        self.assertEqual(result.returncode, 2, result.stdout)
        self.assertEqual(result.stderr.strip(), message)

    def test_an_old_paper_api_coordinate_in_a_comment_line_is_ignored(self):
        for comment in ('// val paperApi = "io.papermc.paper:paper-api:26.2.build.100-stable"\n',
                        '    // Was "io.papermc.paper:paper-api:26.2.build.100-stable" before the move.\n'):
            with self.subTest(comment=comment):
                self.write('spikes/body-paper/build.gradle.kts', PAPER_BUILD + comment)
                self.assert_passes()

    def test_a_paper_api_coordinate_twice_in_live_lines_fails_with_status_2(self):
        self.write('spikes/body-paper/build.gradle.kts',
                   PAPER_BUILD + 'val oldApi = "io.papermc.paper:paper-api:26.2.build.100-stable"\n')
        self.assert_nothing_compared(
            'spikes/body-paper/build.gradle.kts: the paper-api coordinate found 2 times, not once')

    def test_an_old_neoforge_version_in_a_comment_line_is_ignored(self):
        for comment in ('#neoforge.version=26.2.0.1\n', '! neoforge.version=26.2.0.1\n',
                        '  # neoforge.version=26.2.0.1\n'):
            with self.subTest(comment=comment):
                self.write('spikes/body-neoforge/gradle.properties', comment + NEOFORGE_PROPERTIES)
                self.assert_passes()

    def test_a_neoforge_version_twice_in_live_lines_fails_with_status_2(self):
        self.write('spikes/body-neoforge/gradle.properties', NEOFORGE_PROPERTIES + 'neoforge.version=26.2.0.1\n')
        self.assert_nothing_compared(
            'spikes/body-neoforge/gradle.properties: neoforge.version found 2 times, not once')

    def test_a_property_with_spaces_around_the_equals_sign_is_read(self):
        """java.util.Properties.load ignores white space around the separator, so Gradle reads 26.3.0.119 here."""
        self.edit('spikes/body-neoforge/gradle.properties', NEOFORGE_LINE, 'neoforge.version = 26.3.0.119\n')
        self.assert_passes()
        self.edit('spikes/body-neoforge/gradle.properties', 'neoforge.version = 26.3.0.119\n',
                  'neoforge.version = 26.3.0.120\n')
        self.assert_differences(
            'spikes/body-neoforge/gradle.properties: neoforge.version 26.3.0.120, the declaration says 26.3.0.119')

    def test_white_space_before_the_key_is_skipped(self):
        """verified_versions.py:63: "White space before the key and around "=" is skipped, as java.util.Properties.load
        does": an indented key is read, so the file passes (an unread key would stop the script with status 2)."""
        for indent in (' ', '    ', '\t', ' \t '):
            with self.subTest(indent=repr(indent)):
                self.write('spikes/body-neoforge/gradle.properties', indent + NEOFORGE_PROPERTIES.split('\n')[1] + '\n')
                self.assert_passes()

    def test_a_colon_or_a_bare_space_as_the_separator_is_not_read_and_stops_the_script(self):
        """verified_versions.py:66: "A ":" or a bare space as the separator is not read: such a file stops the script",
        that is, exit 2 (lines 22-24), though the declaration agrees with the version written."""
        for separator in (': ', ':', ' '):
            with self.subTest(separator=repr(separator)):
                self.write('spikes/body-neoforge/gradle.properties',
                           f'neoforge.version{separator}26.3.0.119\norg.gradle.jvmargs=-Xmx2g\n')
                result = self.run_script()
                self.assertEqual(result.returncode, 2, result.stdout)

    def test_an_old_api_version_in_a_comment_line_is_ignored(self):
        self.edit('spikes/body-paper/src/main/resources/plugin.yml', API_VERSION_LINE,
                  "# api-version: '26.2'\n" + API_VERSION_LINE)
        self.assert_passes()

    def test_an_api_version_twice_in_live_lines_fails_with_status_2(self):
        self.edit('spikes/body-paper/src/main/resources/plugin.yml', API_VERSION_LINE,
                  API_VERSION_LINE + "api-version: '26.2'\n")
        self.assert_nothing_compared(
            'spikes/body-paper/src/main/resources/plugin.yml: api-version found 2 times, not once')

    def test_a_nested_api_version_is_not_read(self):
        """verified_versions.py:74: "A top-level key, so at the start of its line": an indented api-version, under
        another key, is no second api-version and is never the one read. With none at the top the script stops (2)."""
        nested = "commands:\n  companion:\n    api-version: '26.2'\n"
        self.edit('spikes/body-paper/src/main/resources/plugin.yml', 'commands:\n  companion:\n', nested)
        self.assert_passes()
        self.edit('spikes/body-paper/src/main/resources/plugin.yml', API_VERSION_LINE, '')
        self.edit('spikes/body-paper/src/main/resources/plugin.yml', "api-version: '26.2'", "api-version: '26.3'")
        self.assertEqual(self.run_script().returncode, 2)

    def test_an_old_minecraft_range_in_a_comment_line_is_ignored(self):
        self.edit('spikes/body-neoforge/src/main/resources/META-INF/neoforge.mods.toml', MINECRAFT_RANGE_LINE,
                  '# versionRange = "[26.2,26.3)"\n' + MINECRAFT_RANGE_LINE)
        self.assert_passes()

    def test_two_minecraft_dependencies_in_live_lines_fail_with_status_2(self):
        self.write('spikes/body-neoforge/src/main/resources/META-INF/neoforge.mods.toml', MOD_FILE
                   + '\n[[dependencies.hallonia_spike]]\nmodId = "minecraft"\nversionRange = "[26.2,26.3)"\n')
        self.assert_nothing_compared('spikes/body-neoforge/src/main/resources/META-INF/neoforge.mods.toml: '
                                     'no single "minecraft" dependency with a versionRange')


class DeclarationTest(RepositoryTest):
    def test_each_missing_field_fails_naming_it(self):
        for platform, path in (('', 'minecraft'), ('', 'declared_on'), ('paper', 'status'), ('paper', 'version'), ('paper', 'build'),
                               ('paper', 'channel'), ('paper', 'api_version'), ('paper', 'checks'),
                               ('paper', 'played_cases'), ('neoforge', 'version'), ('neoforge', 'built_by'),
                               ('neoforge', 'checks'), ('neoforge', 'five_run_record'), ('neoforge', 'played_cases'),
                               ('neoforge', 'since_last_run')):
            with self.subTest(platform=platform, path=path):
                declared = declaration()
                del (declared[platform] if platform else declared)[path]
                self.declare(declared)
                result = self.run_script()
                self.assertEqual(result.returncode, 1)
                name = f'{platform}.{path}' if platform else path
                self.assertTrue(any(line.startswith(f'verified-versions.json: {name}') for line in
                                    result.stdout.splitlines()), result.stdout)

    def test_a_missing_field_inside_the_check_run_is_named(self):
        declared = declaration()
        del declared['paper']['checks']['commit']
        self.declare(declared)
        self.assert_differences('verified-versions.json: paper.checks.commit is missing')

    def test_each_number_of_the_check_runs_is_named_when_missing(self):
        for platform, path in (('paper', 'checks.full_runs'), ('paper', 'checks.as_expected'),
                               ('neoforge', 'checks.last_recorded_result.passed'),
                               ('neoforge', 'checks.last_recorded_result.of'),
                               ('neoforge', 'checks.last_recorded_result.known_gaps_failed'),
                               ('neoforge', 'checks.last_recorded_result.either_way_failed'),
                               ('neoforge', 'checks.last_recorded_result.either_way_passed'),
                               ('neoforge', 'checks.summary_line')):
            with self.subTest(platform=platform, path=path):
                declared = declaration()
                *parents, last = path.split('.')
                place = declared[platform]
                for key in parents:
                    place = place[key]
                del place[last]
                self.declare(declared)
                self.assert_differences(f'verified-versions.json: {platform}.{path} is missing')

    def test_a_number_of_0_is_not_missing(self):
        declared = declaration()
        declared['neoforge']['checks']['last_recorded_result']['either_way_failed'] = 0
        self.declare(declared)
        self.assertEqual(self.run_script().returncode, 0)

    def test_an_empty_field_counts_as_missing(self):
        declared = declaration()
        declared['paper']['played_cases'][0]['id'] = ''
        self.declare(declared)
        self.assert_differences('verified-versions.json: paper.played_cases[0].id is missing')

    def test_a_missing_field_in_the_second_played_case_is_named(self):
        declared = declaration()
        del declared['paper']['played_cases'][1]['commit']
        self.declare(declared)
        self.assert_differences('verified-versions.json: paper.played_cases[1].commit is missing')

    def test_each_field_of_a_played_case_is_needed(self):
        for key in ('id', 'document', 'result', 'commit', 'played_on'):
            with self.subTest(key=key):
                declared = declaration()
                del declared['paper']['played_cases'][0][key]
                self.declare(declared)
                self.assert_differences(f'verified-versions.json: paper.played_cases[0].{key} is missing')

    def test_an_empty_list_of_played_cases_counts_as_missing(self):
        declared = declaration()
        declared['paper']['played_cases'] = []
        self.declare(declared)
        self.assert_differences('verified-versions.json: paper.played_cases is missing')

    def test_one_played_case_not_in_a_list_fails(self):
        declared = declaration()
        declared['paper']['played_cases'] = declared['paper']['played_cases'][0]
        self.declare(declared)
        self.assert_differences('verified-versions.json: paper.played_cases is not a list of cases')

    def test_a_status_that_is_not_one_of_the_two_words_fails(self):
        declared = declaration()
        declared['neoforge']['status'] = 'built'
        self.declare(declared)
        self.assert_differences(
            'verified-versions.json: neoforge.status is "built", not one of "verified", "built, not verified"',
            'README.md: NeoForge shows built, not verified, the declaration says built')

    def test_a_platform_declared_verified_needs_a_check_run_and_a_played_case(self):
        declared = declaration()
        declared['neoforge']['status'] = 'verified'
        self.declare(declared)
        result = self.run_script()
        self.assertEqual(result.returncode, 1)
        self.assertIn('verified-versions.json: neoforge.checks.commit is missing', result.stdout.splitlines())
        self.assertIn('verified-versions.json: neoforge.played_cases is not a list of cases', result.stdout.splitlines())

    def test_a_declaration_that_is_not_json_fails_with_status_2(self):
        self.write('verified-versions.json', '{"minecraft": "26.3",')
        result = self.run_script()
        self.assertEqual(result.returncode, 2)
        self.assertIn('verified-versions.json: not valid JSON', result.stderr)

    def test_a_declaration_that_is_a_list_fails_on_every_field(self):
        self.write('verified-versions.json', '[]')
        result = self.run_script()
        self.assertEqual(result.returncode, 1)
        self.assertEqual(result.stdout.splitlines()[0], 'verified-versions.json: minecraft is missing')


class ReadmeTest(RepositoryTest):
    def test_a_different_minecraft_version_shown_fails(self):
        self.edit('README.md', '| Minecraft: Java Edition | 26.3 |', '| Minecraft: Java Edition | 26.4 |')
        self.assert_differences('README.md: Minecraft: Java Edition shows 26.4, the declaration says 26.3')

    def test_a_different_paper_build_shown_fails(self):
        self.edit('README.md', '| 26.3, build 273, stable |', '| 26.3, build 274, stable |')
        self.assert_differences(
            'README.md: Paper shows 26.3, build 274, stable, the declaration says 26.3, build 273, stable')

    def test_a_different_neoforge_version_shown_fails(self):
        self.edit('README.md', '| 26.3.0.119 |', '| 26.3.0.120 |')
        self.assert_differences('README.md: NeoForge shows 26.3.0.120, the declaration says 26.3.0.119')

    def test_a_different_status_shown_fails(self):
        self.edit('README.md', '| 26.3.0.119 | built, not verified |', '| 26.3.0.119 | verified |')
        self.assert_differences('README.md: NeoForge shows verified, the declaration says built, not verified')

    def test_a_row_taken_out_fails(self):
        self.edit('README.md', '| NeoForge | 26.3.0.119 | built, not verified |\n', '')
        self.assert_differences('README.md: no NeoForge row under "## Verified versions"')

    def test_no_section_fails(self):
        self.edit('README.md', '## Verified versions', '## Versions')
        self.assert_differences('README.md: no section "## Verified versions"')

    def test_a_table_in_the_next_section_is_not_read(self):
        """The fixture's Documents section has a Paper row that differs; the README passes all the same."""
        self.assertEqual(self.run_script().returncode, 0)


class NothingToCompareTest(RepositoryTest):
    def test_each_missing_file_fails_with_status_2(self):
        for name in ('verified-versions.json', 'spikes/body-paper/build.gradle.kts', 'spikes/body-paper/README.md',
                     'spikes/body-paper/src/main/resources/plugin.yml', 'spikes/body-neoforge/gradle.properties',
                     'spikes/body-neoforge/src/main/resources/META-INF/neoforge.mods.toml', 'README.md'):
            with self.subTest(name=name):
                path = self.root / name
                text = path.read_text(encoding='utf-8')
                path.unlink()
                result = self.run_script()
                path.write_text(text, encoding='utf-8')
                self.assertEqual(result.returncode, 2)
                self.assertEqual(result.stderr.strip(), f'{name}: no such file, so nothing was compared')

    def test_a_paper_build_file_without_the_api_coordinate_fails_with_status_2(self):
        self.edit('spikes/body-paper/build.gradle.kts', 'io.papermc.paper:paper-api', 'io.papermc.paper:paper-server')
        result = self.run_script()
        self.assertEqual(result.returncode, 2)
        self.assertEqual(result.stderr.strip(),
                         'spikes/body-paper/build.gradle.kts: the paper-api coordinate found 0 times, not once')

    def test_a_server_jar_not_named_once_fails_with_status_2(self):
        for name, old, new, message in (
                ('spikes/body-paper/build.gradle.kts', ': server/paper-26.3-273.jar.', '.',
                 'spikes/body-paper/build.gradle.kts: the server jar in a comment found 0 times, not once'),
                ('spikes/body-paper/build.gradle.kts', '// The version',
                 '// Was server/paper-26.2-100.jar.\n// The version',
                 'spikes/body-paper/build.gradle.kts: the server jar in a comment found 2 times, not once'),
                ('spikes/body-paper/README.md', '1. Put `paper-26.3-273.jar` in `server/`', '1. Get the jar',
                 'spikes/body-paper/README.md: the server jar in "Put `paper-....jar` in `server/`" found 0 times,'
                 ' not once')):
            with self.subTest(name=name, new=new):
                text = (self.root / name).read_text(encoding='utf-8')
                self.edit(name, old, new)
                result = self.run_script()
                self.write(name, text)
                self.assertEqual(result.returncode, 2)
                self.assertEqual(result.stderr.strip(), message)

    def test_a_plugin_file_without_an_api_version_fails_with_status_2(self):
        self.edit('spikes/body-paper/src/main/resources/plugin.yml', "api-version: '26.3'\n", '')
        result = self.run_script()
        self.assertEqual(result.returncode, 2)
        self.assertEqual(result.stderr.strip(),
                         'spikes/body-paper/src/main/resources/plugin.yml: api-version found 0 times, not once')

    def test_a_mod_file_without_a_minecraft_dependency_fails_with_status_2(self):
        self.edit('spikes/body-neoforge/src/main/resources/META-INF/neoforge.mods.toml', 'modId = "minecraft"',
                  'modId = "other"')
        self.assertEqual(self.run_script().returncode, 2)

    def test_no_root_given_fails_with_status_2(self):
        result = subprocess.run([sys.executable, str(SCRIPT)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 2)


if __name__ == '__main__':
    unittest.main()
