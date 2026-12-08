"""The local run record: one line for each headless run of a spike's checks that the judge (check_results.py) reached
a verdict for, when the run's task handed it the build's stamp.

Decision record 3 (docs/decisions/0003-server-checks-stay-out-of-ci.md) makes the rule "no build is deployed for
testing unless that command said AS EXPECTED on its commit", and its amendment of 2026-12-08 has the rule enforced.
The judge writes this record; deploy_gate.py reads it.

Where: the clone's own git folder, shared by every worktree of that clone and never committed or pushed:
<git rev-parse --git-common-dir>/hallonia/run-record.jsonl. One JSON object a line, appended, so the last line is
the newest.

What a line holds, and nothing else (no player's name, no path outside the repository, no secret):
    commit   the full commit the plugin was built from, from the build's stamp
    clean    false when the stamp ends "-dirty": the build counted an uncommitted change, untracked files included
    time     when it was judged, UTC, 2026-12-08T10:00:00Z
    spike    the folder of the expected-results file, from the repository's root: spikes/body-paper
    summary  the judge's summary line
    verdict  AS EXPECTED or FAILED
"""

import json
import re
import subprocess
from datetime import datetime, timezone
from pathlib import Path

FIELDS = ("commit", "clean", "time", "spike", "summary", "verdict")
AS_EXPECTED, FAILED = "AS EXPECTED", "FAILED"
VERDICTS = (AS_EXPECTED, FAILED)
RECORD = Path("hallonia", "run-record.jsonl")
# A full commit name: 40 hex digits for SHA-1, 64 for SHA-256 (git's hash-function-transition document).
FULL_COMMIT = re.compile(r"[0-9a-f]{40}([0-9a-f]{24})?")
# The build's stamp: the full commit, and "-dirty" when the worktree had uncommitted changes (the Paper spike's
# build.gradle.kts, buildStamp).
STAMP = re.compile(r"(?P<commit>[0-9a-f]{40}(?:[0-9a-f]{24})?)(?P<dirty>-dirty)?")


class GitFailed(Exception):
    """Git could not be run (status None), or ended with a non-zero status."""

    def __init__(self, message, status=None):
        super().__init__(message)
        self.status = status


class NotAStamp(ValueError):
    """The stamp handed to the judge is not a full commit with an optional "-dirty"."""


def run_git(args, folder):
    """What `git -C <folder> <args>` writes on its standard output. Every git call of the judge and the rule is made
    here, so a test can pass its own answers instead."""
    try:
        done = subprocess.run(["git", "-C", str(folder), *args], capture_output=True, text=True, encoding="utf-8")
    except OSError as error:
        raise GitFailed(f"git could not be run: {error.strerror}") from error
    if done.returncode != 0:
        raise GitFailed(f"git {args[0]} ended with status {done.returncode}", done.returncode)
    return done.stdout


def record_path(git):
    """The record's file in the clone's common git folder, the same for every worktree of the clone."""
    return Path(git(["rev-parse", "--path-format=absolute", "--git-common-dir"]).strip()) / RECORD


def read_stamp(stamp):
    """(commit, clean) from the build's stamp."""
    match = STAMP.fullmatch(stamp)
    if match is None:
        raise NotAStamp("the build's stamp is not a full commit")
    return match["commit"], match["dirty"] is None


def line_for(git, stamp, summary, verdict, now):
    """The record's line for a run of the build `stamp` names, judged now, in the spike folder `git` runs in."""
    commit, clean = read_stamp(stamp)
    return {
        "commit": commit,
        "clean": clean,
        "time": now.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "spike": git(["rev-parse", "--show-prefix"]).strip().rstrip("/") or ".",
        "summary": summary,
        "verdict": verdict,
    }


def append(git, stamp, summary, verdict, now=None):
    """Adds one line to the record. Raises when it cannot: the caller decides what that means for its run."""
    line = line_for(git, stamp, summary, verdict, now or datetime.now(timezone.utc))
    path = record_path(git)
    path.parent.mkdir(exist_ok=True)
    with path.open("a", encoding="utf-8", newline="\n") as record:
        record.write(json.dumps(line) + "\n")


def parse(text):
    """One line of the record as a dict, or None when it is not valid JSON, lacks a field, or a field is not of its
    kind. Such a line is as if absent."""
    try:
        line = json.loads(text)
    except ValueError:
        return None
    if not isinstance(line, dict) or any(name not in line for name in FIELDS):
        return None
    if not isinstance(line["commit"], str) or not FULL_COMMIT.fullmatch(line["commit"]):
        return None
    if not isinstance(line["clean"], bool):
        return None
    if not all(isinstance(line[name], str) for name in ("time", "spike", "summary", "verdict")):
        return None
    if line["verdict"] not in VERDICTS:
        return None
    return line


def read(git):
    """(the lines that parse, oldest first; the count of lines that do not). No file yet is an empty record."""
    path = record_path(git)
    if not path.exists():
        return [], 0
    lines, skipped = [], 0
    for raw in path.read_bytes().splitlines():
        try:
            line = parse(raw.decode("utf-8"))
        except UnicodeDecodeError:
            line = None
        if line is None:
            skipped += 1
        else:
            lines.append(line)
    return lines, skipped
