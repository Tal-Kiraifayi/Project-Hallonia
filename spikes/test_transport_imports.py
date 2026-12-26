"""Tests for transport_imports: what counts as naming a Paper, Bukkit or Adventure type, and the exit status of each case.
Each test writes its own small Java files in a temporary folder.

    python test_transport_imports.py
"""

import pathlib
import subprocess
import sys
import tempfile
import time
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).parent))
import transport_imports  # noqa: E402  (the path line above has to come first)

SCRIPT = pathlib.Path(__file__).parent / 'transport_imports.py'
CLEAN = 'package dev.hallonia.spike.paper.transport;\n\nimport com.google.gson.Gson;\n\nfinal class Clean {\n}\n'


def run(folder):
    return subprocess.run([sys.executable, str(SCRIPT), str(folder)], capture_output=True, text=True)


class FolderTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.folder = pathlib.Path(self.temporary.name)

    def tearDown(self):
        self.temporary.cleanup()

    def write(self, name, text):
        path = self.folder / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding='utf-8')
        return path


class ForbiddenNamesTest(FolderTest):
    def test_clean_files_pass_with_status_0(self):
        self.write('Clean.java', CLEAN)
        result = run(self.folder)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout, '')

    def test_each_forbidden_import_fails_with_status_1_naming_file_and_line(self):
        for package in ('io.papermc.paper.Thing', 'org.bukkit.Bukkit', 'net.kyori.adventure.text.Component'):
            with self.subTest(package=package):
                path = self.write('Bad.java', f'package x;\n\nimport {package};\n')
                result = run(self.folder)
                self.assertEqual(result.returncode, 1)
                self.assertEqual(result.stdout.strip(), f'{path}:3: import {package};')

    def test_a_static_import_fails(self):
        self.write('Bad.java', 'import static org.bukkit.Bukkit.getServer;\n')
        self.assertEqual(run(self.folder).returncode, 1)

    def test_a_fully_qualified_name_in_code_fails(self):
        path = self.write('Bad.java', 'final class Bad {\n    Object server = org.bukkit.Bukkit.getServer();\n}\n')
        result = run(self.folder)
        self.assertEqual(result.returncode, 1)
        self.assertIn(f'{path}:2:', result.stdout)

    def test_a_file_in_a_sub_folder_is_read(self):
        self.write('Clean.java', CLEAN)
        self.write('deeper/Bad.java', 'import net.kyori.adventure.text.Component;\n')
        self.assertEqual(run(self.folder).returncode, 1)

    def test_every_line_found_is_listed(self):
        self.write('Bad.java', 'import org.bukkit.A;\nimport org.bukkit.B;\n')
        self.assertEqual(len(transport_imports.forbidden_names(self.folder)), 2)

    def test_spaces_around_the_dot_fail(self):
        """JLS 25, chapter 3: Java allows whitespace between a name's parts; the name is the same."""
        path = self.write('Bad.java', 'package x;\n\nimport org . bukkit.Bukkit;\n')
        result = run(self.folder)
        self.assertEqual(result.returncode, 1)
        self.assertIn(f'{path}:3:', result.stdout)

    def test_a_name_split_across_lines_fails_naming_its_first_line(self):
        path = self.write('Bad.java', 'package x;\n\nimport net.\n    kyori.adventure.text.Component;\n')
        result = run(self.folder)
        self.assertEqual(result.returncode, 1)
        self.assertIn(f'{path}:3:', result.stdout)

    def test_a_comment_between_the_parts_fails(self):
        self.write('Bad.java', 'import io/* a comment */.papermc.paper.Thing;\n')
        self.assertEqual(run(self.folder).returncode, 1)

    def test_a_name_only_in_a_comment_fails_naming_its_line(self):
        """transport_imports.py:5-8: a forbidden name counts anywhere, a comment included."""
        path = self.write('Clean.java', 'final class Clean {\n// org.bukkit.Bukkit\n}\n')
        result = run(self.folder)
        self.assertEqual(result.returncode, 1)
        self.assertEqual(result.stdout.strip(), f'{path}:2: // org.bukkit.Bukkit')

    def test_a_line_comment_between_the_parts_fails_naming_its_first_line(self):
        """transport_imports.py:7-8 and 17: Java allows a // comment between a name's parts. Lines 29-30: the hit is
        given by the line the name starts on, which is line 1."""
        path = self.write('Bad.java', 'import org // note\n.bukkit.Bukkit;\n')
        result = run(self.folder)
        self.assertEqual(result.returncode, 1)
        self.assertIn(f'{path}:1:', result.stdout)
        self.assertNotIn(f'{path}:2:', result.stdout)

    def test_one_hit_per_line_listed_in_file_order_then_line_order(self):
        """transport_imports.py:29-30: a line with two names is listed once; files in order, then lines in order."""
        z = self.write('Z.java', 'import org.bukkit.Z;\n')
        a = self.write('A.java', 'package x;\nimport org.bukkit.A; import net.kyori.B;\nimport io.papermc.C;\n')
        self.assertEqual(transport_imports.forbidden_names(self.folder), [
            f'{a}:2: import org.bukkit.A; import net.kyori.B;', f'{a}:3: import io.papermc.C;',
            f'{z}:1: import org.bukkit.Z;'])

    def test_a_comment_ends_at_its_first_close_so_clean_names_beside_it_pass(self):
        self.write('Clean.java', 'import org/* first */.example.Type;\nimport com/* second */.bukkit.Other;\n')
        self.assertEqual(run(self.folder).returncode, 0)

    def test_many_empty_comments_before_a_clean_name_end_quickly(self):
        self.write('Clean.java', 'import org' + '/**/' * 40 + '.example.Type;\n')
        started = time.monotonic()
        self.assertEqual(run(self.folder).returncode, 0)
        self.assertLess(time.monotonic() - started, 5)

    def test_a_name_that_only_starts_like_one_is_not_found(self):
        self.write('Clean.java', 'import org.bukkitish.Thing;\nimport net.kyorix.Other;\nimport com.io.papermcs.X;\n')
        self.assertEqual(run(self.folder).returncode, 0)


class NothingToCheckTest(FolderTest):
    def test_a_missing_folder_fails_with_status_2(self):
        self.assertEqual(run(self.folder / 'not-there').returncode, 2)

    def test_a_folder_with_no_java_file_fails_with_status_2(self):
        self.write('notes.txt', 'org.bukkit is mentioned here but this is not Java\n')
        self.assertEqual(run(self.folder).returncode, 2)

    def test_no_folder_given_fails_with_status_2(self):
        result = subprocess.run([sys.executable, str(SCRIPT)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 2)


if __name__ == '__main__':
    unittest.main()
