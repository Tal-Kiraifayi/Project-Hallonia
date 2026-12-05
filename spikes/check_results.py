"""Says whether a headless run of a spike came out as expected. Exits 0 if it did and 1 if not.

    python check_results.py <spike-results.tsv> <expected-results.tsv>

The results file is what a spike's runner writes: a header line, then id, PASS or FAIL, claim, detail, separated
by tabs. The expected file lists only what is not a plain pass:

    total   <how many checks a run has>
    <id>    FAIL    <why>    a known gap: it must fail, and a pass is reported so the list gets updated
    <id>    EITHER  <why>    known to fail now and then: both results are accepted

Every check that is not listed must pass. Lines that start with # are comments.
"""

import sys
from pathlib import Path

PASS, FAIL, EITHER = "PASS", "FAIL", "EITHER"


def read_results(text):
    """Check id to PASS or FAIL, from a runner's results file."""
    results = {}
    for line in text.splitlines()[1:]:
        cells = line.split("\t")
        if len(cells) >= 2 and cells[0]:
            results[cells[0]] = cells[1]
    return results


def read_expected(text):
    """The expected total (None if not given) and check id to FAIL or EITHER."""
    total, expected = None, {}
    for line in text.splitlines():
        cells = line.split("\t")
        if not line.strip() or line.startswith("#"):
            continue
        if cells[0] == "total":
            total = int(cells[1])
        elif len(cells) >= 2 and cells[1] in (FAIL, EITHER):
            expected[cells[0]] = cells[1]
        else:
            raise ValueError(f"cannot read this line of the expected results: {line!r}")
    return total, expected


def problems(results, total, expected):
    """Everything about a run that is not as expected, one line each. Empty when the run is as expected."""
    found = []
    if not results:
        return ["the run wrote no results"]
    if total is not None and len(results) != total:
        found.append(f"{len(results)} checks ran, {total} expected")
    for check, result in sorted(results.items()):
        wanted = expected.get(check, PASS)
        if result not in (PASS, FAIL):
            found.append(f"{check}: result {result!r} is neither PASS nor FAIL")
        elif wanted == PASS and result == FAIL:
            found.append(f"{check}: failed")
        elif wanted == FAIL and result == PASS:
            found.append(f"{check}: passed, but is listed as a known gap; take it off the list")
    for check in sorted(set(expected) - set(results)):
        found.append(f"{check}: listed in the expected results but did not run")
    return found


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    results_path, expected_path = Path(sys.argv[1]), Path(sys.argv[2])
    if not results_path.exists():
        print(f"FAILED: {results_path} was not written, so the run did not finish")
        sys.exit(1)
    results = read_results(results_path.read_text(encoding="utf-8", errors="replace"))
    total, expected = read_expected(expected_path.read_text(encoding="utf-8"))
    found = problems(results, total, expected)
    passed = sum(1 for result in results.values() if result == PASS)
    print(f"{len(results)} checks: {passed} passed, {len(results) - passed} failed; "
          f"{sum(1 for kind in expected.values() if kind == FAIL)} known gaps, "
          f"{sum(1 for kind in expected.values() if kind == EITHER)} accepted either way")
    if found:
        print("FAILED:\n  " + "\n  ".join(found))
        sys.exit(1)
    print("AS EXPECTED")


if __name__ == "__main__":
    main()
