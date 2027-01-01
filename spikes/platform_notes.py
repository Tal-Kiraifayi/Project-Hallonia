"""Collects the @platform.* tags from the Java and Python sources into one markdown table, grouped by topic.

Usage: python spikes/platform_notes.py <folder or file>... > platform-notes.md
  for example: spikes/body-paper/src core/src spikes/body-neoforge/src spikes/body-neoforge/paper_world_to_vanilla.py
A folder is searched for .java and .py files; a file given by name is read as it is, and must be one of those two kinds.
In Java a tag is a // or * comment line; in Python a # comment line. Either way the same rules hold.
A tag outside a comment line of the file's kind is not read: such a line is neither a note nor malformed, and ends a note.
The tag format is described in spikes/body-paper/README.md under "Platform notes in the code".
A summary, and any topic that has a note for only one platform, is printed to stderr.
A line with '@platform.' that is not a well-formed tag is reported with file and line. The exit status is 1 if
any tag is malformed or any topic has one platform missing, so a check can run this script and fail on either; 2 if a
name given is no file or folder, or a file given by name is neither Java nor Python.
"""
import collections
import pathlib
import re
import sys

TAG = re.compile(r'@platform\.(paper|neoforge|both)\s+([a-z0-9-]+):\s*(.*)')
PLATFORM_MENTION = '@platform.'
# Per kind of file: what leads a comment line, and what a continuation line starts with.
COMMENTS = {'.java': (re.compile(r'^\s*(\*|//)\s?'), ('*', '//')), '.py': (re.compile(r'^\s*#\s?'), ('#',))}


def parse(lines, name, notes, malformed):
    """Adds the notes of one file to notes; adds 'name:line: text' to malformed for each broken tag. The file's kind
    is its name's ending."""
    lead, starts = COMMENTS[pathlib.PurePath(name).suffix]
    current = None
    for number, line in enumerate(lines, 1):
        if not lead.match(line):  # a code line: neither a note nor malformed, and it ends the note above it
            current = None
            continue
        text = lead.sub('', line).rstrip()
        tag = TAG.search(text)
        if tag:
            side, topic, first = tag.groups()
            current = [first, name]
            notes[topic][side].append(current)
        elif PLATFORM_MENTION in text:
            malformed.append(f'{name}:{number}: {text.strip()}')
            current = None
        elif current and is_continuation(line, text, starts):
            current[0] += ' ' + text.strip()
        else:
            current = None


def collect(roots):
    """Returns ({topic: {side: [[text, file name], ...]}}, [malformed tag lines])."""
    notes = collections.defaultdict(lambda: collections.defaultdict(list))
    malformed = []
    for root in map(pathlib.Path, roots):
        paths = [root] if root.is_file() else sorted(path for kind in COMMENTS for path in root.rglob('*' + kind))
        for path in paths:
            parse(path.read_text(encoding='utf-8').splitlines(), path.name, notes, malformed)
    return notes, malformed


def one_sided_topics(notes):
    """Topics with no 'both' note and a note for fewer than both platforms."""
    return [topic for topic in sorted(notes)
            if not notes[topic]['both'] and not (notes[topic]['paper'] and notes[topic]['neoforge'])]


def is_continuation(line, text, starts):
    """A comment line indented four spaces past the tag continues the note above it."""
    return line.strip().startswith(starts) and text.startswith('    ') and not text.strip().startswith('@')


def cell(items):
    return '<br>'.join(f'{text} (`{name}`)' for text, name in items)


def main(roots):
    for root in map(pathlib.Path, roots):
        if not root.exists():
            print(f'no such file or folder: {root.name}', file=sys.stderr)
            return 2
        if not (root.is_file() or root.is_dir()):
            print(f'not a file or folder: {root.name}', file=sys.stderr)
            return 2
        if root.is_file() and root.suffix not in COMMENTS:
            print(f'not a Java or Python file: {root.name}', file=sys.stderr)
            return 2
    notes, malformed = collect(roots)
    print('| Topic | Both platforms | Paper | NeoForge |')
    print('|---|---|---|---|')
    for topic in sorted(notes):
        sides = notes[topic]
        print(f"| {topic} | {cell(sides['both'])} | {cell(sides['paper'])} | {cell(sides['neoforge'])} |")
    one_sided = one_sided_topics(notes)
    total = sum(len(items) for sides in notes.values() for items in sides.values())
    print(f"{len(notes)} topics, {total} notes; topics with one platform missing: {', '.join(one_sided) or 'none'}",
          file=sys.stderr)
    for entry in malformed:
        print(f'malformed platform tag: {entry}', file=sys.stderr)
    return 1 if malformed or one_sided else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
