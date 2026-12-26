# Not counted: four Paper starts for the two checks of #189 that the runs before did not show. After a stall this Paper runs
# only about 5 late ticks at once (35 ticks in the 1.5 s after a stall of 1.8 s), so 40 ticks are over about 1.75 s after it.
# An answer 1.9 s after the stall is inside the 2 seconds the checks allow, and too late for a limit of 40 ticks alone.
# Start a and c with the mend of #320 (the check must pass), b and d with the lines from before it (the check must fail).
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit fits)
import re, shutil, subprocess, sys
from pathlib import Path

CHECKS = "src/headless/java/dev/hallonia/spike/paper/"

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

# A server tick held for 1.8 s: under the 2 s at which the game gives up late ticks, so about 36 of them come in a burst.
STALL = "LoopHttp.pause(1_800);"
# The stalls, the slow threads beside them, and attempts to the machine's own addresses that get no answer: a listener whose
# queue is full takes no more, and the machine then drops the attempt in silence, as a firewall would. No firewall is touched.
DISTURBED = [
    (CHECKS + "LoopHttp.java", "    private LoopHttp() {\n    }\n", """    private LoopHttp() {
    }

    static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException stopped) {
            throw new IllegalStateException(stopped);
        }
    }

    private static final List<AutoCloseable> KEPT_OPEN = new java.util.concurrent.CopyOnWriteArrayList<>();

    private static InetSocketAddress silent(InetAddress address) throws IOException {
        java.net.ServerSocket full = new java.net.ServerSocket(0, 1, address);
        KEPT_OPEN.add(full);
        InetSocketAddress place = new InetSocketAddress(address, full.getLocalPort());
        for (int tried = 0; tried < 10; tried++) {
            Socket filler = new Socket();
            KEPT_OPEN.add(filler);
            try {
                filler.connect(place, 500);
            } catch (SocketTimeoutException nobodyAnswers) {
                return place;
            }
        }
        throw new IllegalStateException("the listener's queue never filled");
    }
"""),
    (CHECKS + "LoopHttp.java", "socket.connect(new InetSocketAddress(address, port), REFUSAL_LIMIT_MILLIS);",
     "socket.connect(address.isLoopbackAddress() ? new InetSocketAddress(address, port) : silent(address), REFUSAL_LIMIT_MILLIS);"),
    (CHECKS + "LoopChecks.java",
     'waitCall = LoopHttp.send(port, LoopHttp.post(port, LoopHttp.toolCall("wait_for_event")));',
     """waitCall = LoopHttp.send(port, LoopHttp.post(port, LoopHttp.toolCall("wait_for_event"))).thenApplyAsync(answer -> {
                    LoopHttp.pause(1_900);
                    return answer;
                });"""),
    (CHECKS + "LoopChecks.java",
     "                demo.onQuit(new PlayerQuitEvent(player.asPlayer(), Component.empty()));\n                quitAt = tick;\n",
     "                " + STALL + "\n"
     "                demo.onQuit(new PlayerQuitEvent(player.asPlayer(), Component.empty()));\n                quitAt = tick;\n"),
    (CHECKS + "AiOrderChecks.java",
     'waiting = LoopHttp.inTheBackground(() -> callTool(waitPort, "wait_for_event", Map.of(), busy));',
     """waiting = LoopHttp.inTheBackground(() -> {
                        LoopHttp.pause(3_700);
                        return callTool(waitPort, "wait_for_event", Map.of(), busy);
                    });"""),
    (CHECKS + "AiOrderChecks.java",
     "                deadBody = companion.body();\n                deadBody.setHealth(0.0);\n",
     "                " + STALL + "\n                deadBody = companion.body();\n                deadBody.setHealth(0.0);\n"),
    (CHECKS + "AiOrderChecks.java", "                body.setHealth(0.0);\n                killedAfter = lastTick;\n",
     "                body.setHealth(0.0);\n                " + STALL + "\n                killedAfter = lastTick;\n"),
    (CHECKS + "AiOrderChecks.java",
     '            onMain(() -> owner.type("ask", "fetch", "wood"));\n            expectEqual(1, queued(), "requests queued before the typed come");\n',
     '            LoopHttp.pause(6_000);\n            onMain(() -> owner.type("ask", "fetch", "wood"));\n'
     '            expectEqual(1, queued(), "requests queued before the typed come");\n'),
    (CHECKS + "AwayOrderChecks.java",
     '            requestQueued("fetch wood");\n            Typed fiveWords = ',
     "            onMain(() -> " + STALL.rstrip(";") + ");\n            LoopHttp.pause(11_000);\n"
     '            requestQueued("fetch wood");\n            Typed fiveWords = '),
]
OLD_WAIT_LIMIT = (CHECKS + "AiOrderChecks.java",
    """            expect(own.loop().loop().hasOpenWait(), "the AI's wait call was no longer open once the body was dead");\n""",
    """            if (!own.loop().loop().hasOpenWait()) {
                return tick - KILL_AT > 40 ? end(Outcome.fail("the AI's wait call was not open 40 ticks after the kill")) : null;
            }
""")
MENDS_OUT = [
    (CHECKS + "LoopChecks.java", "return ticksPassed && clockPassed", "return ticksPassed"),
    (CHECKS + "LoopChecks.java", "} else if (!attempt.refused()) {", "} else if (false && !attempt.refused()) {"),
    (CHECKS + "AiOrderChecks.java", "                if (!own.loop().loop().hasOpenWait()) {\n                    long limit = ",
     "                if (false) {\n                    long limit = "),
    (CHECKS + "AiOrderChecks.java", "companionTicksSinceKill >= 1 && !readyToCome;", "companionTicksSinceKill >= 1 && false;"),
    (CHECKS + "AwayOrderChecks.java", "            // the words are typed before the line due on their 200th own tick however long the thread took.\n            return true;",
     "            // the words are typed before the line due on their 200th own tick however long the thread took.\n            return false;"),
]
QUIT, DEAD, COME, AWAY = ("loop_wait_ends_when_owner_quits", "loop_order_while_dead_in_return",
                          "loop_typed_come_while_dead_keeps_request", "loop_typed_order_to_a_companion_away_tells_too_far_away")
ENDPOINT = "loop_endpoint_on_loopback_only"

# Each start: edits (file, exact old text found once, new text) and proofs (name, check, wanted verdict, pattern in its detail).
PAUSE = DISTURBED[0]
QUIT_ALONE = [PAUSE] + [edit for edit in DISTURBED if edit[0].endswith("LoopChecks.java")]
DEAD_ALONE = [PAUSE] + [edit for edit in DISTURBED if edit[0].endswith("AiOrderChecks.java") and ("waitPort" in edit[1] or "deadBody = " in edit[1])]
assert len(QUIT_ALONE) == 3 and len(DEAD_ALONE) == 3
STARTS = {
    "a": {"edits": QUIT_ALONE, "proofs": [("#189 quit, stalled", QUIT, "PASS", r".")]},
    "b": {"edits": QUIT_ALONE + MENDS_OUT[:1], "proofs": [("#189 quit, stalled, mend out", QUIT, "FAIL", r"no answer 40 ticks")]},
    "c": {"edits": DEAD_ALONE, "proofs": [("#189 dead, stalled", DEAD, "PASS", r".")]},
    "d": {"edits": DEAD_ALONE + MENDS_OUT[2:3] + [OLD_WAIT_LIMIT],
          "proofs": [("#189 dead, stalled, mend out", DEAD, "FAIL", r"was not open 40 ticks after the kill")]},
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
