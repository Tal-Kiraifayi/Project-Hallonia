"""Keeps the two name files of a check server's run folder aside during a checks run, and puts them back (TD-25).

The checks run makes the game write usercache.json and usernamecache.json in run/. The copy kept aside lives INSIDE the
run folder it was taken from, so a replaced folder has no copy to put into it, and no folder means nothing to do: this
never creates the run folder. Every call asks check_server.py's rule first (marked, no town/), as the Gradle guard does.
Bytes are copied, never read or printed.

    python name_files.py keep <run folder>              put back what a killed run left, then keep the files aside
    python name_files.py restore <run folder>           put back what a killed run left (a copy there at the start)
    python name_files.py restore-after-run <run folder> put back after a run that ended, and remove the copy

A copy found at the start of keep or restore comes from a killed run: the files present are first kept beside it in
KEPT/replaced/ (the latest only), so nothing is lost, and one line says so.
"""

import shutil
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "body-paper"))
import check_server  # noqa: E402  (the path line above has to come first)

NAMES = ("usercache.json", "usernamecache.json")
KEPT = ".hallonia-name-files-kept"
REPLACED = "replaced"


def _put_back(run, after_run):
    kept = run / KEPT
    if not kept.is_dir():
        return
    replaced = kept / REPLACED
    if not after_run:
        shutil.rmtree(replaced, ignore_errors=True)
        present = [n for n in NAMES if (run / n).exists()]
        if present:
            replaced.mkdir()
            for name in present:
                shutil.copyfile(run / name, replaced / name)
            print(f"a kept copy was left by a killed run: the files now in the run folder are kept in "
                  f"{KEPT}/{REPLACED}/ before it is put back")
    for name in NAMES:
        if (kept / name).exists():
            shutil.copyfile(kept / name, run / name)
        elif (kept / (name + ".absent")).exists() and (run / name).exists():
            (run / name).unlink()
    for name in NAMES:
        for suffix in ("", ".absent", ".part"):
            (kept / (name + suffix)).unlink(missing_ok=True)
    if not replaced.exists():
        kept.rmdir()  # what a developer may want back (replaced/) keeps the folder


def _keep(run):
    _put_back(run, after_run=False)
    kept = run / KEPT
    kept.mkdir(exist_ok=True)
    for name in NAMES:
        if (run / name).exists():
            part = kept / (name + ".part")
            shutil.copyfile(run / name, part)
            part.replace(kept / name)  # under its own name only once whole
        else:
            (kept / (name + ".absent")).write_bytes(b"")


def main(args):
    if len(args) != 2 or args[0] not in ("keep", "restore", "restore-after-run"):
        print("usage: python name_files.py keep|restore|restore-after-run <run folder>", file=sys.stderr)
        return 2
    run = Path(args[1])
    why = check_server.refusal(run)
    if why:
        print(why, file=sys.stderr)
        return 1
    if args[0] == "keep":
        _keep(run)
    else:
        _put_back(run, after_run=args[0] == "restore-after-run")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
