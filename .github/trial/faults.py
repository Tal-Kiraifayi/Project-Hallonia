# Not counted: the address starts of #190 (HAL-CHK-16) and the stall start 189d of #189 (HAL-CHK-15) at
# 2324f7aca973cb2648201d9bf549cb9c87d7d8b6. Paper job 1 runs 190a and 190b after its counted pass (12 minutes at most each): a
# machine with no address but the loopback, and one whose other address drops the connection; both must FAIL, as the check's
# README row says. They are a second try after run 70, where the namespace cut the build off from the idle daemon of the
# counted pass. Paper job 2 runs 189d: a sleep on the main thread in the away-order check, which must still PASS. The other
# 189 starts were shown in run 70 and are removed.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit
# fits once; the environment variable TRIAL_RUN names the Paper job, and only the starts of that run are made)
import os, re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"
LEAVE_CHECK = "loop_ai_app_not_closed_or_never_attached_companion_stays"
LEAVE_FILE = "src/headless/java/dev/hallonia/spike/paper/AiLeaveChecks.java"

AWAY_CHECKS = "src/headless/java/dev/hallonia/spike/paper/AwayOrderChecks.java"
# Right after the companion's own tick found the body gone, where the five typed words race the 200th own tick: 3 s is 60 ticks
# owed, past the burst a thread could lose by, and short of the check's 10 s.
STALL_AFTER_THE_BODY_WENT = (AWAY_CHECKS, "            untilItsOwnTickSawTheBodyGo();\n            requestQueued(\"fetch wood\");\n            Typed fiveWords",
                             "            untilItsOwnTickSawTheBodyGo();\n"
                             "            onMain(() -> { try { Thread.sleep(3000); } catch (InterruptedException interrupted) "
                             "{ Thread.currentThread().interrupt(); } });\n"
                             "            requestQueued(\"fetch wood\");\n            Typed fiveWords")

# A machine of its own inside the job's machine (a network namespace; no setting of the job's network is changed, and the
# namespace is deleted at the end). The check server runs in it as the job's user, offline: the counted pass has cached all.
NAMESPACE = "trialnet"


def in_namespace(setup):
    """The command of a start inside a network namespace with only what `setup` (root, inside it) adds to its loopback."""
    return ["bash", "-c", f"""set -euo pipefail
# The job's own daemons hold locks of ~/.gradle that are handed over through the loopback, which the namespace cuts off.
./gradlew --stop
sudo ip netns add {NAMESPACE}
trap 'sudo ip netns delete {NAMESPACE}' EXIT
sudo ip netns exec {NAMESPACE} ip link set lo up
{setup}
sudo ip netns exec {NAMESPACE} sudo -H -u "$(id -un)" env "PATH=$PATH" "JAVA_HOME=${{JAVA_HOME:-}}" ./gradlew --offline --no-daemon --console=plain headlessChecks
"""]


VETH = (f"sudo ip netns exec {NAMESPACE} sh -c 'ip link add va type veth peer name vb && ip addr add 10.99.0.1/24 dev va"
        " && ip link set va up && ip link set vb up'")
SILENT = f"sudo ip netns exec {NAMESPACE} iptables -A INPUT -d 10.99.0.1 -j DROP"
LOOPBACK = "loop_endpoint_on_loopback_only"

STARTS = {
    "189d": {"run": 2, "edits": [STALL_AFTER_THE_BODY_WENT], "proofs": [
        ("five typed orders to a companion away are each told too far away through a stall of 3 s after the body went",
         "loop_typed_order_to_a_companion_away_tells_too_far_away", "PASS",
         r"^typed after tick \d+, \d+ of their own ticks after the body went, heard \[(Ranger is too far away\.?(, )?){5}\]")]},
    # Documented as failing here (spikes/body-paper/README.md, the row of the check): the claim cannot be shown, so no pass.
    "190a": {"run": 1, "edits": [], "command": in_namespace(""), "only": True, "proofs": [
        ("a machine with no address but the loopback", LOOPBACK, "FAIL",
         r"^this machine has no address but the loopback, so binding to no other cannot be shown$")]},
    "190b": {"run": 1, "edits": [], "command": in_namespace(VETH + "\n" + SILENT), "only": True, "proofs": [
        ("a machine whose other address drops the connection", LOOPBACK, "FAIL",
         r"^it could not be shown that no connection is taken at \[.*10\.99\.0\.1 \(no answer within \d+ ms\)")]},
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
            command = start.get("command") or ["./gradlew", "--console=plain", "headlessChecks"]
            status = subprocess.run(command, cwd=root, stdout=gradle,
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
    if "--check" in sys.argv:
        print(f"every edit fits once; {workflow_loads()}")
        return
    out = Path(sys.argv[2]).resolve()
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
