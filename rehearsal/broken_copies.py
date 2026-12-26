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
    ("S2a", "walks at the leader while it falls", "if (isFallingInto(terrain, here.get(), at.y())) {", "if (false) {", 0),
    ("S2a", "walks at the middle until it stands", "!new Step(from, landing).isDownAt(feet)", "landing.y() < from.y()", 0),
    ("S2a", "asks only how high it is",
     "return floor.isPresent() && feet < floor.getAsDouble() && !new Step(from, landing).isDownAt(feet);",
     "return feet - landing.y() > 1.0;", 0),
    ("S2a", "does not ask for its feet below the floor", "feet < floor.getAsDouble() && ", "", 0),
    ("S2a", "measures from the cell, not its floor", "feet < floor.getAsDouble()", "feet < from.y()", 0),
    ("S2a", "asks it on the ground too", "if (!isInTheAir() || lastStanding", "if (lastStanding", 0),
    ("S2a", "jumps while it falls", "return Stride.straight(middleOf(here.get()), false);",
     "return Stride.straight(middleOf(here.get()), blocked);", 0),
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
