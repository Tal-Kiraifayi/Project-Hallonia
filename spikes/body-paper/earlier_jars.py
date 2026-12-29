"""Takes the JARs of the earlier test builds (the plugin was named HalloniaBodySpike) out of a plugins folder, before the
new JAR is put there: left beside it, both would handle the same players. They are not deleted: they are kept in a folder
the server does not load, so that going back to an earlier build still works. Fails, saying why, if one stays.

    python earlier_jars.py <plugins folder> <folder to keep them in>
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


def take_out(plugins, kept):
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
            sys.exit(f"{jar} could not be moved out of the plugins folder ({why}). Stop the server, take it out by hand "
                     "and install again: beside the new plugin it would handle the same players twice.")
        if jar.exists() or jar.is_symlink():
            sys.exit(f"{jar} is still in the plugins folder. Take it out by hand and install again: beside the new "
                     "plugin it would handle the same players twice.")
        moved.append(target)
    return moved


def main(args):
    if len(args) != 2:
        sys.exit(__doc__)
    for kept in take_out(Path(args[0]), Path(args[1])):
        print(f"earlier build's JAR kept in {kept}, outside the plugins folder")


if __name__ == "__main__":
    main(sys.argv[1:])
