# Not counted: one Paper start for #439 at fc9e0af8 (2026-12-27), a fault for each of the seven real_player_ checks. The one for the
# clean-up is two edits: whatever begins with the id is deleted, and a set-up whose id is taken is not refused. The ids are new
# in every run, so neither changes anything for the other checks.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit fits)
import re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

CHECKS = "src/headless/java/dev/hallonia/spike/paper/RealPlayerChecks.java"
PLAYER = "src/headless/java/dev/hallonia/spike/paper/RealPlayer.java"
STARTS = {
    "a": {
        "edits": [
            (CHECKS, "self().saveData();\n            Player second = fromItsFile();",
             "self().getPersistentDataContainer().remove(KEY);\n            self().saveData();\n"
             "            Player second = fromItsFile();"),
            (CHECKS, "event.getPlayer().isConnected());\n                store(event.getPlayer(), AT_THE_QUIT);",
             "event.getPlayer().isConnected());\n                Bukkit.getScheduler().runTask(plugin(), () -> "
             "store(event.getPlayer(), AT_THE_QUIT));"),
            (CHECKS, "runTask(plugin(), this::tidy);", "runTaskLater(plugin(), this::tidy, 2L);"),
            (CHECKS, "            } else {\n                player.hangUp();",
             "            } else {\n                player.hangUpAfterItsTick();"),
            (CHECKS, "reasons.add(event.getRespawnReason().name());",
             "event.getPlayer().getPersistentDataContainer().remove(KEY);\n"
             "                reasons.add(event.getRespawnReason().name());"),
            (CHECKS, "RealPlayer.beginSecondLogin(login);", "player.hangUp();"),
            (PLAYER, "ownFilesOf(login).forEach(RealPlayer::delete);", "namedAfter(login).forEach(RealPlayer::delete);"),
            (CHECKS, "                RealPlayer.refuseIfTaken(login);\n", ""),
        ],
        "proofs": [
            ("container not in the file", "real_player_file_holds_container_and_inventory", "FAIL",
             r'read "nothing"'),
            ("quit handler a tick late", "real_player_quit_handler_writes_into_the_last_save", "FAIL",
             r'the file holds "before"'),
            ("task two ticks late", "real_player_click_is_tidied_before_the_game_saves", "FAIL",
             r'held "untidy"'),
            ("seen after the player's tick each time", "real_player_cursor_and_trade_slots_are_in_no_file", "FAIL",
             r"WITH_ROOM: \[closed DISCONNECT, quit\] .* on the ground \{\w+=\d+, \w+=\d+, \w+=\d+\} \(\{\}\)"),
            ("container cleared at a respawn", "real_player_container_outlives_death_and_the_end", "FAIL",
             r'DEATH_THAT_DROPS: .* bread \(0\) and "nothing"'),
            ("no second login", "real_player_second_login_kicks_quits_and_saves_first", "FAIL",
             r"events \[quit DISCONNECTED\]"),
            ("whatever begins with the id deleted, a taken id not refused", "real_player_clean_up_deletes_only_its_own_files",
             "FAIL", r'the others after \[data/<id>-folder\] .*: "went through" \(refused\), that file is gone'),
        ],
    },
}
# The judge's own line for a check, whole (spikes/check_results.py).
JUDGED = {"FAIL": "  {}: failed", "ERROR": "  {}: the check itself threw; see its detail in the results"}


def edited(root, edits):
    """The files as the edits leave them; an edit whose old text is not there exactly once stops everything."""
    new = {}
    for name, old, text in edits:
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
    originals = {file: (root / file).read_bytes() for file, _, _ in start["edits"]}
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


def main():
    root = Path(sys.argv[1]).resolve()
    for start in STARTS.values():
        edited(root, start["edits"])
    if "--check" in sys.argv:
        print("every edit fits once")
        return
    out = Path(sys.argv[2]).resolve()
    out.mkdir(parents=True, exist_ok=True)
    counted = rows(Path(sys.argv[3]))

    def say(line):
        print(line, flush=True)
        with open(out / "report.txt", "a", encoding="utf-8") as report:
            report.write(line + "\n")

    for name, start in STARTS.items():
        if not one_start(root, out, name, start, counted, say):
            break


if __name__ == "__main__":
    main()
