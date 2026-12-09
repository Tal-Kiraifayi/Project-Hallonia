"""Tests for companion_name_reads: what counts as reading the companion's name from anywhere but the companion, and the
exit status of each case. Each test writes its own small Java files in a temporary folder.

    python test_companion_name_reads.py
"""

import pathlib
import subprocess
import sys
import tempfile
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).parent))
import companion_name_reads  # noqa: E402  (the path line above has to come first)

SCRIPT = pathlib.Path(__file__).parent / 'companion_name_reads.py'
DEFINITION = ('package dev.hallonia.spike.paper;\n\nfinal class DemoMode {\n'
              '    static final String COMPANION_NAME = "Ranger";\n\n'
              '    void join() {\n        DemoCompanion.joining(COMPANION_NAME);\n    }\n}\n')
CLEAN = 'package dev.hallonia.spike.paper;\n\nfinal class Clean {\n    String line(String name) {\n        return name + " waits.";\n    }\n}\n'


def run(folder):
    return subprocess.run([sys.executable, str(SCRIPT), str(folder)], capture_output=True, text=True)


class FolderTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.folder = pathlib.Path(self.temporary.name)
        self.write('DemoMode.java', DEFINITION)

    def tearDown(self):
        self.temporary.cleanup()

    def write(self, name, text):
        path = self.folder / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding='utf-8')
        return path

    def found(self):
        return companion_name_reads.name_reads(self.folder)


