"""Reads the log of make-test-world.sh and says whether the town came out as the standard asks.

    python town_report.py <build log>

Passes when the town was generated and every profession has its job block on its own lot and a villager of
that profession. Exits 1 otherwise.
"""

import re
import subprocess
import sys
from pathlib import Path

# A job block counts as on its lot within this many blocks of the lot's entrance.
LOT_REACH = 14
COUNTED = ["villagers", "iron golems"]
# The console colours parts of its answers.
COLOUR_CODES = re.compile(r"\x1b\[[0-9;]*m")
# Lines that mean a command went wrong. The server's own start-up warnings are not among them.
TROUBLE = re.compile(r"System chat: .*(not loaded|Failed|Unknown or incomplete|Incorrect argument|Could not find|Invalid)")


def trades():
    printed = subprocess.run([sys.executable, str(Path(__file__).with_name("town_datapack.py")), "--trades"],
                             capture_output=True, text=True, check=True).stdout
    return [(name, int(x), int(z)) for name, x, z in (line.split() for line in printed.splitlines())]


def yard_tests():
    printed = subprocess.run([sys.executable, str(Path(__file__).with_name("town_datapack.py")), "--yard"],
                             capture_output=True, text=True, check=True).stdout
    return [line.split("|")[1] for line in printed.splitlines()]


def nearest(log, kind):
    """Where the console found the nearest job block or bell of this kind, with how far it was each time."""
    found = re.findall(rf"The nearest minecraft:{kind} is at \[(-?\d+), ~, (-?\d+)\] \((\d+) blocks away\)", log)
    return [((int(x), int(z)), int(away)) for x, z, away in found]


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    log = COLOUR_CODES.sub("", Path(sys.argv[1]).read_text(encoding="utf-8", errors="replace"))
    failures = []

    town = re.search(r'Generated structure "?hallonia:test_town"? at (-?\d+), (-?\d+), (-?\d+)', log)
    print("Standard test town")
    print(f"  town generated: {'yes, at ' + ', '.join(town.groups()) if town else 'NO'}")
    if not town:
        failures.append("the town was not generated")

    print(f"  {'profession':<14} {'job block on its lot':<28} villager")
    for name, _, _ in trades():
        blocks = [(at, away) for at, away in nearest(log, name) if away <= LOT_REACH]
        has_villager = re.search(rf"\] TRADE {name}\b", log) is not None
        where = "at x %d, z %d" % blocks[0][0] if blocks else "NO"
        print(f"  {name:<14} {where:<28} {'yes' if has_villager else 'NO'}")
        if not blocks:
            failures.append(f"no {name} job block on its lot")
        if not has_villager:
            failures.append(f"no {name} villager")

    lots = len(re.findall(r"Generated jigsaw at", log))
    print(f"  trade buildings placed: {lots} of {len(trades())}")
    for kind, label in (("meeting", "bell"), ("home", "bed")):
        found = nearest(log, kind)
        print(f"  nearest {label} to the town centre: {'at x %d, z %d' % found[0][0] if found else 'none'}")
        if not found:
            failures.append(f"the town has no {label}")
    # Each console test answers "Test passed", with a count when it counted entities, or "Test failed".
    answers = [found.group(2) or found.group(1) for found
               in re.finditer(r"Test (passed)(?:\. Count: (\d+))?|Test failed", log)]
    for label, answer in zip(COUNTED, answers):
        print(f"  {label}: {answer if answer and answer.isdigit() else 0}")
    # The yard tests follow the two counts, in the order the generator lists them.
    for label, answer in zip(yard_tests(), answers[len(COUNTED):]):
        print(f"  yard, {label}: {'yes' if answer else 'NO'}")
        if not answer:
            failures.append(f"yard: {label} is missing")

    for line in log.splitlines():
        if TROUBLE.search(line):
            print("  log: " + line.strip()[:200])
            failures.append("a command went wrong")
    if failures:
        print("FAILED: " + "; ".join(failures))
        sys.exit(1)
    print(f"PASSED: {len(trades())} professions, each with its building and its villager")


if __name__ == "__main__":
    main()
