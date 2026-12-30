"""Refuses a release tag, or a plugin jar, that does not match the version held in VERSION.

    python scripts/check_release_version.py <tag> [--jar <path to hallonia.jar> --commit <the full commit, GITHUB_SHA>]

VERSION, at the repository's root, is the one place the plugin's version is written: the Paper build reads it and
fills it into plugin.yml. A release tag is `v` and that version, for example `v0.1.0` for a VERSION of `0.1.0`.

With --jar the plugin.yml inside the jar is read too. It must be the owner's jar, not the checks' jar (its `main` is
`CompanionPlugin`), and its version must be VERSION, a plus sign and the first seven digits of the commit the workflow names with --commit,
so a jar built from another commit is refused. --jar and --commit go together.

Exit codes: 0 the tag (and the jar) match; 1 a mismatch, the reason printed; 2 a file could not be read.
"""

import argparse
import re
import sys
import zipfile
from pathlib import Path

MISMATCH = 1
UNREADABLE = 2

TAG = re.compile(r"v([0-9]+\.[0-9]+\.[0-9]+)")
VERSION = re.compile(r"[0-9]+\.[0-9]+\.[0-9]+")
COMMIT = re.compile(r"[0-9a-f]{40}")
OWNERS_START_CLASS = "dev.hallonia.spike.paper.CompanionPlugin"
ROOT = Path(__file__).resolve().parent.parent


class Unreadable(Exception):
    pass


def main(argv):
    arguments = parse_arguments(argv)
    try:
        held = read_version(ROOT / "VERSION")
        problems = tag_problems(arguments.tag, held)
        if bool(arguments.jar) != bool(arguments.commit):
            problems = ["--jar and --commit go together"]
        elif arguments.commit and not COMMIT.fullmatch(arguments.commit):
            problems = [f"--commit {arguments.commit!r} is not a full commit, 40 lowercase hex digits"]
        if arguments.jar and not problems:
            problems = jar_problems(read_descriptor(Path(arguments.jar)), held, arguments.commit)
    except Unreadable as reason:
        print(f"Could not read: {reason}", file=sys.stderr)
        return UNREADABLE
    for problem in problems:
        print(f"Refused: {problem}", file=sys.stderr)
    if not problems:
        print(f"OK: {arguments.tag} matches VERSION {held}" + (" and the jar" if arguments.jar else ""))
    return MISMATCH if problems else 0


def parse_arguments(argv):
    parser = argparse.ArgumentParser(description="Check a release tag against VERSION.")
    parser.add_argument("tag", help="the tag, for example v0.1.0")
    parser.add_argument("--jar", help="the plugin jar built for it")
    parser.add_argument("--commit", help="the full commit the jar was built from (GITHUB_SHA)")
    return parser.parse_args(argv)


def read_version(path):
    try:
        held = path.read_text(encoding="utf-8").strip()
    except OSError as reason:
        raise Unreadable(f"{path.name}: {reason.strerror}") from None
    if not VERSION.fullmatch(held):
        raise Unreadable(f"{path.name} holds {held!r}, not three numbers as in 0.1.0")
    return held


def tag_problems(tag, held):
    found = TAG.fullmatch(tag)
    if not found:
        return [f"the tag {tag!r} is not `v` and three numbers, as in v{held}"]
    if found.group(1) != held:
        return [f"the tag {tag} names version {found.group(1)}, and VERSION holds {held}"]
    return []


def read_descriptor(jar):
    try:
        with zipfile.ZipFile(jar) as opened:
            return opened.read("plugin.yml").decode("utf-8")
    except (OSError, zipfile.BadZipFile, KeyError) as reason:
        raise Unreadable(f"the plugin.yml in {jar.name}: {reason}") from None


def jar_problems(descriptor, held, commit):
    problems = []
    start_class = field(descriptor, "main")
    if start_class != OWNERS_START_CLASS:
        problems.append(f"the jar's main is {start_class!r}, not {OWNERS_START_CLASS}: it is not the owner's jar")
    version = field(descriptor, "version")
    expected = f"{held}+{commit[:7]}"
    if version != expected:
        problems.append(f"the jar's version is {version!r}, not {expected}")
    return problems


def field(descriptor, key):
    found = re.search(rf"^{key}:[ \t]*(\S+)[ \t]*$", descriptor, re.MULTILINE)
    return found.group(1) if found else None


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
