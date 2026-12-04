"""Reads the log of make-test-world.sh and says whether the town came out as the standard asks.

    python town_report.py <build log>

Passes when the town was generated, every profession has its building, its job block on its own lot and a
villager of that profession, the town has a bell, a bed, an iron golem and at least one villager for each
profession, and the console answered every test about the yard with "passed". Exits 1 otherwise.
"""

import re
import subprocess
import sys
from pathlib import Path

# A job block counts as on its lot within this many blocks of the lot's entrance.
LOT_REACH = 14
VILLAGERS = "villagers"
GOLEMS = "iron golems"
# The two console tests that count entities, in the order make-test-world.sh asks them.
COUNTED = [VILLAGERS, GOLEMS]
# The console colours parts of its answers.
COLOUR_CODES = re.compile(r"\x1b\[[0-9;]*m")
# Lines that mean a command went wrong. The server's own start-up warnings are not among them.
TROUBLE = re.compile(r"System chat: .*(not loaded|Failed|Unknown or incomplete|Incorrect argument|Could not find|Invalid)")
# Each console test answers "Test passed", with a count when it counted entities, or "Test failed".
ANSWER = re.compile(r"Test (passed|failed)(?:\. Count: (\d+))?")


def tables(option):
    """What town_datapack.py prints for --trades or --yard: the tables the town was built from."""
    return subprocess.run([sys.executable, str(Path(__file__).with_name("town_datapack.py")), option],
                          capture_output=True, text=True, check=True).stdout.splitlines()


def trade_names():
    return [line.split()[0] for line in tables("--trades")]


def yard_labels():
    return [line.split("|")[1] for line in tables("--yard")]


def nearest(log, kind):
    """Where the console found the nearest job block or bell of this kind, with how far it was each time."""
    found = re.findall(rf"The nearest minecraft:{kind} is at \[(-?\d+), ~, (-?\d+)\] \((\d+) blocks away\)", log)
    return [((int(x), int(z)), int(away)) for x, z, away in found]


def answers_in(log):
    """Each console test's answer in the order given: whether it passed, and the count if it gave one."""
    return [(found.group(1) == "passed", int(found.group(2)) if found.group(2) else None)
            for found in ANSWER.finditer(log)]


def judge(log, trades, yard):
    """The report's lines and what is wrong with the town, from a build log without its colour codes.

    The console's answers carry no name, so they are matched to their questions by their place. That is
    only sound when every question was answered, so a missing or an extra answer fails the report by itself.
    """
    lines, failures = ["Standard test town"], []

    town = re.search(r'Generated structure "?hallonia:test_town"? at (-?\d+), (-?\d+), (-?\d+)', log)
    lines.append(f"  town generated: {'yes, at ' + ', '.join(town.groups()) if town else 'NO'}")
    if not town:
        failures.append("the town was not generated")

    lines.append(f"  {'profession':<14} {'job block on its lot':<28} villager")
    for name in trades:
        blocks = [(at, away) for at, away in nearest(log, name) if away <= LOT_REACH]
        has_villager = re.search(rf"\] TRADE {name}\b", log) is not None
        where = "at x %d, z %d" % blocks[0][0] if blocks else "NO"
        lines.append(f"  {name:<14} {where:<28} {'yes' if has_villager else 'NO'}")
        if not blocks:
            failures.append(f"no {name} job block on its lot")
        if not has_villager:
            failures.append(f"no {name} villager")

    lots = len(re.findall(r"Generated jigsaw at", log))
    lines.append(f"  trade buildings placed: {lots} of {len(trades)}")
    if lots != len(trades):
        failures.append(f"{lots} of {len(trades)} trade buildings were placed")
    for kind, label in (("meeting", "bell"), ("home", "bed")):
        found = nearest(log, kind)
        lines.append(f"  nearest {label} to the town centre: {'at x %d, z %d' % found[0][0] if found else 'none'}")
        if not found:
            failures.append(f"the town has no {label}")

    answers = answers_in(log)
    asked = len(COUNTED) + len(yard)
    if len(answers) != asked:
        failures.append(f"the console answered {len(answers)} of {asked} tests, so no answer can be matched to its question")
        lines.extend(f"  {label}: not answered" for label in COUNTED)
        lines.extend(f"  yard, {label}: not answered" for label in yard)
        return lines, failures

    counts = {label: (count or 0) if passed else 0 for label, (passed, count) in zip(COUNTED, answers)}
    lines.extend(f"  {label}: {counts[label]}" for label in COUNTED)
    if counts[VILLAGERS] < len(trades):
        failures.append(f"{counts[VILLAGERS]} villagers, fewer than the {len(trades)} professions")
    if counts[GOLEMS] < 1:
        failures.append("the town has no iron golem")
    for label, (passed, _) in zip(yard, answers[len(COUNTED):]):
        lines.append(f"  yard, {label}: {'yes' if passed else 'NO'}")
        if not passed:
            failures.append(f"yard: {label} is missing")
    return lines, failures


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    log = COLOUR_CODES.sub("", Path(sys.argv[1]).read_text(encoding="utf-8", errors="replace"))
    trades = trade_names()
    lines, failures = judge(log, trades, yard_labels())
    print("\n".join(lines))
    for line in log.splitlines():
        if TROUBLE.search(line):
            print("  log: " + line.strip()[:200])
            failures.append("a command went wrong")
    if failures:
        print("FAILED: " + "; ".join(failures))
        sys.exit(1)
    print(f"PASSED: {len(trades)} professions, each with its building and its villager")


if __name__ == "__main__":
    main()