class ReadsTest(FolderTest):
    def test_the_definition_and_clean_files_pass_with_status_0(self):
        self.write('Clean.java', CLEAN)
        result = run(self.folder)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(result.stdout, '')

    def test_a_read_of_the_former_constant_fails_with_status_1_naming_file_and_line(self):
        path = self.write('Report.java', 'final class Report {\n    String line() {\n        return DemoCompanion.NAME + " ok";\n'
                                         '    }\n}\n')
        result = run(self.folder)
        self.assertEqual(result.returncode, 1)
        self.assertEqual(result.stdout.strip(), f'{path}:3: return DemoCompanion.NAME + " ok";')

    def test_the_former_constant_fails_in_the_defining_file_too(self):
        path = self.write('DemoMode.java', DEFINITION.replace('joining(COMPANION_NAME)', 'joining(DemoCompanion.NAME)'))
        self.assertEqual(self.found(), [f'{path}:7: DemoCompanion.joining(DemoCompanion.NAME);'])

    def test_a_read_of_the_definition_outside_its_file_fails(self):
        for read in ('DemoMode.COMPANION_NAME', 'dev.hallonia.spike.paper.DemoMode.COMPANION_NAME', 'COMPANION_NAME'):
            with self.subTest(read=read):
                path = self.write('Rule.java', f'final class Rule {{\n    String name = {read};\n}}\n')
                self.assertEqual(self.found(), [f'{path}:2: String name = {read};'])

    def test_a_static_import_of_the_definition_fails(self):
        path = self.write('Rule.java', 'import static dev.hallonia.spike.paper.DemoMode.COMPANION_NAME;\n\nfinal class Rule {\n}\n')
        self.assertEqual(self.found(), [f'{path}:1: import static dev.hallonia.spike.paper.DemoMode.COMPANION_NAME;'])

    def test_the_definition_read_bare_after_an_import_on_demand_fails(self):
        path = self.write('Rule.java', 'import static dev.hallonia.spike.paper.DemoMode.*;\n\nfinal class Rule {\n'
                                       '    String name = COMPANION_NAME;\n}\n')
        self.assertEqual(self.found(), [f'{path}:4: String name = COMPANION_NAME;'])

    def test_spaces_around_the_dot_fail(self):
        """JLS 25, chapter 3: Java allows whitespace between a name's parts; the name is the same."""
        path = self.write('Rule.java', 'final class Rule {\n    String name = DemoCompanion . NAME;\n}\n')
        self.assertEqual(self.found(), [f'{path}:2: String name = DemoCompanion . NAME;'])

    def test_a_name_split_across_lines_fails_naming_its_first_line(self):
        path = self.write('Rule.java', 'final class Rule {\n    String name = DemoCompanion.\n        NAME;\n}\n')
        self.assertEqual(self.found(), [f'{path}:2: String name = DemoCompanion.'])

    def test_a_comment_between_the_parts_fails(self):
        path = self.write('Rule.java', 'final class Rule {\n    String name = DemoCompanion/* a comment */.NAME;\n}\n')
        self.assertEqual(self.found(), [f'{path}:2: String name = DemoCompanion/* a comment */.NAME;'])

    def test_a_longer_name_that_starts_like_one_is_not_found(self):
        self.write('Rule.java', 'final class Rule {\n    String a = DemoCompanion.NAMES;\n    String b = MY_COMPANION_NAME_X;\n'
                                '    String c = "stranger";\n    String d = "Rangers";\n}\n')
        self.assertEqual(self.found(), [])

    def test_the_name_in_a_string_fails(self):
        path = self.write('Rule.java', 'final class Rule {\n    String line = "Ranger cannot keep up.";\n}\n')
        self.assertEqual(self.found(), [f'{path}:2: String line = "Ranger cannot keep up.";'])

    def test_the_name_in_a_text_block_fails_naming_its_own_line(self):
        path = self.write('Rule.java', 'final class Rule {\n    String line = """\n        Ranger waits.\n        """;\n}\n')
        self.assertEqual(self.found(), [f'{path}:3: Ranger waits.'])

    def test_comment_marks_inside_a_text_block_start_no_comment(self):
        """A quote and then comment marks inside a text block: read as plain strings, the quote would end one and the
        marks start a comment that hides the name on the next line."""
        path = self.write('Rule.java', 'final class Rule {\n    String line = """\n        They said "/* and // here.\n'
                                       '        Ranger waits.\n        """;\n}\n')
        self.assertEqual(self.found(), [f'{path}:4: Ranger waits.'])

    def test_the_name_as_a_name_in_code_fails(self):
        path = self.write('Rule.java', 'final class Rule {\n    void Ranger() {\n    }\n}\n')
        self.assertEqual(self.found(), [f'{path}:2: void Ranger() {{'])

    def test_the_name_in_a_comment_is_not_read(self):
        self.write('Rule.java', 'final class Rule {\n    // Ranger waits.\n    /* Ranger waits. */\n'
                                '    /**\n     * "Ranger cannot keep up with you."\n     */\n    void line() {\n    }\n}\n')
        self.assertEqual(self.found(), [])

    def test_a_comment_marker_inside_a_string_starts_no_comment(self):
        path = self.write('Rule.java', 'final class Rule {\n    String a = "http://example"; String b = "Ranger";\n'
                                       '    String c = "/*"; String d = "Ranger"; String e = "*/";\n}\n')
        self.assertEqual(self.found(), [f'{path}:2: String a = "http://example"; String b = "Ranger";',
                                        f'{path}:3: String c = "/*"; String d = "Ranger"; String e = "*/";'])

    def test_a_quote_inside_a_character_literal_or_an_escape_ends_no_string(self):
        path = self.write('Rule.java', 'final class Rule {\n    char q = \'"\';\n    String s = "say \\"hi\\"";\n'
                                       '    String t = "Ranger";\n}\n')
        self.assertEqual(self.found(), [f'{path}:4: String t = "Ranger";'])

    def test_a_second_literal_in_the_defining_file_fails_and_the_definition_does_not(self):
        path = self.write('DemoMode.java', DEFINITION.replace('joining(COMPANION_NAME)', 'joining("Ranger")'))
        self.assertEqual(self.found(), [f'{path}:7: DemoCompanion.joining("Ranger");'])

    def test_a_file_named_like_the_defining_one_in_a_sub_folder_is_not_exempt(self):
        path = self.write('deeper/DemoMode.java', DEFINITION)
        self.assertEqual(self.found(), [f'{path}:4: static final String COMPANION_NAME = "Ranger";',
                                        f'{path}:7: DemoCompanion.joining(COMPANION_NAME);'])

    def test_every_line_found_is_listed_and_a_line_with_two_reads_once(self):
        self.write('Rule.java', 'final class Rule {\n    String a = DemoCompanion.NAME + "Ranger";\n    String b = "Ranger";\n}\n')
        self.assertEqual(len(self.found()), 2)


class NothingToCheckTest(FolderTest):
    def test_a_missing_folder_fails_with_status_2(self):
        self.assertEqual(run(self.folder / 'not-there').returncode, 2)

    def test_a_folder_with_no_java_file_fails_with_status_2(self):
        empty = self.folder / 'empty'
        empty.mkdir()
        (empty / 'notes.txt').write_text('DemoCompanion.NAME is mentioned here but this is not Java\n', encoding='utf-8')
        self.assertEqual(run(empty).returncode, 2)

    def test_no_folder_given_fails_with_status_2(self):
        result = subprocess.run([sys.executable, str(SCRIPT)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 2)


if __name__ == '__main__':
    unittest.main()
