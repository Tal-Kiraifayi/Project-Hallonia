"""Tests for package_circles: which uses make a circle between packages, and the message and exit status of each case.
Each test writes its own small Java tree in a temporary folder.

    python test_package_circles.py
"""

import pathlib
import subprocess
import sys
import tempfile
import unittest

SCRIPT = pathlib.Path(__file__).parent / 'package_circles.py'
ROOT = 'dev.demo.paper'


class TreeTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.folder = pathlib.Path(self.temporary.name)

    def tearDown(self):
        self.temporary.cleanup()

    def java(self, package, name, body=''):
        """Writes class `name` into `package` ('' for the flat one); `body` goes inside the class."""
        folder = self.folder / package.replace('.', '/') if package else self.folder
        folder.mkdir(parents=True, exist_ok=True)
        full = ROOT + ('.' + package if package else '')
        text = f'package {full};\n\n{body}\n'
        (folder / f'{name}.java').write_text(text, encoding='utf-8')

    def run_guard(self):
        return subprocess.run([sys.executable, str(SCRIPT), str(self.folder)], capture_output=True, text=True)


class CircleTest(TreeTest):
    def test_no_circle_exits_0_with_one_summary_line(self):
        self.java('a', 'A', 'public class A {}')
        self.java('b', 'B', f'import {ROOT}.a.A;\nclass B {{}}')
        self.java('', 'Flat', f'import {ROOT}.b.B;\nclass Flat {{}}')
        result = self.run_guard()
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(1, len(result.stdout.splitlines()))
        self.assertTrue(result.stdout.startswith('No circle'))

    def test_direct_circle_names_both_packages_and_a_file_line_each(self):
        self.java('a', 'A', f'\nimport {ROOT}.b.B;\nclass A {{}}')
        self.java('b', 'B', f'import {ROOT}.a.A;\nclass B {{}}')
        result = self.run_guard()
        self.assertEqual(1, result.returncode)
        self.assertIn('a -> b -> a', result.stdout)
        self.assertIn('a uses b: a/A.java:4', result.stdout)
        self.assertIn('b uses a: b/B.java:3', result.stdout)

    def test_circle_round_three_corners(self):
        self.java('a', 'A', f'import {ROOT}.b.B;\nclass A {{}}')
        self.java('b', 'B', f'import {ROOT}.c.C;\nclass B {{}}')
        self.java('c', 'C', f'import {ROOT}.a.A;\nclass C {{}}')
        result = self.run_guard()
        self.assertEqual(1, result.returncode)
        self.assertIn('a -> b -> c -> a', result.stdout)
        for link in ('a uses b', 'b uses c', 'c uses a'):
            self.assertIn(link, result.stdout)

    def test_a_name_only_in_a_comment_string_or_text_block_is_no_use(self):
        self.java('a', 'A', f'import {ROOT}.b.B;\nclass A {{}}')
        self.java('b', 'B', f'// {ROOT}.a.A\n/* import {ROOT}.a.A; */\n/** {{@link {ROOT}.a.A}} */\n'
                            f'class B {{ String s = "{ROOT}.a.A"; String t = """\n{ROOT}.a.A\n"""; }}')
        self.assertEqual(0, self.run_guard().returncode)

    def test_static_import_counts(self):
        self.java('a', 'A', f'import static {ROOT}.b.B.help;\nclass A {{}}')
        self.java('b', 'B', f'import {ROOT}.a.A;\nclass B {{}}')
        self.assertEqual(1, self.run_guard().returncode)

    def test_full_name_in_code_counts(self):
        self.java('a', 'A', f'class A {{ {ROOT}.b.B b; }}')
        self.java('b', 'B', f'class B {{ Object o = new {ROOT}.a.A(); }}')
        result = self.run_guard()
        self.assertEqual(1, result.returncode)
        self.assertIn('a/A.java:3', result.stdout)

    def test_use_inside_one_package_is_no_use(self):
        self.java('a', 'A', f'import {ROOT}.a.Other;\nclass A {{}}')
        self.assertEqual(0, self.run_guard().returncode)

    def test_flat_package_is_a_package_so_a_sorted_one_using_it_makes_a_circle(self):
        self.java('', 'Flat', f'import {ROOT}.a.A;\nclass Flat {{}}')
        self.java('a', 'A', f'import {ROOT}.Flat;\nclass A {{}}')
        result = self.run_guard()
        self.assertEqual(1, result.returncode)
        self.assertIn('(flat) uses a: Flat.java:3', result.stdout)
        self.assertIn('a uses (flat): a/A.java:3', result.stdout)

    def test_flat_package_using_sorted_ones_one_way_is_fine(self):
        self.java('', 'Flat', f'import {ROOT}.a.A;\nclass Flat {{}}')
        self.java('a', 'A', 'class A {}')
        self.assertEqual(0, self.run_guard().returncode)

    def test_names_outside_the_root_are_no_use(self):
        self.java('a', 'A', 'import org.bukkit.Location;\nimport java.util.List;\nclass A {}')
        self.assertEqual(0, self.run_guard().returncode)

    def test_escaped_quotes_in_a_text_block_do_not_end_it_early(self):
        self.java('a', 'A', f'import {ROOT}.b.B;\nclass A {{}}')
        self.java('b', 'B', 'class B { String t = """\n \\""" and \\\\ \n"""; }\n'
                            f'class C {{ {ROOT}.a.A a; }}')
        self.assertEqual(1, self.run_guard().returncode)

    def test_wildcard_import_of_the_flat_package_counts(self):
        self.java('', 'Flat', f'import {ROOT}.a.A;\nclass Flat {{}}')
        self.java('a', 'A', f'import {ROOT}.*;\nclass A {{}}')
        self.assertEqual(1, self.run_guard().returncode)

    def test_static_wildcard_import_of_a_flat_class_counts(self):
        self.java('', 'Flat', f'import {ROOT}.a.A;\nclass Flat {{}}')
        self.java('a', 'A', f'import static {ROOT}.Flat.*;\nclass A {{}}')
        self.assertEqual(1, self.run_guard().returncode)

    def test_wildcard_import_of_a_sorted_package_counts(self):
        self.java('a', 'A', f'import {ROOT}.b.*;\nclass A {{}}')
        self.java('b', 'B', f'import {ROOT}.a.*;\nclass B {{}}')
        self.assertEqual(1, self.run_guard().returncode)

    def test_the_package_line_is_no_use(self):
        self.java('', 'Flat', f'import {ROOT}.a.A;\nclass Flat {{}}')
        self.java('a', 'A', 'class A {}')
        result = self.run_guard()
        self.assertEqual(0, result.returncode, result.stdout)
        self.assertIn('2 package(s)', result.stdout)

    def test_windows_line_ends_keep_the_line_numbers(self):
        self.java('a', 'A', f'import {ROOT}.b.B;\nclass A {{}}')
        (self.folder / 'b').mkdir()
        (self.folder / 'b' / 'B.java').write_bytes(
            f'package {ROOT}.b;\r\n\r\nimport {ROOT}.a.A;\r\nclass B {{}}\r\n'.encode())
        result = self.run_guard()
        self.assertEqual(1, result.returncode)
        self.assertIn('b uses a: b/B.java:3', result.stdout)

    def test_lines_above_the_package_line_keep_the_line_numbers(self):
        self.java('a', 'A', f'import {ROOT}.b.B;\nclass A {{}}')
        self.java('b', 'B', f'import {ROOT}.a.A;\nclass B {{}}')
        file = self.folder / 'a' / 'A.java'
        file.write_text('/* a licence */\n\n\n' + file.read_text(encoding='utf-8'), encoding='utf-8')
        self.assertIn('a uses b: a/A.java:6', self.run_guard().stdout)

    def test_a_double_quote_char_literal_does_not_open_a_string(self):
        self.java('a', 'A', f'import {ROOT}.b.B;\nclass A {{}}')
        self.java('b', 'B', f"class B {{ char q = '\"'; {ROOT}.a.A a; }}")
        self.assertEqual(1, self.run_guard().returncode)

    def test_missing_folder_or_no_java_file_exits_2(self):
        self.assertEqual(2, self.run_guard().returncode)
        missing = subprocess.run(
            [sys.executable, str(SCRIPT), str(self.folder / 'nope')], capture_output=True, text=True)
        self.assertEqual(2, missing.returncode)


if __name__ == '__main__':
    unittest.main()
