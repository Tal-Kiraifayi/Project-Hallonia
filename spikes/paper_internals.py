"""Counts "Paper internals used" (target 0) by the loop contract's definition (section 10; Epic 0 design, S0.2.5,
criterion 5), and fails above 0.

Usage: python spikes/paper_internals.py spikes/body-paper/src/main/java spikes/body-paper/core/src/main/java

The contract: "The number of places in the loop's code that use a class outside the public Paper API, or reflection.
Counted by a script over the production source sets spikes/body-paper/src/main/java and
spikes/body-paper/core/src/main/java: imports of net.minecraft, org.bukkit.craftbukkit or com.mojang, and any use of
java.lang.reflect." The headless check sources (src/headless) are not counted, as the contract says.

What is a place, read here:
- an import, static or not, of a name under net.minecraft, org.bukkit.craftbukkit or com.mojang, or a fully qualified
  name under one of them anywhere in the code (it uses the class as much as an import does);
- a name under java.lang.reflect, imported or written out in the code;
- a call that hands back or works a java.lang.reflect object without naming the package: Class.forName, the Class
  methods getField(s), getMethod(s), getConstructor(s) and their getDeclared forms, and setAccessible; and a method
  reference to any of them (Class::forName, Object.class::getDeclaredMethods), which hands back the same.
Comments, string literals and character literals are not code: a name in them is not counted. Java allows whitespace
between a name's parts (JLS 25, chapter 3), so "net . minecraft" counts too. Each match is one place, printed as
file:line: text with the line it starts on; the count is printed last.

Exit status: 0 the count is 0; 1 the count is above 0; 2 a folder is missing or holds no .java file, so nothing was
counted.
"""
import pathlib
import re
import sys

ABOVE_ZERO = 1
NOTHING_TO_COUNT = 2

_DOT = r'\s*\.\s*'
INTERNAL = re.compile(r'(?<![\w.])(?:net' + _DOT + r'minecraft|org' + _DOT + r'bukkit' + _DOT + r'craftbukkit|com' + _DOT
                      + r'mojang)\b')
REFLECT = re.compile(r'(?<![\w.])java' + _DOT + r'lang' + _DOT + r'reflect\b')
_REFLECTIVE_METHODS = (r'(?:getDeclared(?:Fields?|Methods?|Constructors?)|getFields?|getMethods?|getConstructors?'
                       r'|setAccessible)')
REFLECTIVE_CALL = re.compile(r'(?:\bClass' + _DOT + r'forName|\.\s*' + _REFLECTIVE_METHODS + r')\s*\(')
# A method reference hands back the same objects as the call (Object.class::getDeclaredMethods).
REFLECTIVE_REFERENCE = re.compile(r'(?:\bClass\s*::\s*forName|::\s*' + _REFLECTIVE_METHODS + r')\b')


def code_only(text):
    """The text with every comment, string literal, text block and character literal blanked out, newlines kept, so a
    match's offset still gives its line."""
    out = []
    i = 0
    length = len(text)
    while i < length:
        if text.startswith('//', i):
            end = text.find('\n', i)
            end = length if end < 0 else end
        elif text.startswith('/*', i):
            end = text.find('*/', i + 2)
            end = length if end < 0 else end + 2
        elif text.startswith('"""', i):
            end = _literal_end(text, i + 3, '"""')
        elif text[i] in '"\'':
            end = _literal_end(text, i + 1, text[i])
        else:
            out.append(text[i])
            i += 1
            continue
        out.append(''.join('\n' if char == '\n' else ' ' for char in text[i:end]))
        i = end
    return ''.join(out)


def _literal_end(text, start, close):
    """The offset just past the literal's close, a backslash escaping the character after it."""
    i = start
    while i < len(text):
        if text[i] == '\\':
            i += 2
        elif text.startswith(close, i):
            return i + len(close)
        else:
            i += 1
    return len(text)


def places(folders):
    """['file:line: text', ...] for every place, in folder, file and offset order."""
    found = []
    for folder in folders:
        for path in sorted(pathlib.Path(folder).rglob('*.java')):
            text = path.read_text(encoding='utf-8')
            lines = text.splitlines()
            code = code_only(text)
            starts = sorted(match.start() for pattern in (INTERNAL, REFLECT, REFLECTIVE_CALL, REFLECTIVE_REFERENCE)
                            for match in pattern.finditer(code))
            for start in starts:
                number = code.count('\n', 0, start) + 1
                found.append(f'{path}:{number}: {lines[number - 1].strip()}')
    return found


def main(argv):
    folders = [pathlib.Path(name) for name in argv[1:]]
    if not folders:
        print(__doc__.splitlines()[3], file=sys.stderr)
        return NOTHING_TO_COUNT
    for folder in folders:
        if not folder.is_dir() or not any(folder.rglob('*.java')):
            print(f'{folder}: no such folder, or no .java file in it, so nothing was counted', file=sys.stderr)
            return NOTHING_TO_COUNT
    found = places(folders)
    for line in found:
        print(line)
    print(f'Paper internals used: {len(found)}')
    return ABOVE_ZERO if found else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
