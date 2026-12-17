"""Whether a server folder is a check server's: the only kind a full run of the checks may write in.

A full run writes in the server folder it is given (README, "Only ever on a check server"): the plugin and its settings
file, and for a moment the operator list and the record of rights given. So before anything on the run path writes (the
Gradle task requireCheckServer, which the run's tasks depend on, and demo_start_check.py in both its forms), this asks
two things of the folder, by name alone:

- Is the project's marker there? copy-server.sh writes it, empty, into every check server it makes; a check server made
  by hand gets it with one step of the README. Its existence is the mark: it is never opened.
- Is the played copy's world folder there? make-town-server.sh puts the copy of a played world in town/. A folder that
  holds one is a server people play on or test with, and is refused even when it is marked.

Nothing in the folder is opened, listed or read: not the marker, not a settings file, not a world. So the refusal can
hold no value from any file; it names the folder as it was given.

installPlugin is not guarded: it is how a build gets into the test server (redeploy.sh).
This is Hallonia's own rule (known issue TD-24), not the game's or Paper's.

    python check_server.py <server folder>    exit 0 and no output for a check server's folder; else the refusal, exit 1
"""

import sys
from pathlib import Path

USAGE = "usage: python check_server.py <server folder>"

# A dot-file, so the "$SOURCE"/* globs of copy-server.sh and make-town-server.sh never carry it from one folder to
# another: a server made from a check server is not marked by accident.
MARKER = ".hallonia-check-server"
# The world folder make-town-server.sh copies a played world into.
PLAYED_WORLD = "town"


def is_marked(folder):
    """True when the marker is there. Asked by name: the marker is never opened."""
    return (Path(folder) / MARKER).exists()


def refusal(folder, undoing=False):
    """None when a run may write in the folder; otherwise the one line that says why not.

    undoing is for demo_start_check.py --put-back with its own backup there: it only puts back what an earlier start
    check changed, so it needs no marker. A played copy is refused all the same."""
    folder = Path(folder)
    if not folder.is_dir():
        return f"refused: {folder} is not a folder"
    if (folder / PLAYED_WORLD).exists():
        return (f"refused: {folder} holds {PLAYED_WORLD}/, the copy of a played world that make-town-server.sh makes,"
                " so it is a server people play on or test with. Run the checks in a check server: bash copy-server.sh"
                " <a server folder> <a port of its own>")
    if not undoing and not is_marked(folder):
        return (f"refused: {folder} is not marked as a check server. If it is one, mark it: create an empty file named"
                f" {MARKER} in it (copy-server.sh marks the folders it makes). Never mark a server people play on or"
                " test with")
    return None


def main(args):
    if len(args) != 1:
        print(USAGE, file=sys.stderr)
        return 2
    why = refusal(args[0])
    if why:
        print(why, file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
