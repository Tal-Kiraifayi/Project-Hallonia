"""Fails when the AI loop's listener and JSON code name a Paper, Bukkit or Adventure type (Epic 0, S0.2.1, criterion 9).

Usage: python spikes/transport_imports.py spikes/body-paper/src/main/java/dev/hallonia/spike/paper/transport

Every .java file under the folder is read. Any line that names io.papermc, org.bukkit or net.kyori, in an import or
anywhere else (a fully qualified name in code, or a comment), is printed as file:line: text. That rule is the
NeoForge postponed features' rule 3: the network and JSON code stays free of Paper types, so it can be shared as it is.

Exit status: 0 none found; 1 at least one found; 2 the folder is missing or holds no .java file, so nothing was checked.
"""
import pathlib
import re
import sys

FORBIDDEN = re.compile(r'\b(io\.papermc|org\.bukkit|net\.kyori)\b')
FOUND = 1
NOTHING_TO_CHECK = 2


def findings(folder):
    """Returns ['file:line: text', ...] for every line naming a forbidden package, in file and line order."""
    found = []
    for path in sorted(pathlib.Path(folder).rglob('*.java')):
        for number, line in enumerate(path.read_text(encoding='utf-8').splitlines(), 1):
            if FORBIDDEN.search(line):
                found.append(f'{path}:{number}: {line.strip()}')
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
    found = findings(folder)
    for line in found:
        print(line)
    print(f'{len(found)} line(s) naming io.papermc, org.bukkit or net.kyori', file=sys.stderr)
    return FOUND if found else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
