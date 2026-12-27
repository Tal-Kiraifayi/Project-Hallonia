"""Keeps the two name files of a check server's run folder aside during a checks run, and puts them back (TD-25).

The checks run makes the game write usercache.json and usernamecache.json in run/. The copy lives INSIDE the run folder
it was taken from, in KEPT: a replaced folder has no copy, no folder means nothing to do (never created). Every call
asks check_server.py's rule first (marked, no town/). Bytes are copied or moved, never read.

    python name_files.py keep <run folder> [token]               recover pending work, then keep the files aside
    python name_files.py restore <run folder>                    recover pending work
    python name_files.py restore-after-run <run folder> [token]  put back after a run; recovery unless the token is its

Pending work is a kept name file (<name> or <name>.absent), never only the folder. A recovery handles one name after
the other by moves: the file present goes to a NEW folder KEPT/replaced-N (next free number, never deleted or reused
here, the developer's to delete), then the kept file is moved into its place (for .absent the marker just goes). A kill
between two steps leaves each file in one place; a retry skips what is done. Only the run that kept the files (its
token: one random id for each Gradle start, written last by keep) throws its own files away in restore-after-run.
"""

import os
import shutil
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "body-paper"))
import check_server  # noqa: E402  (the path line above has to come first)

NAMES = ("usercache.json", "usernamecache.json")
KEPT = ".hallonia-name-files-kept"
TOKEN = "token"


def _step(action, *args):
    """Every change of a recovery goes through here, so a test can stop it between two."""
    return action(*args)


def _pending(kept, name):
    return (kept / name).exists() or (kept / (name + ".absent")).exists()


def _new_folder(kept):
    for number in range(1, 10000):
        try:
            (kept / f"replaced-{number}").mkdir()
            return kept / f"replaced-{number}"
        except FileExistsError:
            pass
    raise RuntimeError("no free replaced-N folder")


def _recover(run, kept):
    folder = None
    for name in NAMES:
        if not _pending(kept, name):
            continue
        if (run / name).exists():
            folder = folder or _new_folder(kept)
            _step(os.replace, run / name, folder / name)
        if (kept / name).exists():
            _step(os.replace, kept / name, run / name)
        else:
            _step(os.unlink, kept / (name + ".absent"))
    if folder:
        print(f"files were left kept by an earlier run: the ones now in the run folder are in {KEPT}/{folder.name}/")


def _keep(run, kept, token):
    if any(_pending(kept, name) for name in NAMES):
        _recover(run, kept)
    kept.mkdir(exist_ok=True)
    (kept / TOKEN).unlink(missing_ok=True)
    for name in NAMES:
        part = kept / (name + ".part")
        if (run / name).exists():
            shutil.copyfile(run / name, part)
            part.replace(kept / name)  # under its own name only once whole
        else:
            part.unlink(missing_ok=True)
            (kept / (name + ".absent")).write_bytes(b"")
    (kept / TOKEN).write_text(token or "", encoding="utf-8")


def _restore_after_run(run, kept, token):
    if not (token and (kept / TOKEN).is_file() and (kept / TOKEN).read_text(encoding="utf-8") == token):
        return _recover(run, kept)
    for name in NAMES:
        if (kept / name).exists():
            _step(os.replace, kept / name, run / name)
        elif (kept / (name + ".absent")).exists():
            (run / name).unlink(missing_ok=True)
            _step(os.unlink, kept / (name + ".absent"))
    (kept / TOKEN).unlink(missing_ok=True)
    for part in kept.glob("*.part"):
        part.unlink()
    if not any(kept.iterdir()):
        kept.rmdir()


def main(args):
    if len(args) not in (2, 3) or args[0] not in ("keep", "restore", "restore-after-run"):
        print("usage: python name_files.py keep|restore|restore-after-run <run folder> [token]", file=sys.stderr)
        return 2
    run, token = Path(args[1]), args[2] if len(args) == 3 else None
    why = check_server.refusal(run)
    if why:
        print(why, file=sys.stderr)
        return 1
    kept = run / KEPT
    if args[0] == "keep":
        _keep(run, kept, token)
    elif kept.is_dir():
        (_recover if args[0] == "restore" else lambda r, k: _restore_after_run(r, k, token))(run, kept)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
