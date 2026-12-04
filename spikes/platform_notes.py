"""Collects the @platform.* tags from the Java sources into one markdown table, grouped by topic.

Usage: python spikes/platform_notes.py spikes/body-paper/src spikes/body-neoforge/src > platform-notes.md
The tag format is described in spikes/body-paper/README.md under "Platform notes in the code".
A summary, and any topic that has a note for only one platform, is printed to stderr.
"""
import collections
import pathlib
import re
import sys

TAG = re.compile(r'@platform\.(paper|neoforge|both)\s+([a-z0-9-]+):\s*(.*)')
COMMENT_LEAD = re.compile(r'^\s*(\*|//)\s?')


def collect(roots):
    """Returns {topic: {side: [[text, file name], ...]}}."""
    notes = collections.defaultdict(lambda: collections.defaultdict(list))
    for root in roots:
        for path in sorted(pathlib.Path(root).rglob('*.java')):
            current = None
            for line in path.read_text(encoding='utf-8').splitlines():
                text = COMMENT_LEAD.sub('', line).rstrip()
                tag = TAG.search(text)
                if tag:
                    side, topic, first = tag.groups()
                    current = [first, path.name]
                    notes[topic][side].append(current)
                elif current and is_continuation(line, text):
                    current[0] += ' ' + text.strip()
                else:
                    current = None
    return notes


def is_continuation(line, text):
    """A comment line indented four spaces past the tag continues the note above it."""
    return line.strip().startswith(('*', '//')) and text.startswith('    ') and not text.strip().startswith('@')


def cell(items):
    return '<br>'.join(f'{text} (`{name}`)' for text, name in items)


def main(roots):
    notes = collect(roots)
    print('| Topic | Both platforms | Paper | NeoForge |')
    print('|---|---|---|---|')
    for topic in sorted(notes):
        sides = notes[topic]
        print(f"| {topic} | {cell(sides['both'])} | {cell(sides['paper'])} | {cell(sides['neoforge'])} |")
    one_sided = [topic for topic in sorted(notes)
                 if not notes[topic]['both'] and not (notes[topic]['paper'] and notes[topic]['neoforge'])]
    total = sum(len(items) for sides in notes.values() for items in sides.values())
    print(f"{len(notes)} topics, {total} notes; topics with one platform missing: {', '.join(one_sided) or 'none'}",
          file=sys.stderr)


if __name__ == '__main__':
    main(sys.argv[1:])
