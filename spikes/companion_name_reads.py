"""Fails when the Paper spike's main code reads the companion's name from anywhere but the companion (known issue M8).

Usage: python spikes/companion_name_reads.py spikes/body-paper/src/main/java/dev/hallonia/spike/paper

The name the demo gives its companion is defined once, as DemoMode.COMPANION_NAME in DemoMode.java, the class that makes
companions. Every other class gets the name from what it already holds: the companion, the worker, or the name it was
made with. So every .java file under the folder is read whole, its comments left out, and these are printed as
file:line: text, with the line each starts on:

- outside the folder's own DemoMode.java: the definition's name, COMPANION_NAME, read qualified, through a static
  import, or bare;
- anywhere, DemoMode.java too: the former constant, DemoCompanion.NAME, so that it cannot come back;
- anywhere: the word Ranger in code, in a string, a text block, a character literal or a name. In DemoMode.java the
  definition's own literal, COMPANION_NAME = "Ranger", is the one allowed; a second one there is printed too.

Comments are not read: a comment or a Javadoc example that says Ranger is text, not a read. Java allows whitespace and
comments between a name's parts (JLS 25, chapter 3), so DemoCompanion . NAME, a name split across lines, and a comment
between the parts count too. A compiled class cannot show these reads: a static final String set from a literal is a
constant variable (JLS 25, section 4.12.4), and javac writes its value into every class that reads it (section 13.1),
so this reads the source.

Known limits: a Unicode escape (JLS 25, section 3.3) is read as the six characters it is written with; a name built from
parts ("Ran" + "ger") is not found; and a bare NAME, a constant of that name declared again inside DemoCompanion and read
there unqualified, is found only through its value: the literal Ranger, or a read of COMPANION_NAME, is flagged where it
is declared, and the bare reads of it are not.

Exit status: 0 none found; 1 at least one found; 2 the folder is missing or holds no .java file, so nothing was checked.
"""
import pathlib
import re
import sys

DEFINING_FILE = 'DemoMode.java'
DEMO_NAME = 'Ranger'
# Between a name's parts, once comments are blanked out: whitespace only.
_GAP = r'\s*'
DEFINITION_READ = re.compile(r'\bCOMPANION_NAME\b')
FORMER_CONSTANT = re.compile(r'\bDemoCompanion' + _GAP + r'\.' + _GAP + r'NAME\b')
NAME_IN_CODE = re.compile(r'\b' + DEMO_NAME + r'\b')
THE_DEFINITION = re.compile(r'\bCOMPANION_NAME' + _GAP + '=' + _GAP + '"(' + DEMO_NAME + ')"')
FOUND = 1
NOTHING_TO_CHECK = 2


def without_comments(text):
    """The text with every comment's characters but its line breaks turned to spaces, so that offsets and line numbers
    stay as they were. Strings, text blocks and character literals are kept: a // or /* inside one starts no comment."""
    out = []
    i, n = 0, len(text)
    while i < n:
        if text.startswith('//', i):
            end = text.find('\n', i)
            end = n if end < 0 else end
            out.append(' ' * (end - i))
            i = end
        elif text.startswith('/*', i):
            end = text.find('*/', i + 2)
            end = n if end < 0 else end + 2
            out.append(re.sub(r'[^\n]', ' ', text[i:end]))
            i = end
        elif text.startswith('"""', i):
            end = _closing(text, i + 3, '"""')
            out.append(text[i:end])
            i = end
        elif text[i] in '"\'':
            end = _closing(text, i + 1, text[i])
            out.append(text[i:end])
            i = end
        else:
            out.append(text[i])
            i += 1
    return ''.join(out)


def _closing(text, start, quote):
    """The offset just past the quote that closes a literal opened before start; a backslash escapes the next character."""
    i = start
    while i < len(text):
        if text[i] == '\\':
            i += 2
        elif text.startswith(quote, i):
            return i + len(quote)
        else:
            i += 1
    return len(text)


def reads_in(path, is_defining_file):
    """The offsets in one file where the name is read from anywhere but the companion."""
    code = without_comments(path.read_text(encoding='utf-8'))
    starts = [match.start() for match in FORMER_CONSTANT.finditer(code)]
    names = [match.start() for match in NAME_IN_CODE.finditer(code)]
    if is_defining_file:
        definition = THE_DEFINITION.search(code)
        if definition:
            names.remove(definition.start(1))
    else:
        starts += [match.start() for match in DEFINITION_READ.finditer(code)]
    return code, starts + names


def name_reads(folder):
    """Returns ['file:line: text', ...] for every line where the name is read from anywhere but the companion, in file
    and line order. The line is the one the read starts on; a line with two reads is listed once."""
    folder = pathlib.Path(folder)
    found = []
    for path in sorted(folder.rglob('*.java')):
        code, offsets = reads_in(path, path == folder / DEFINING_FILE)
        lines = path.read_text(encoding='utf-8').splitlines()
        numbers = sorted({code.count('\n', 0, offset) + 1 for offset in offsets})
        found.extend(f'{path}:{number}: {lines[number - 1].strip()}' for number in numbers)
    return found


def main(argv):
    if len(argv) != 2:
        print(__doc__.splitlines()[2], file=sys.stderr)
        return NOTHING_TO_CHECK
    folder = pathlib.Path(argv[1])
    if not folder.is_dir():
        print(f'{folder}: no such folder, so nothing was checked', file=sys.stderr)
        return NOTHING_TO_CHECK
    if not any(folder.rglob('*.java')):
        print(f'{folder}: no .java file in it, so nothing was checked', file=sys.stderr)
        return NOTHING_TO_CHECK
    found = name_reads(folder)
    for line in found:
        print(line)
    print(f'{len(found)} line(s) reading the companion\'s name from anywhere but the companion', file=sys.stderr)
    return FOUND if found else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
