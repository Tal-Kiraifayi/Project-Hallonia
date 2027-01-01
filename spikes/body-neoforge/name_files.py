"""Keeps the two name files of a check server's run folder aside during a checks run, and puts them back (TD-25).

The checks run makes the game write usercache.json and usernamecache.json in run/. The copy lives INSIDE the run folder
it was taken from, in KEPT: a replaced folder has no copy, a missing one is refused and never made. Every call
asks check_server.py's rule first (marked, no town/). Bytes are copied or moved, never read.

    python name_files.py keep <run folder> <token file>               recover pending work, keep the files aside
    python name_files.py restore <run folder>                         recover pending work
    python name_files.py restore-after-run <run folder> <token file>  the run's own finalizer

SCOPE. Run one check run at a time in a run folder: a restore or a second run started while its server is still up can lose the newer name files. Within that, a kill between two steps loses no byte.

Pending work is a kept name file (<name> or <name>.absent), never only the folder. A RECOVERY never uses up the original,
because it cannot tell a killed run from a live one: per name it archives the present file as KEPT/replaced-N/<name>
(N: next free number, the developer's to delete), puts a COPY of the kept file in place (staging name
<name>.restoring, then os.replace), and moves the kept file itself to replaced-N/<name>.kept (the marker as <name>.absent). The original
stays in replaced-N; a kill between two steps loses no byte, a retry may make one more folder. Only the
finalizer of the run that kept the files (the token keep wrote, in KEPT and in the token file under build/) moves them
back, its server having ended. A killed run leaves both tokens, so the caller makes a keep of its own come first, always
(the build file's dependsOn). Staging names of ours: <name>.keeping and <name>.restoring; nothing else is deleted.
"""

import os
import shutil
import sys
import uuid
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "body-paper"))
import check_server  # noqa: E402  (the path line above has to come first)

NAMES = ("usercache.json", "usernamecache.json")
KEPT = ".hallonia-name-files-kept"
TOKEN = "token"


def _step(action, *args, **kwargs):
    """Every change goes through here, so a test can stop it between two."""
    return action(*args, **kwargs)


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
        folder = folder or _new_folder(kept)
        if (run / name).exists():
            _step(os.replace, run / name, folder / name)
        if (kept / name).exists():
            _step(shutil.copyfile, kept / name, run / (name + ".restoring"))
            _step(os.replace, run / (name + ".restoring"), run / name)
            _step(os.replace, kept / name, folder / (name + ".kept"))
        else:
            _step(os.replace, kept / (name + ".absent"), folder / (name + ".absent"))
    if folder:
        print(f"files were left kept by an earlier run: the ones now in the run folder are in {KEPT}/{folder.name}/")


def _keep(run, kept, token_file):
    if any(_pending(kept, name) for name in NAMES):
        _recover(run, kept)
    kept.mkdir(exist_ok=True)
    for name in NAMES:
        part = kept / (name + ".keeping")
        if (run / name).exists():
            _step(shutil.copyfile, run / name, part)
            _step(os.replace, part, kept / name)  # under its own name only once whole
        else:
            _step((kept / (name + ".absent")).write_bytes, b"")
    token = uuid.uuid4().hex
    _step(token_file.parent.mkdir, parents=True, exist_ok=True)
    _step(token_file.write_text, token, encoding="utf-8")
    _step((kept / TOKEN).write_text, token, encoding="utf-8")


def _finalize(run, kept, token_file):
    token = token_file.read_text(encoding="utf-8") if token_file.is_file() else None
    if not token or not (kept / TOKEN).is_file() or (kept / TOKEN).read_text(encoding="utf-8") != token:
        return _recover(run, kept)
    for name in NAMES:
        if (kept / name).exists():
            _step(os.replace, kept / name, run / name)
        elif (kept / (name + ".absent")).exists():
            _step((run / name).unlink, missing_ok=True)
            _step((kept / (name + ".absent")).unlink)
    _step((kept / TOKEN).unlink)
    _step(token_file.unlink)
    if not any(kept.iterdir()):
        kept.rmdir()


def main(args):
    if len(args) not in (2, 3) or args[0] not in ("keep", "restore", "restore-after-run") or \
            (args[0] != "restore") != (len(args) == 3):
        print("usage: python name_files.py keep|restore-after-run <run folder> <token file> | restore <run folder>",
              file=sys.stderr)
        return 2
    run, kept = Path(args[1]), Path(args[1]) / KEPT
    why = check_server.refusal(run)
    if why:
        print(why, file=sys.stderr)
        return 1
    token_file = Path(args[2]) if len(args) == 3 else None
    if args[0] == "keep":
        _keep(run, kept, token_file)
    elif kept.is_dir():
        _recover(run, kept) if args[0] == "restore" else _finalize(run, kept, token_file)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
