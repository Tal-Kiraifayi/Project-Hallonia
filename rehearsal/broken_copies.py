"""Rehearsal only, never merged: breaks WayRound one way at a time and runs the core's unit tests on each copy."""
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

SOURCE = Path("core/src/main/java/dev/hallonia/spike/core/WayRound.java")
RESULTS = Path("core/build/test-results/test")

# row, what is broken, old text, new text, and which of its places (0 is the first)
COPIES = [
    ("S2", "searches in the air instead of going on",
     "return isInTheAir() ? Stride.straight(leader, false) : search(terrain, leader, stopDistance);",
     "return search(terrain, leader, stopDistance);", 0),
    ("R5", "gives up one stuck route later", "++stuckRoutes >= MOST_STUCK_ROUTES", "++stuckRoutes > MOST_STUCK_ROUTES", 0),
    ("R5", "leaves no step out", "stuckSteps.remember(at().world(), stuckOn, gameTime.getAsLong());", "", 0),
    ("R5", "gives up in the air too", "MOST_STUCK_ROUTES && here.isPresent()", "MOST_STUCK_ROUTES", 0),
    ("B2", "gives up though it stands", "return stands ? search(", "return false ? search(", 0),
    ("B3", "searches though it does not stand", "return stands ? search(", "return true ? search(", 0),
    ("X1", "walks back in the air", "return isInTheAir() ? Stride.stand() : walkBack(terrain);",
     "return walkBack(terrain);", 0),
    ("X2", "no nearest place", ".or(() -> ReachablePlace.nearestItCanGetTo(terrain, at));", ".or(Optional::empty);", 0),
    ("X2", "stands with no word", 'return noWay("nowhere it can stand within reach", middleCell(), false);',
     "return Stride.stand();", 0),
    ("X3", "says no way instead of behind", "return standBehind(Mode.BEHIND,", "return standBehind(Mode.NO_WAY,", 0),
    ("X3", "the wait does not double", "backoff.foundNothing();", "", 0),
    ("X5", "the wait does not double", "backoff.foundNothing();", "", 1),
    ("X6", "aims at the leader", "return new Stride(middleOf(start), false);", "return new Stride(leader, false);", 0),
    ("X6", "the wait does not go back", "backoff.startOver();\n        towards", "towards", 0),
    ("E4", "keeps where it last stood", "lastStanding.put();", "", 0),
]


def failed_tests():
    names = []
    for report in RESULTS.glob("*.xml"):
        for case in ET.parse(report).getroot().iter("testcase"):
            if case.find("failure") is not None or case.find("error") is not None:
                names.append(case.get("classname").rsplit(".", 1)[-1] + "." + re.sub(r"\(\)$", "", case.get("name")))
    return sorted(names)


def run_tests():
    for report in RESULTS.glob("*.xml"):
        report.unlink()
    done = subprocess.run(["spikes/body-paper/gradlew", "-p", "core", "test", "--rerun-tasks"], capture_output=True,
                          text=True)
    ran = any(RESULTS.glob("*.xml"))
    return ran, done.returncode, failed_tests(), done.stdout[-1500:] + done.stderr[-1500:]


def broken(text, old, new, place):
    at = -1
    for _ in range(place + 1):
        at = text.index(old, at + 1)
    return text[:at] + new + text[at + len(old):]


def main():
    good = SOURCE.read_text(encoding="utf-8")
    ran, code, failed, tail = run_tests()
    print(f"unbroken: ran {ran}, exit {code}, failed {failed}")
    if not ran or code or failed:
        print(tail)
        return 1
    missed = 0
    for row, what, old, new, place in COPIES:
        SOURCE.write_text(broken(good, old, new, place), encoding="utf-8")
        ran, code, failed, tail = run_tests()
        SOURCE.write_text(good, encoding="utf-8")
        verdict = "CAUGHT" if ran and failed else "NOT SHOWN"
        missed += verdict != "CAUGHT"
        print(f"{row}, {what}: {verdict}")
        for name in failed:
            print("    " + name)
        if not ran:
            print(tail)
    print(f"{len(COPIES)} broken copies, {missed} not caught")
    return 1 if missed else 0


if __name__ == "__main__":
    sys.exit(main())
