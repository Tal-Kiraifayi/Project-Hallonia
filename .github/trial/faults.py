# Not counted: planted faults of the Book of Life as an item (step 3, branch feat/book-item, over feat/job-after-death).
# As faults-book3.py, but for the recipe's fault in b1, which run 199 did not show.
# One start in run 1, two in run 2, one in run 3. Twenty results expected, all SHOWN: 11 (b1), 4 (b2), 1 (b4), 4 (b3).
# What a unit test of the core shows alone has no fault here: the logins on page 2, the facts of page 3, the record's key.
# Usage: as faults-main3.py, whose form, helpers and red proofs of the normal start (#510) this keeps.
import os, re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

PAPER = "src/main/java/dev/hallonia/spike/paper/"
CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
DRAFT = PAPER + "PackDraft.java"
HAND_OVER = PAPER + "pack/PackHandOver.java"
ITEM = PAPER + "pack/LifeBookItem.java"
LIFE_BOOK = CORE + "loop/LifeBook.java"
LIFE_BOOKS = PAPER + "LifeBooks.java"
LOOP_GAME = PAPER + "PaperLoopGame.java"
PAGES = CORE + "OwnerPages.java"
OWNERS = "life_book_keeps_its_owners_pages_and_no_other"
KEPT = "life_book_pages_after_a_death_a_login_and_a_restart"
FOREIGN = "life_book_takes_nothing_from_another_players_or_a_forged_copy"
SIGNED = "life_book_signed_copy_empties_no_page"
SLOT = "life_book_slot_gives_copies_and_never_empties"
NOBODY = "life_book_is_wanted_by_nobody"

