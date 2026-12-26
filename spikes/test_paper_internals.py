"""Tests for paper_internals: what counts as a place of "Paper internals used" (loop contract, section 10), what does
not, the count printed and the exit status. Each test writes its own small Java files in a temporary folder; every
expected count is worked out from the contract's definition and the file the test wrote.

    python test_paper_internals.py
"""

import pathlib
import subprocess
import sys
import tempfile
import unittest

SCRIPT = pathlib.Path(__file__).parent / 'paper_internals.py'
CLEAN = 'package dev.hallonia.spike.paper;\n\nimport org.bukkit.Bukkit;\nimport java.util.List;\n\nfinal class Clean {\n}\n'


def run(*folders):
    return subprocess.run([sys.executable, str(SCRIPT), *map(str, folders)], capture_output=True, text=True)


class CountTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.main = pathlib.Path(self.temporary.name) / 'main'
        self.core = pathlib.Path(self.temporary.name) / 'core'
        self.main.mkdir()
        self.core.mkdir()
        (self.core / 'Core.java').write_text('package c;\n\nfinal class Core {\n}\n', encoding='utf-8')

    def tearDown(self):
        self.temporary.cleanup()

    def write(self, name, text, folder=None):
        path = (folder or self.main) / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding='utf-8')
        return path

    def count(self, result):
        return int(result.stdout.strip().splitlines()[-1].rsplit(': ', 1)[1])

    def test_the_public_api_only_counts_0_and_exits_0(self):
        self.write('Clean.java', CLEAN)
        result = run(self.main, self.core)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout, 'Paper internals used: 0\n')

    def test_each_internal_root_imported_is_one_place_with_file_and_line(self):
        for name in ('net.minecraft.world.entity.Entity', 'org.bukkit.craftbukkit.CraftServer', 'com.mojang.authlib.GameProfile'):
            with self.subTest(name=name):
                path = self.write('Bad.java', f'package x;\n\nimport {name};\n')
                result = run(self.main, self.core)
                self.assertEqual(result.returncode, 1)
                self.assertEqual(result.stdout, f'{path}:3: import {name};\nPaper internals used: 1\n')

    def test_a_static_import_and_a_fully_qualified_name_in_code_each_count(self):
        self.write('Bad.java', 'import static net.minecraft.SharedConstants.TICKS_PER_SECOND;\n'
                               'final class Bad {\n    Object s = org.bukkit.craftbukkit.CraftServer.class;\n}\n')
        result = run(self.main, self.core)
        self.assertEqual(result.returncode, 1)
        self.assertEqual(self.count(result), 2)

    def test_a_name_split_by_whitespace_counts(self):
        self.write('Bad.java', 'import net .\n    minecraft.world.Level;\n')
        self.assertEqual(self.count(run(self.main, self.core)), 1)

    def test_a_name_split_by_whitespace_is_reported_with_the_line_it_starts_on(self):
        """paper_internals.py:19-20: "Each match is one place, printed as file:line: text with the line it starts
        on"."""
        path = self.write('Bad.java', 'import net .\n    minecraft.world.Level;\n')
        result = run(self.main, self.core)
        self.assertEqual(result.stdout, f'{path}:1: import net .\nPaper internals used: 1\n')

    def test_each_match_on_one_line_is_its_own_place(self):
        """paper_internals.py:19-20: "Each match is one place". Two names on one line are two places, not one."""
        path = self.write('Bad.java', 'class A { net.minecraft.X a; com.mojang.Y b; }\n')
        result = run(self.main, self.core)
        line = f'{path}:1: class A {{ net.minecraft.X a; com.mojang.Y b; }}\n'
        self.assertEqual(result.returncode, 1)
        self.assertEqual(result.stdout, line * 2 + 'Paper internals used: 2\n')

    def test_java_lang_reflect_imported_or_written_out_counts(self):
        self.write('Bad.java', 'import java.lang.reflect.Method;\n'
                               'final class Bad {\n    Object p = java.lang.reflect.Proxy.class;\n}\n')
        self.assertEqual(self.count(run(self.main, self.core)), 2)

    def test_each_reflective_call_counts(self):
        calls = ['Class.forName("x")', 'k.getDeclaredField("f")', 'k.getDeclaredFields()', 'k.getDeclaredMethod("m")',
                 'k.getDeclaredMethods()', 'k.getDeclaredConstructor()', 'k.getDeclaredConstructors()', 'k.getField("f")',
                 'k.getFields()', 'k.getMethod("m")', 'k.getMethods()', 'k.getConstructor()', 'k.getConstructors()',
                 'f.setAccessible(true)']
        body = ''.join(f'        Object o{i} = {call};\n' for i, call in enumerate(calls))
        self.write('Bad.java', 'final class Bad {\n    void f(Class<?> k, Object f) throws Exception {\n' + body + '    }\n}\n')
        self.assertEqual(self.count(run(self.main, self.core)), len(calls))

    def test_a_method_reference_to_a_reflective_method_counts(self):
        # Object.class::getDeclaredMethods hands back java.lang.reflect objects as the call does, without naming the
        # package.
        self.write('Bad.java', 'final class Bad {\n'
                               '    java.util.function.Supplier<?> s = Object.class::getDeclaredMethods;\n}\n')
        self.assertEqual(self.count(run(self.main, self.core)), 1)

    def test_each_reflective_method_reference_counts(self):
        references = ['Class::forName', 'k::getDeclaredField', 'k::getDeclaredFields', 'k::getDeclaredMethod',
                      'k::getDeclaredMethods', 'k::getDeclaredConstructor', 'k::getDeclaredConstructors', 'k::getField',
                      'k::getFields', 'k::getMethod', 'k::getMethods', 'k::getConstructor', 'k::getConstructors',
                      'f :: setAccessible']
        body = ''.join(f'        Object o{i} = {reference};\n' for i, reference in enumerate(references))
        self.write('Bad.java', 'final class Bad {\n    void f(Class<?> k, Object f) {\n' + body + '    }\n}\n')
        self.assertEqual(self.count(run(self.main, self.core)), len(references))

    def test_a_method_reference_that_only_starts_like_a_reflective_one_does_not_count(self):
        self.write('Near.java', 'final class Near {\n    Object m = registry::getMethodCount;\n'
                                '    Object c = Other::forNameOf;\n}\n')
        self.assertEqual(self.count(run(self.main, self.core)), 0)

    def test_names_in_comments_strings_and_text_blocks_do_not_count(self):
        self.write('Quiet.java', '/* import net.minecraft.X; */\n'
                                 '// java.lang.reflect.Method and k.getDeclaredField(x)\n'
                                 '/** {@link java.lang.reflect.Proxy} */\n'
                                 'final class Quiet {\n'
                                 '    String a = "com.mojang.X \\" org.bukkit.craftbukkit";\n'
                                 '    String b = """\n        Class.forName(net.minecraft)\n        """;\n'
                                 '    char c = \'"\';\n'
                                 '    String d = "after the char literal: still a string net.minecraft";\n'
                                 '}\n')
        result = run(self.main, self.core)
        self.assertEqual(result.returncode, 0, result.stdout)
        self.assertEqual(self.count(result), 0)

    def test_a_longer_name_that_only_ends_like_a_root_does_not_count(self):
        self.write('Near.java', 'import org.example.net.minecraft.Thing;\nimport com.mojangling.Other;\n'
                                'final class Near {\n    Object m = registry.getMethodCount();\n}\n')
        self.assertEqual(self.count(run(self.main, self.core)), 0)

    def test_both_source_sets_are_counted(self):
        self.write('Bad.java', 'import com.mojang.brigadier.Command;\n')
        self.write('Worse.java', 'import java.lang.reflect.Field;\n', folder=self.core)
        result = run(self.main, self.core)
        self.assertEqual(self.count(result), 2)

    def test_a_missing_folder_or_one_with_no_java_exits_2(self):
        self.assertEqual(run(self.main, pathlib.Path(self.temporary.name) / 'nowhere').returncode, 2)
        empty = pathlib.Path(self.temporary.name) / 'empty'
        empty.mkdir()
        self.assertEqual(run(empty).returncode, 2)
        self.assertEqual(run().returncode, 2)


class ThisRepositoryTest(unittest.TestCase):
    """The contract, section 10: "On main today the count over the two production sets is 0"."""

    def test_the_two_production_source_sets_count_0(self):
        spikes = pathlib.Path(__file__).parent
        result = run(spikes / 'body-paper' / 'src' / 'main' / 'java', spikes.parent / 'core' / 'src' / 'main' / 'java')
        self.assertEqual(result.returncode, 0, result.stdout)
        self.assertEqual(result.stdout, 'Paper internals used: 0\n')


if __name__ == '__main__':
    unittest.main()
