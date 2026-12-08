"""Says whether a headless run of a spike came out as expected. Exits 0 if it did and 1 if not.

How to call it, and the forms of the two files: USAGE below, which is also what it prints when an argument is missing.

The run record. With --stamp=<the build's stamp> as any one of the arguments, before the two files, between them or
after them, the run is also added to the local run record (run_record.py), which deploy_gate.py reads to enforce
decision record 3 and its amendment. The stamp is what the Paper spike's headlessChecks task hands over: the full
commit the plugin was built from, in lower-case hex and nothing else, with "-dirty" when the worktree had
uncommitted changes, the value the plugin's version is made from. A stamp given more than once is not chosen
between: the run is not recorded. The record takes the commit and the
clean state from the stamp, never from the worktree as it is when the run is judged. Without a stamp, as when a
results file is judged by hand, nothing is recorded. Writing the record never changes the verdict or the output: when
it cannot be written, one line on the error output says the run was not recorded, and the verdict stands.
"""

import sys
from pathlib import Path

import run_record

# Printed when an argument is missing, byte for byte as before the run record was added.
USAGE = """Says whether a headless run of a spike came out as expected. Exits 0 if it did and 1 if not.

    python check_results.py <spike-results.tsv> <expected-results.tsv> [<id that must have run> ...]

The results file is what a spike's runner writes: a header line, then id, PASS or FAIL, claim, detail, separated
by tabs. The expected file lists only what is not a plain pass:

    total   <how many checks a run has>
    <id>    FAIL      <why>    a known gap: it must fail, and a pass is reported so the list gets updated
    <id>    EITHER    <why>    known to fail now and then: both results are accepted
    <id>    OPTIONAL  <why>    only runs when asked for: not counted in the total, and must pass when it runs

Every check that is not listed must pass. A result of ERROR means the check itself threw: that is never
accepted, not even for a known gap. An id that appears twice in the results is not accepted either, nor a
results file whose first line is not the header. An id given on the command line has to be in the results:
that is how a run that was asked for an optional check is held to it. Lines that start with # are comments.
"""
STAMP_OPTION = "--stamp="

PASS, FAIL, EITHER, OPTIONAL, ERROR = "PASS", "FAIL", "EITHER", "OPTIONAL", "ERROR"
HEADER_STARTS = "id\tresult"


def has_header(text):
    """True if the first line is the runner's header. Without this a first row of results would be skipped as one."""
    return text.startswith(HEADER_STARTS)


def result_rows(text):
    """Each row of a runner's results file as (check id, result), in the file's order."""
    rows = []
    for line in text.splitlines()[1:]:
        cells = line.split("\t")
        if len(cells) >= 2 and cells[0]:
            rows.append((cells[0], cells[1]))
    return rows


def read_results(text):
    """Check id to its result, from a runner's results file. See repeated_ids for an id that is there twice."""
    return dict(result_rows(text))


def repeated_ids(text):
    """The check ids that appear more than once in a results file. The later row would hide the earlier one."""
    seen, repeated = set(), []
    for check, _ in result_rows(text):
        if check in seen and check not in repeated:
            repeated.append(check)
        seen.add(check)
    return repeated


def read_expected(text):
    """The expected total (None if not given) and check id to FAIL or EITHER."""
    total, expected = None, {}
    for line in text.splitlines():
        cells = line.split("\t")
        if not line.strip() or line.startswith("#"):
            continue
        if cells[0] == "total":
            total = int(cells[1])
        elif len(cells) >= 2 and cells[1] in (FAIL, EITHER, OPTIONAL):
            expected[cells[0]] = cells[1]
        else:
            raise ValueError(f"cannot read this line of the expected results: {line!r}")
    return total, expected


def problems(results, total, expected, repeated=(), required=()):
    """Everything about a run that is not as expected, one line each. Empty when the run is as expected."""
    found = [f"{check}: is in the results more than once" for check in repeated]
    found += [f"{check}: was asked for and did not run" for check in required if check not in results]
    if not results:
        return ["the run wrote no results"]
    counted = [check for check in results if expected.get(check) != OPTIONAL]
    if total is not None and len(counted) != total:
        found.append(f"{len(counted)} checks ran, {total} expected")
    for check, result in sorted(results.items()):
        wanted = expected.get(check, PASS)
        if result == ERROR:
            found.append(f"{check}: the check itself threw; see its detail in the results")
        elif result not in (PASS, FAIL):
            found.append(f"{check}: result {result!r} is neither PASS nor FAIL")
        elif wanted in (PASS, OPTIONAL) and result == FAIL:
            found.append(f"{check}: failed")
        elif wanted == FAIL and result == PASS:
            found.append(f"{check}: passed, but is listed as a known gap; take it off the list")
    for check in sorted(set(expected) - set(results)):
        if expected[check] != OPTIONAL:
            found.append(f"{check}: listed in the expected results but did not run")
    return found


def record_the_run(spike_folder, stamps, summary, verdict):
    """Adds the run to the local run record when the build's stamp was given once. A failure to do so is reported in
    one line and changes nothing else."""
    if not stamps:
        return
    if len(stamps) > 1:
        print("this run was not recorded in the local run record (the build's stamp was given more than once)",
              file=sys.stderr)
        return
    [stamp] = stamps
    try:
        run_record.append(lambda args: run_record.run_git(args, spike_folder), stamp, summary, verdict)
    except Exception as error:  # The verdict must stand whatever happens here.
        reason = str(error) if isinstance(error, (run_record.GitFailed, run_record.NotAStamp)) \
            else type(error).__name__
        print(f"this run was not recorded in the local run record ({reason})", file=sys.stderr)


def split_arguments(args):
    """(the arguments without the stamp option, every stamp given), wherever the stamp option stands."""
    stamps = [arg[len(STAMP_OPTION):] for arg in args if arg.startswith(STAMP_OPTION)]
    return [arg for arg in args if not arg.startswith(STAMP_OPTION)], stamps


def main():
    args, stamps = split_arguments(sys.argv[1:])
    if len(args) < 2:
        sys.exit(USAGE)
    results_path, expected_path, required = Path(args[0]), Path(args[1]), args[2:]
    if not results_path.exists():
        print(f"FAILED: {results_path} was not written, so the run did not finish")
        sys.exit(1)
    results_text = results_path.read_text(encoding="utf-8", errors="replace")
    if not has_header(results_text):
        print(f"FAILED: {results_path} does not start with its header line, so its first row cannot be trusted")
        sys.exit(1)
    results = read_results(results_text)
    total, expected = read_expected(expected_path.read_text(encoding="utf-8"))
    found = problems(results, total, expected, repeated_ids(results_text), required)
    passed = sum(1 for result in results.values() if result == PASS)
    summary = (f"{len(results)} checks: {passed} passed, {len(results) - passed} failed; "
               f"{sum(1 for kind in expected.values() if kind == FAIL)} known gaps, "
               f"{sum(1 for kind in expected.values() if kind == EITHER)} accepted either way")
    print(summary)
    if found:
        print("FAILED:\n  " + "\n  ".join(found))
    else:
        print("AS EXPECTED")
    sys.stdout.flush()
    record_the_run(expected_path.resolve().parent, stamps, summary,
                   run_record.FAILED if found else run_record.AS_EXPECTED)
    sys.exit(1 if found else 0)


if __name__ == "__main__":
    main()
