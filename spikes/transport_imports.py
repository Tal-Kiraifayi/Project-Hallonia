"""Fails when the AI loop's listener and JSON code name a Paper, Bukkit or Adventure type (Epic 0, S0.2.1, criterion 9).

Usage: python spikes/transport_imports.py spikes/body-paper/src/main/java/dev/hallonia/spike/paper/transport

Every .java file under the folder is read whole. Any place that names io.papermc, org.bukkit or net.kyori, in an import
or anywhere else (a fully qualified name in code, or a comment), is printed as file:line: text, with the line it starts
on. Java allows whitespace and comments between a name's parts (JLS 25, chapter 3: `org . bukkit`, a name split across
lines, `org/* */.bukkit`), so those count too. That rule is the NeoForge postponed features' rule 3: the network and JSON
code stays free of Paper types, so it can be shared as it is.

Exit status: 0 none found; 1 at least one found; 2 the folder is missing or holds no .java file, so nothing was checked.
"""
import pathlib
import re
import sys

# Between a name's parts: whitespace, a /* */ comment or a // comment to the end of its line, any number of them. A block
# comment ends at its first */ (JLS 25, section 3.7), so its pattern can never run past that close: "/*", then anything
# but a "*", or "*"s not followed by "/", then "*/". That also keeps the search linear on many comments in a row.
_BLOCK_COMMENT = r'/\*[^*]*\*+(?:[^/*][^*]*\*+)*/'
_GAP = r'(?:\s|' + _BLOCK_COMMENT + r'|//[^\n]*\n)*'
FORBIDDEN = re.compile(r'\b(?:io' + _GAP + r'\.' + _GAP + r'papermc|org' + _GAP + r'\.' + _GAP + r'bukkit|net' + _GAP
                       + r'\.' + _GAP + r'kyori)\b', re.DOTALL)
FOUND = 1
NOTHING_TO_CHECK = 2


def forbidden_names(folder):
    """Returns ['file:line: text', ...] for every place naming a forbidden package, in file and line order. The line is
    the one the name starts on; a line with two names is listed once."""
    found = []
    for path in sorted(pathlib.Path(folder).rglob('*.java')):
        text = path.read_text(encoding='utf-8')
        lines = text.splitlines()
        numbers = sorted({text.count('\n', 0, match.start()) + 1 for match in FORBIDDEN.finditer(text)})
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
    found = forbidden_names(folder)
    for line in found:
        print(line)
    print(f'{len(found)} line(s) naming io.papermc, org.bukkit or net.kyori', file=sys.stderr)
    return FOUND if found else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
