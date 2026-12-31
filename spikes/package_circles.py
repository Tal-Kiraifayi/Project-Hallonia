"""Fails when two Java packages under one root use each other, directly or round a corner (issue 129, step A).

Usage: python spikes/package_circles.py spikes/body-paper/src/main/java/dev/hallonia/spike/paper

The root folder is a package (the flat one: its own .java files) and each folder below it is another package. A package
uses another when a source names a type of it: in an import, a static import, or a full name in code. Comments, strings
and text blocks are blanked first, so they never count. A use inside one package is not a use (package-private access
needs no name). The flat package is a package like the others: a sorted package that imports a flat class makes a
circle with it, as the flat package imports the sorted one. That is Acyclic Dependencies Principle (A3).

Exit status: 0 no circle (one summary line); 1 at least one circle, each named package by package with a file and line
for each link; 2 nothing was checked: the folder is missing or holds no .java file, or the number of arguments is wrong.
"""
import collections
import pathlib
import re
import sys

CIRCLE = 1
NOTHING_TO_CHECK = 2
FLAT = '(flat)'
_PACKAGE = re.compile(r'^\s*package\s+([\w.]+)\s*;', re.MULTILINE)
_WILDCARD = re.compile(r'\s*\.\s*\*')
_NAME = re.compile(r'\b[a-z]\w*(?:\s*\.\s*[a-z]\w*)*(?:\s*\.\s*[A-Z]\w*)?')


def _blank(text):
    """Returns spaces in place of text; newlines stay, so line numbers match."""
    return re.sub(r'[^\n]', ' ', text)


def blank_comments_and_strings(text):
    """Returns text with comments, strings, chars and text blocks replaced by spaces; newlines stay, so lines match."""
    out, i, n = [], 0, len(text)
    while i < n:
        two = text[i:i + 2]
        if text.startswith('"""', i):
            end = i + 3
            while end < n and not text.startswith('"""', end):
                end += 2 if text[end] == '\\' else 1
            end = min(end + 3, n)
        elif two == '//':
            end = text.find('\n', i)
            end = n if end < 0 else end
        elif two == '/*':
            end = text.find('*/', i + 2)
            end = n if end < 0 else end + 2
        elif text[i] in '"\'':
            end = i + 1
            while end < n and text[end] not in (text[i], '\n'):
                end += 2 if text[end] == '\\' else 1
            end = min(end + 1, n)
        else:
            out.append(text[i])
            i += 1
            continue
        out.append(_blank(text[i:end]))
        i = end
    return ''.join(out)


def _package_of(path, root):
    parts = path.relative_to(root).parent.parts
    return '.'.join(parts) if parts else FLAT


def _root_name(files, root):
    """The Java name of the root package, read from a package line minus the folders below the root."""
    for path in files:
        match = _PACKAGE.search(blank_comments_and_strings(path.read_text(encoding='utf-8')))
        if match:
            below = '.'.join(path.relative_to(root).parent.parts)
            name = match.group(1)
            return name[:-len(below) - 1] if below else name
    return None


def uses(root):
    """Returns {(from, to): 'file:line'}: the first place, in file and line order, where `from` names a type of `to`."""
    files = sorted(root.rglob('*.java'))
    base = _root_name(files, root)
    known = {_package_of(path, root) for path in files}
    found = {}
    for path in files:
        mine = _package_of(path, root)
        code = blank_comments_and_strings(path.read_text(encoding='utf-8'))
        text = _PACKAGE.sub(lambda line: _blank(line.group(0)), code)
        for match in _NAME.finditer(text):
            parts = re.split(r'\s*\.\s*', match.group(0))
            target = _target(parts, base, known, _WILDCARD.match(text, match.end()) is not None)
            if target and target != mine:
                line = text.count('\n', 0, match.start()) + 1
                found.setdefault((mine, target), f'{path.relative_to(root).as_posix()}:{line}')
    return found


def _target(parts, base, known, wildcard):
    own = base.split('.') if base else []
    if parts[:len(own)] != own:
        return None
    rest = parts[len(own):]
    folders = [p for p in rest if p[0].islower()]
    if len(folders) < len(rest) - 1:
        return None
    if not folders:
        return FLAT if rest or wildcard else None
    name = '.'.join(folders)
    return name if name in known else None


def circles(found):
    """Returns the shortest cycle (packages, first = last) found from each package not yet in a reported cycle. Several
    circles can be reported; a group of packages tied together by more than one circle may be reported by one only."""
    graph = collections.defaultdict(set)
    for source, target in found:
        graph[source].add(target)
    result, seen = [], set()
    for start in sorted(graph):
        if start in seen:
            continue
        cycle = _shortest_cycle(graph, start)
        if cycle:
            seen.update(cycle)
            result.append(cycle)
    return result


def _shortest_cycle(graph, start):
    queue, parent = collections.deque([start]), {start: None}
    while queue:
        node = queue.popleft()
        for nxt in sorted(graph[node]):
            if nxt == start:
                path = [node]
                while parent[path[-1]] is not None:
                    path.append(parent[path[-1]])
                return [start] + path[::-1][1:] + [start] if node != start else [start, start]
            if nxt not in parent:
                parent[nxt] = node
                queue.append(nxt)
    return None


def describe(cycle, found):
    lines = ['Circle between packages: ' + ' -> '.join(cycle)]
    for source, target in zip(cycle, cycle[1:]):
        lines.append(f'  {source} uses {target}: {found[(source, target)]}')
    return '\n'.join(lines)


def main(argv):
    if len(argv) != 2:
        print(__doc__.splitlines()[2], file=sys.stderr)
        return NOTHING_TO_CHECK
    root = pathlib.Path(argv[1])
    if not root.is_dir():
        print(f'{root}: no such folder, so nothing was checked', file=sys.stderr)
        return NOTHING_TO_CHECK
    if not any(root.rglob('*.java')):
        print(f'{root}: no .java file in it, so nothing was checked', file=sys.stderr)
        return NOTHING_TO_CHECK
    found = uses(root)
    cycles = circles(found)
    for cycle in cycles:
        print(describe(cycle, found))
    packages = len({p for pair in found for p in pair})
    if cycles:
        print(f'{len(cycles)} circle(s) between packages', file=sys.stderr)
        return CIRCLE
    print(f'No circle: {packages} package(s) use each other, {len(found)} link(s), all one way')
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