# 'run' is the Paper job that makes the start. No proof is decided by another fault of its start.
STARTS = {
    # Eleven guards left out, each seen by a check of its own.
    'b1': {
        'run': 1,
        'edits': [
            (PAGES, "if (bytes > MOST_BYTES) {", "if (bytes > 4 * MOST_BYTES) {"),
            (PAGES, "boolean changed = !isAt(at, fits, opened);", "boolean changed = true;"),
            (LIFE_BOOKS, "if (isCopyOf(writer, after)) {", "if (after != null) {"),
            (HAND_OVER, "            PackLook look) {\n        to.ownerPagesAre(from.ownerPages());\n",
             "            PackLook look) {\n"),
            (LIFE_BOOKS, "if (isCopyOf(writer, before) && companions", "if (companions"),
            (LIFE_BOOKS, "now - last >= PAUSE_TICKS", "now - last >= 0"),
            (LIFE_BOOKS, "if (ticks % PAUSE_TICKS == 0) {", "if (ticks % 5 == 0) {"),
            (LIFE_BOOKS, "if (companion == null || companion.pack().standstill().isPresent()) {",
             "if (companion == null) {"),
            # The signed content every written book has by default stays on the copy. Until run 199 this set content of
            # its own before that line, which took it off again: not shown.
            (ITEM, "        copy.unsetData(DataComponentTypes.WRITTEN_BOOK_CONTENT);\n", ""),
            (LIFE_BOOK, "PAGES_IN_A_COPY = 30;", "PAGES_IN_A_COPY = 100;"),
            (LOOP_GAME, "        books.heard(line);\n", ""),
        ],
        'proofs': [
            ("A page is as long as its writer likes", OWNERS, 'FAIL', r"written: the pack has "),
            ("An old copy puts its old page back", "life_book_stale_copy_puts_no_old_page_back", 'FAIL',
             r"written in an old copy: the pack has "),
            ("A signed copy is read like any other", SIGNED, 'FAIL', r"signed: the owner was told "),
            ("/companion fresh loses the pages", KEPT, 'FAIL', r"^fresh: the pack has "),
            ("What is written in somebody else's copy is kept", FOREIGN, 'FAIL', r"somebody else's: the pack has "),
            ("Copies come as fast as the clicks", SLOT, 'FAIL', r"a second copy in the same second"),
            ("A held copy is renewed four times a second", "life_book_in_hand_is_renewed_once_a_second", 'FAIL',
             r"two renewals within a second: "),
            ("A page is taken while the companion stands still",
             "life_book_keeps_nothing_while_the_companion_stands_still", 'FAIL', r"stands still: the pack has "),
            ("The game's recipe copies the book", NOBODY, 'FAIL', r"ours true"),
            ("A copy has all 100 pages", "life_book_fullest_chest_fits_in_a_packet", 'FAIL',
             r"bytes of at most 8388608, deflated "),
            ("The book doesn't hear of a new line in the log", "life_book_draws_its_pages_from_the_log", 'FAIL',
             r"timed out; wrong \[\]"),
        ],
    },
    # Formatting codes come through; copies stack; any player's copy in hand is renewed as one's own; what a copy had
    # before its renewal doesn't count as opened.
    'b2': {
        'run': 2,
        'edits': [
            (PAGES, "point != FORMATTING && ", ""),
            (ITEM, "        copy.setData(DataComponentTypes.MAX_STACK_SIZE, 1);\n", ""),
            (LIFE_BOOKS, "                mayShow.add(last.before());\n", ""),
            (LIFE_BOOKS, "        if (isCopyOf(owner, held)) {", "        if (LifeBookItem.ownerOf(held).isPresent()) {"),
        ],
        'proofs': [
            ("Formatting codes come through", OWNERS, 'FAIL', r"written: the pack has [^;]*hello \u00a7cred"),
            ("Copies stack", SLOT, 'FAIL', r"copies stack"),
            ("A copy opened as it is renewed puts its old page back",
             "life_book_opened_as_it_is_renewed_puts_no_old_page_back", 'FAIL',
             r"opened as it was renewed: the pack has "),
            ("Somebody else's copy is renewed as one's own", FOREIGN, 'FAIL', r"somebody else's is now "),
        ],
    },
    # A copy is a writable book, which a librarian buys. Alone, as no copy is known for ours then.
    'b4': {
        'run': 2,
        'edits': [
            (ITEM, "ItemStack copy = new ItemStack(Material.WRITTEN_BOOK);\n        copy.editMeta(",
             "ItemStack copy = new ItemStack(Material.WRITABLE_BOOK);\n        copy.editMeta("),
        ],
        'proofs': [
            ("A librarian buys the book", NOBODY, 'FAIL', r"a book of our kind wanted true"),
        ],
    },
    # The record is written without the pages; a page has as many lines as its writer likes; a signed copy is read, and
    # what is missing in it is taken for blank, which is the loss the review of 5a279292 found; and what a copy had
    # before any renewal, however old, counts as opened.
    'b3': {
        'run': 3,
        'edits': [
            (DRAFT, "companion.healthToStore(), companion.pack().ownerPages());",
             "companion.healthToStore(), dev.hallonia.spike.core.OwnerPages.BLANK);"),
            (PAGES, "for (int line = 0; line < LINES; line++) {", "for (int line = 0; line < 99; line++) {"),
            (PAGES, "if (changed && !sent || fits.isEmpty() && !typed.isBlank()) {",
             "if (fits.isEmpty() && !typed.isBlank()) {"),
            (LIFE_BOOKS, "if (isCopyOf(writer, after)) {", "if (after != null) {"),
            (LIFE_BOOKS, "if (last != null && Bukkit.getCurrentTick() - last.tick() <= PAUSE_TICKS) {",
             "if (last != null) {"),
        ],
        'proofs': [
            ("The pages are not in the record", KEPT, 'FAIL', r"^written: the record has "),
            ("A signed copy empties the owner's pages", SIGNED, 'FAIL', r"signed: the pack has "),
            ("A text its owner took away comes back", "life_book_page_is_emptied_by_its_owner_alone", 'FAIL',
             r"emptied: the pack has "),
            ("A page has more than 14 lines", OWNERS, 'FAIL', r"written: the pack has "),
        ],
    },
}

# The red proofs of normal_start_check.py, which has no row in the results. Each fault is caught by one line of that
# check, named here, and 'said' is all it may say: that problem and no other, and what it saw of the other fact.
NORMAL_START_CHECK = "normal_start_check.py"
DEMO_MODE = "src/main/java/dev/hallonia/spike/paper/DemoMode.java"
NORMAL_START_FAULTS = {
    # The server is prepared as the demo does it.
    'peaceful': {
        'what': 'The normal start makes every world peaceful',
        'line': 'difficulty',
        'edits': [
            (DEMO_MODE,
             '        if (mode == StartMode.DEMO) {\n            prepareTheServerForTesters();\n',
             '        if (true) {\n            prepareTheServerForTesters();\n'),
        ],
        'said': r'^normal start check: FAIL: the difficulty was (\w+) without the plugin and Peaceful with it\.'
                r' Seen: difficulty \1 without the plugin and Peaceful with it; operators 0 and 0$',
    },
    # A made-up id that nobody has, made an operator by the start itself: a join is not seen by that check.
    'operator': {
        'what': 'The normal start makes an offline player an operator',
        'line': 'operators',
        'edits': [
            (DEMO_MODE,
             '    void start() {\n        if (mode == StartMode.DEMO) {\n',
             '    void start() {\n        Bukkit.getOfflinePlayer(java.util.UUID.fromString('
             '"00000000-0000-4000-8000-000000000001")).setOp(true);\n        if (mode == StartMode.DEMO) {\n'),
        ],
        'said': r'^normal start check: FAIL: the operator list changed with no flag\.'
                r' Seen: difficulty (\w+) without the plugin and \1 with it; operators 0 and 1$',
    },
    # The plugin's own start-up opens the port as the demo's does: the check in the server's run doesn't go that way.
    'ai-port': {
        'what': 'The normal start opens the AI port as the demo does',
        'line': 'AI port',
        'edits': [
            ("src/main/java/dev/hallonia/spike/paper/CompanionPlugin.java",
             '        startAiLoop(mode);\n', '        startAiLoop(StartMode.DEMO);\n'),
        ],
        'said': r'^normal start check: FAIL: something listens on the AI port in a normal start with no setting'
                r'(?!.*(the difficulty was|operator list changed))',
    },
}
# The judge's own line for a check, whole (spikes/check_results.py).
JUDGED = {"FAIL": "  {}: failed", "ERROR": "  {}: the check itself threw; see its detail in the results"}


