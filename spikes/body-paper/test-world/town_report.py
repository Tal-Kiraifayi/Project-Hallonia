"""Reads the log of make-test-world.sh and says whether the town came out as the standard asks.

    python town_report.py <build log>

Passes when the town was generated, every profession has its building, its job block on its own lot and a
villager of that profession, the town has a bell, a bed, an iron golem and at least one villager for each
profession, and the console answered every test about the yard with "passed". Exits 1 otherwise.

The console's "Test passed" carries no name, so make-test-world.sh stores each test's result under a name of
its own and reads it back, and this report reads those lines: "villagers has 37 [hallonia_ask]",
"yard_furnace_5_-4 has 1 [hallonia_ask]". A yard test's name holds its block and its place, so a result is
never read for a table that has changed since the log was written. A test with no such line, or with more
than one, fails the report.
"""

import re
import subprocess
import sys
from pathlib import Path

# A job block counts as on its lot within this many blocks of the lot's entrance.
LOT_REACH = 14
VILLAGERS = "villagers"
GOLEMS = "iron_golems"
# The two tests that count entities, by the names make-test-world.sh stores their results under.
COUNTED = [VILLAGERS, GOLEMS]
# The console colours parts of its answers.
COLOUR_CODES = re.compile(r"\x1b\[[0-9;]*m")
# Lines that mean a command went wrong. The server's own start-up warnings are not among them.
TROUBLE = re.compile(r"System chat: .*(not loaded|Failed|Unknown or incomplete|Incorrect argument|Could not find|Invalid)")
# A stored result read back: the name it was stored under, and the number. A yard test stores 1 or 0.
STORED = re.compile(r"(\S+) has (-?\d+) \[hallonia_ask\]")


def tables(option):
    """What town_datapack.py prints for --trades or --yard: the tables the town was built from."""
    return subprocess.run([sys.executable, str(Path(__file__).with_name("town_datapack.py")), option],
                          capture_output=True, text=True, check=True).stdout.splitlines()


def trade_names():
    return [line.split()[0] for line in tables("--trades")]


def yard_tests():
    """Each yard test as (what it tests, the name its result is stored under)."""
    return [tuple(line.split("|")[1:3]) for line in tables("--yard")]


def nearest(log, kind):
    """Where the console found the nearest job block or bell of this kind, with how far it was each time."""
    found = re.findall(rf"The nearest minecraft:{kind} is at \[(-?\d+), ~, (-?\d+)\] \((\d+) blocks away\)", log)
    return [((int(x), int(z)), int(away)) for x, z, away in found]


def results_by_name(log):
    """Test name to every number the console read back for it. One number each when all went well."""
    stored = {}
    for name, number in STORED.findall(log):
        stored.setdefault(name, []).append(int(number))
    return stored


def one_result(stored, name, failures):
    """The single result stored for this test, or None with the reason added to failures."""
    numbers = stored.get(name, [])
    if len(numbers) == 1:
        return numbers[0]
    failures.append(f"the console gave {len(numbers)} results for the test \"{name}\", not 1")
    return None


def judge(log, trades, yard):
    """The report's lines and what is wrong with the town, from a build log without its colour codes."""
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

    stored = results_by_name(log)
    counts = {}
    for name in COUNTED:
        label = name.replace("_", " ")
        count = one_result(stored, name, failures)
        if count is None:
            lines.append(f"  {label}: not answered")
        else:
            counts[name] = count
            lines.append(f"  {label}: {count}")
    if VILLAGERS in counts and counts[VILLAGERS] < len(trades):
        failures.append(f"{counts[VILLAGERS]} villagers, fewer than the {len(trades)} professions")
    if GOLEMS in counts and counts[GOLEMS] < 1:
        failures.append("the town has no iron golem")
    for label, name in yard:
        there = one_result(stored, name, failures)
        if there is None:
            lines.append(f"  yard, {label}: not answered")
            continue
        lines.append(f"  yard, {label}: {'yes' if there == 1 else 'NO'}")
        if there != 1:
            failures.append(f"yard: {label} is missing")
    return lines, failures


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    log = COLOUR_CODES.sub("", Path(sys.argv[1]).read_text(encoding="utf-8", errors="replace"))
    trades = trade_names()
    lines, failures = judge(log, trades, yard_tests())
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
