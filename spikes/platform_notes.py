"""Collects the @platform.* tags from the Java sources into one markdown table, grouped by topic.

Usage: python spikes/platform_notes.py spikes/body-paper/src spikes/body-neoforge/src > platform-notes.md
The tag format is described in spikes/body-paper/README.md under "Platform notes in the code".
A summary, and any topic that has a note for only one platform, is printed to stderr.
A line with '@platform.' that is not a well-formed tag is reported with file and line. The exit status is 1 if
any tag is malformed or any topic has one platform missing, so a check can run this script and fail on either.
"""
import collections
import pathlib
import re
import sys

TAG = re.compile(r'@platform\.(paper|neoforge|both)\s+([a-z0-9-]+):\s*(.*)')
PLATFORM_MENTION = '@platform.'
COMMENT_LEAD = re.compile(r'^\s*(\*|//)\s?')


def parse(lines, name, notes, malformed):
    """Adds the notes of one file to notes; adds 'name:line: text' to malformed for each broken tag."""
    current = None
    for number, line in enumerate(lines, 1):
        text = COMMENT_LEAD.sub('', line).rstrip()
        tag = TAG.search(text)
        if tag:
            side, topic, first = tag.groups()
            current = [first, name]
            notes[topic][side].append(current)
        elif PLATFORM_MENTION in text:
            malformed.append(f'{name}:{number}: {text.strip()}')
            current = None
        elif current and is_continuation(line, text):
            current[0] += ' ' + text.strip()
        else:
            current = None


def collect(roots):
    """Returns ({topic: {side: [[text, file name], ...]}}, [malformed tag lines])."""
    notes = collections.defaultdict(lambda: collections.defaultdict(list))
    malformed = []
    for root in roots:
        for path in sorted(pathlib.Path(root).rglob('*.java')):
            parse(path.read_text(encoding='utf-8').splitlines(), path.name, notes, malformed)
    return notes, malformed


def one_sided_topics(notes):
    """Topics with no 'both' note and a note for fewer than both platforms."""
    return [topic for topic in sorted(notes)
            if not notes[topic]['both'] and not (notes[topic]['paper'] and notes[topic]['neoforge'])]


def is_continuation(line, text):
    """A comment line indented four spaces past the tag continues the note above it."""
    return line.strip().startswith(('*', '//')) and text.startswith('    ') and not text.strip().startswith('@')


def cell(items):
    return '<br>'.join(f'{text} (`{name}`)' for text, name in items)


def main(roots):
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