def where(root, name):
    """The file's place now: as named, or in the package below that folder where the sorting (#129) moved it."""
    if (root / name).is_file():
        return name
    folder, file = name.rsplit("/", 1)
    moved = [p.relative_to(root / folder).as_posix() for p in (root / folder).rglob(file)]
    if len(moved) != 1:
        raise SystemExit(f"{name}: not there, and found {len(moved)} times below its folder")
    return f"{folder}/{moved[0]}"


def untouched(root, edits):
    """The files the edits will change, as they are now, to put them back afterwards."""
    return {name: (root / name).read_bytes() for name in {where(root, named) for named, _, _ in edits}}


def edited(root, edits):
    """The files as the edits leave them; an edit whose old text is not there exactly once stops everything."""
    new = {}
    for named, old, text in edits:
        name = where(root, named)
        before = new.get(name) or (root / name).read_text(encoding="utf-8")
        if before.count(old) != 1:
            raise SystemExit(f"{name}: found {before.count(old)} times: {old[:70]!r}")
        new[name] = before.replace(old, text)
    return new


def rows(tsv):
    """The rows by check; a check with two rows stops everything, as neither could be trusted."""
    found = {}
    for line in tsv.read_text(encoding="utf-8").splitlines()[1:]:
        cells = line.split("\t")
        if len(cells) >= 4:
            if cells[0] in found:
                raise SystemExit(f"{tsv.name}: two rows for {cells[0]}")
            found[cells[0]] = cells
    return found


def one_start(root, out, name, start, counted, say):
    """One start with its faults, and what it showed. False if no other start may follow."""
    say(f"## Start {name}")
    originals = untouched(root, start["edits"])
    results = root / "server/spike-results.tsv"
    log = root / "build/headless-server.log"
    for old in (results, log):
        old.unlink(missing_ok=True)
    try:
        for file, text in edited(root, start["edits"]).items():
            (root / file).write_text(text, encoding="utf-8", newline="\n")
        with open(out / f"gradle-{name}.txt", "w", encoding="utf-8") as gradle:
            status = subprocess.run(["./gradlew", "--console=plain", "headlessChecks"], cwd=root, stdout=gradle,
                                    stderr=subprocess.STDOUT, timeout=720).returncode
    except subprocess.TimeoutExpired:
        say("INCONCLUSIVE: this start took over 12 minutes; no start after it, as its server may still run")
        return False
    finally:
        for file, content in originals.items():
            (root / file).write_bytes(content)
    say(f"exit status {status}")
    if log.is_file():
        say(f"'can't keep up' lines in the server log: {log.read_text(encoding='utf-8', errors='replace').count(chr(39) + 't keep up')}")
    if not results.is_file():
        say("INCONCLUSIVE: this start wrote no results")
        return True
    shutil.copy(results, out / f"results-{name}.tsv")
    if log.is_file():
        shutil.copy(log, out / f"server-{name}.log")
    now = rows(results)
    judged = (out / f"gradle-{name}.txt").read_text(encoding="utf-8").splitlines()
    for what, check, wanted, pattern in start["proofs"]:
        before = counted.get(check, ["", "missing"])[1]
        cells = now.get(check, [check, "missing", "", ""])
        # The judge says nothing of a check that passed.
        told = judged.count(JUDGED[wanted].format(check)) if wanted in JUDGED else 1
        # A start whose checks must all pass ends well; one with a check that must fail does not.
        shown = ((status != 0) == (wanted != "PASS") and told == 1 and before == ("missing" if check == OUTSIDE_ROW else "PASS") and cells[1] == wanted
                 and re.search(pattern, cells[3], re.S))
        say(f"{what}: {'SHOWN' if shown else 'NOT SHOWN'}; {check}: {before} in the counted pass, {cells[1]} here"
            + ("" if shown else f"; the judge's line {told} time(s); detail: {cells[3][:1200]}"))
    proved = {check for _, check, _, _ in start["proofs"]}
    others = sorted(check for check in counted.keys() | now.keys()
                    if check not in proved and counted.get(check, ["", "missing"])[1] != now.get(check, ["", "missing"])[1])
    say(f"other verdicts that changed with these faults: {len(others)}")
    if start.get("only"):
        say("ONLY THIS CHECK FAILED" if not others else "NOT ONLY THIS CHECK")
    for check in others:
        say(f"  {check}: {counted.get(check, ['', 'missing'])[1]} -> {now.get(check, ['', 'missing'])[1]}")
    return True


