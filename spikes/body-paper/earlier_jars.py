"""Takes the JARs of the earlier test builds (the plugin was named HalloniaBodySpike) out of a plugins folder, before the
new JAR is put there: left beside it, both would handle the same players. They are not deleted: they are kept in a folder
the server does not load, so that going back to an earlier build still works. Fails, saying why, if one stays.

    python earlier_jars.py <plugins folder> <folder to keep them in> [<file to list the moves in>]

The list file gets one line per JAR moved, "<where it is now>TAB<where it was>", written as each move is done, so that a
caller whose later step fails can put every one back.
"""

import os
import shutil
import sys
from pathlib import Path

EARLIER_JARS = ("hallonia-body-spike.jar", "hallonia-body-spike-checks.jar")


def reserve(kept, name):
    """A name in the folder that is surely free: made with O_EXCL, so that nothing kept is ever overwritten."""
    for number in range(0, 10000):
        target = kept / (name if number == 0 else f"{name}.{number}")
        try:
            os.close(os.open(target, os.O_CREAT | os.O_EXCL | os.O_WRONLY))
        except FileExistsError:
            continue
        return target
    sys.exit(f"no free name for {name} in {kept}: nothing was moved")


def take_out(plugins, kept, list_file=None):
    """Moves each earlier JAR found; returns what was moved. Raises SystemExit with a plain message if one stays."""
    moved = []
    for name in EARLIER_JARS:
        jar = plugins / name
        if not jar.exists() and not jar.is_symlink():
            continue
        kept.mkdir(parents=True, exist_ok=True)
        target = reserve(kept, name)
        try:
            os.replace(jar, target)
        except OSError as why:
            # The reservation this run made is removed only if it is provably still empty and the source is still there:
            # a move that took effect and then reported an error has made it the only kept copy.
            if jar.exists() and target.exists() and target.stat().st_size == 0:
                target.unlink()
                why = f"{why}; nothing was kept"
            else:
                why = f"{why}; the copy kept is at {target}"
            sys.exit(f"{jar} could not be moved out of the plugins folder ({why}). Stop the server, take it out by hand "
                     "and install again: beside the new plugin it would handle the same players twice.")
        if jar.exists() or jar.is_symlink():
            sys.exit(f"{jar} is still in the plugins folder. Take it out by hand and install again: beside the new "
                     "plugin it would handle the same players twice.")
        moved.append((target, jar))
        if list_file:
            with open(list_file, "a", encoding="utf-8", newline="\n") as listed:
                listed.write(f"{target}\t{jar}\n")
    return moved


def main(args):
    if len(args) not in (2, 3):
        sys.exit(__doc__)
    for kept, _ in take_out(Path(args[0]), Path(args[1]), args[2] if len(args) == 3 else None):
        print(f"earlier build's JAR kept in {kept}, outside the plugins folder")


if __name__ == "__main__":
    main(sys.argv[1:])