def normal_start_red(root, out, fault):
    """Whether the check of the normal start fails on a plugin with this fault, by the line meant for it alone."""
    out.mkdir(parents=True, exist_ok=True)
    edits = fault["edits"]
    originals = untouched(root, edits)
    told = out / "gradle.txt"
    status = None
    try:
        for file, text in edited(root, edits).items():
            (root / file).write_text(text, encoding="utf-8", newline="\n")
        with open(told, "w", encoding="utf-8") as gradle:
            status = subprocess.run(["./gradlew", "--console=plain", "normalStartCheck"], cwd=root, stdout=gradle,
                                    stderr=subprocess.STDOUT, timeout=720).returncode
    except subprocess.TimeoutExpired:
        pass
    finally:
        for file, content in originals.items():
            (root / file).write_bytes(content)
    text = told.read_text(encoding="utf-8", errors="replace")
    lines = re.findall(r"^normal start check: .*$", text, re.M)
    shown = status not in (None, 0) and len(lines) == 1 and re.search(fault["said"], lines[0])
    report = (f"{fault['what']}: {'SHOWN, caught by the' if shown else 'NOT SHOWN by the'} {fault['line']} line; exit status"
              f" {'none, ended after 12 minutes' if status is None else status}; the check said: {lines or 'nothing'}")
    (out / "result.txt").write_text(report + "\n", encoding="utf-8")
    print(report, flush=True)
    if not lines:
        print(text[-4000:])
    return bool(shown)


def workflow_loads():
    """The trial workflow must parse, with BASELINE and RELOAD_COMMIT under env and its jobs (run 60 lost its env line).

    For use before a push, from .github/trial. A job moves this script out of the tested tree first, where no workflow
    stands beside it (run 61), and has no need of it: the workflow is running already."""
    here = Path(__file__).resolve().parent
    if (here.name, here.parent.name) != ("trial", ".github"):
        return "the workflow is not checked from here"
    import yaml
    path = here.parent / "workflows" / "server-checks-trial.yml"
    doc = yaml.safe_load(path.read_text(encoding="utf-8"))
    env = doc.get("env") or {}
    for name in ("BASELINE", "RELOAD_COMMIT"):
        if not re.fullmatch(r"[0-9a-f]{40}", str(env.get(name, ""))):
            sys.exit(f"{path.name}: env.{name} is missing or not a full sha")
    if not doc.get("jobs"):
        sys.exit(f"{path.name}: no jobs")
    return "the workflow loads with env.BASELINE, env.RELOAD_COMMIT and jobs"


def main():
    root = Path(sys.argv[1]).resolve()
    for start in STARTS.values():
        edited(root, start["edits"])
    # A commit without that check has nothing for its fault to be put in.
    if (root / NORMAL_START_CHECK).is_file():
        for fault in NORMAL_START_FAULTS.values():
            edited(root, fault["edits"])
    if "--check" in sys.argv:
        print(f"every edit fits once; {workflow_loads()}")
        return
    out = Path(sys.argv[2]).resolve()
    if "--normal-start" in sys.argv:
        sys.exit(0 if normal_start_red(root, out, NORMAL_START_FAULTS[sys.argv[4]]) else 1)
    out.mkdir(parents=True, exist_ok=True)
    counted = rows(Path(sys.argv[3]))

    def say(line):
        print(line, flush=True)
        with open(out / "report.txt", "a", encoding="utf-8") as report:
            report.write(line + "\n")

    run = int(os.environ.get("TRIAL_RUN", "0"))
    for name, start in STARTS.items():
        if start["run"] == run and not one_start(root, out, name, start, counted, say):
            break


if __name__ == "__main__":
    main()
