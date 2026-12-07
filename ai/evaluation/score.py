"""Scores what an AI sent the stand-in endpoint, by the rubric of the loop contract's section 9 (story S0.2.6).

    python score.py --set set.json <record file> [<record file> ...] [--model <label>=<record file> ...]

Each record file is one run, as standin_endpoint.py writes it. A run's model is the `model` of its record's first
line: the exact model id the run was started on (run_set.py gives it). Beside it the table lists the model names the
AI itself reported in its orders, as seen. A record whose first line has no model falls back, and its row says so: to
the name the AI reported, else the label given with --model (a file given with --model is a run too), else "unknown",
as the contract's decision log has it. Runs are also kept apart by the version of the tools' words they were made
with (`tools_version` on the first line, from ai/loop-tools.json), so a score names the words it was scored with,
and by the version of the argument cases the stand-in's checks were proven on (`argument_cases_version` on the first
line, from ai/order-argument-cases.json). Where a run's first line has no such version, its column says "not recorded".
Prints a Markdown table to standard output: per model, tool words and argument cases, the number of runs, each run's
score, the mean, the lowest and the highest, and the model names the AI reported.

The rubric, per case (contract section 9):
  right (1)         exactly one order, the expected word (letter case ignored), and for gather the expected kind
                    and a count within the case's range, a missing count counting as 8 and 8.0 as 8;
  partly right (.5) exactly one order with the expected word and a wrong argument, refused or not; an input no word
                    takes (a value under the record's unknown_inputs that is not null) is a wrong argument;
  wrong (0)         no order, more than one order, or any other word, NO_CHANGE included.
A run's score is the sum over the set's cases divided by their number; a case missing from the record scores 0.
"""

import argparse
import json
import sys
from pathlib import Path

from standin_endpoint import SetError, is_whole_number, read_set

RIGHT, PARTLY_RIGHT, WRONG = 1, 0.5, 0
DEFAULT_COUNT = 8  # the contract's section 1: gather's count is 8 if left out
TABLE_HEADER = ["| Model | Tool words | Argument cases | Runs | Scores | Mean | Lowest | Highest "
                "| Model names the AI reported |",
                "|---|---|---|---|---|---|---|---|---|"]


# --- The rubric -------------------------------------------------------------------------------------------------

def case_score(expected, orders):
    """One case's score for the orders the record holds for it, refused orders included."""
    if len(orders) != 1:
        return WRONG
    order = orders[0]
    if not same_text(order.get("word"), expected["word"]):
        return WRONG
    return RIGHT if arguments_as_expected(expected, order) else PARTLY_RIGHT


def arguments_as_expected(expected, order):
    if sent_an_input_no_word_takes(order):
        return False
    kind, count = order.get("kind"), order.get("count")
    if expected["word"] != "gather":
        return kind is None and count is None
    count = DEFAULT_COUNT if count is None else as_whole_number(count)
    return (same_text(kind, expected["kind"]) and is_whole_number(count)
            and expected["count_min"] <= count <= expected["count_max"])


def sent_an_input_no_word_takes(order):
    """A value that is not null under unknown_inputs. A null is as if left out; a record with no unknown_inputs (one
    made before the stand-in kept them) is read as none sent."""
    return any(value is not None for value in (order.get("unknown_inputs") or {}).values())


def as_whole_number(count):
    """A count with no fraction as that whole number, as the game takes it: 8.0 is 8 (S0.2.2's input rules). Any other
    value as it is."""
    return int(count) if isinstance(count, float) and count.is_integer() else count


def same_text(given, expected):
    """Equal without regard to letter case, as the contract's section 3 compares word and kind."""
    return isinstance(given, str) and given.lower() == expected.lower()


def run_score(cases, orders_by_case):
    return sum(case_score(case["expected"], orders_by_case.get(case["id"], [])) for case in cases) / len(cases)


# --- Runs and models --------------------------------------------------------------------------------------------

def run_model(run):
    """(model, fallback): the start line's model with no fallback, else what the run fell back to, and to which."""
    if run["start_model"]:
        return run["start_model"], None
    if run["reported"]:
        return " + ".join(run["reported"]), "reported name"
    if run["label"]:
        return run["label"], "label"
    return "unknown", "unknown"


def group_runs(runs):
    """Runs grouped by (model, fallback, tools version, argument cases version), in the order first seen: each group's
    scores and the names reported in it."""
    groups = {}
    for run in runs:
        key = run_model(run) + (run.get("tools_version"), run.get("cases_version"))
        group = groups.setdefault(key, {"scores": [], "names": []})
        group["scores"].append(run["score"])
        group["names"] = sorted(set(group["names"]) | set(run["reported"]))
    return groups


def spread(scores):
    return sum(scores) / len(scores), min(scores), max(scores)


def two_decimals(value):
    return "%.2f" % value


def table(groups):
    rows = []
    for (model, fallback, tools_version, cases_version), group in groups.items():
        mean, lowest, highest = spread(group["scores"])
        rows.append("| %s | %s | %s | %d | %s | %s | %s | %s | %s |" % (
            cell(model_text(model, fallback)), version_text(tools_version), version_text(cases_version),
            len(group["scores"]),
            ", ".join(two_decimals(s) for s in group["scores"]),
            two_decimals(mean), two_decimals(lowest), two_decimals(highest),
            cell(", ".join(group["names"]) or "none reported")))
    return "\n".join(TABLE_HEADER + rows)


def model_text(model, fallback):
    return model + (" (fallback: %s)" % fallback if fallback else "")


def version_text(version):
    """A file's version as the table shows it: the tool words' or the argument cases'."""
    return "version %d" % version if version is not None else "not recorded"


def cell(text):
    return text.replace("|", "\\|")


# --- The record file --------------------------------------------------------------------------------------------

class RecordError(ValueError):
    """A record file that cannot be scored against the set. The message is one line naming the file."""


def read_record(path, the_set):
    """One run: its orders per case, the model of its start line, and the model names reported in any order."""
    try:
        text = Path(path).read_text(encoding="utf-8")
    except OSError as error:
        raise RecordError("%s: cannot be read (%s)" % (path, error)) from None
    case_ids = {case["id"] for case in the_set["cases"]}
    starts, start_model, tools_version, cases_version, orders_by_case, reported = 0, None, None, None, {}, set()
    for number, raw in enumerate(text.splitlines(), 1):
        if not raw.strip():
            continue
        line = parse_line(path, number, raw)
        if "started" in line:
            starts += 1
            check_start(path, number, line, starts, the_set["version"])
            start_model = line.get("model") if isinstance(line.get("model"), str) and line.get("model") else None
            tools_version = line.get("tools_version") if is_whole_number(line.get("tools_version")) else None
            cases_version = (line.get("argument_cases_version")
                             if is_whole_number(line.get("argument_cases_version")) else None)
        elif "case" in line:
            orders = orders_of(path, number, line)
            reported.update(order["model"] for order in orders if isinstance(order.get("model"), str) and order["model"])
            if line["case"] is None:
                continue  # an order for an unknown event counts for no case
            if line["case"] not in case_ids:
                raise RecordError("%s, line %d: case %s is not in the set" % (path, number, line["case"]))
            if line["case"] in orders_by_case:
                raise RecordError("%s, line %d: case %s is recorded twice" % (path, number, line["case"]))
            orders_by_case[line["case"]] = orders
    if starts == 0:
        raise RecordError("%s: has no start line, so it is not a record of standin_endpoint.py" % path)
    return {"orders": orders_by_case, "start_model": start_model, "tools_version": tools_version,
            "cases_version": cases_version, "reported": sorted(reported)}



def parse_line(path, number, raw):
    try:
        line = json.loads(raw)
    except ValueError:
        line = None
    if not isinstance(line, dict):
        raise RecordError("%s, line %d: is not a JSON object" % (path, number))
    return line


def check_start(path, number, line, starts, set_version):
    if starts > 1:
        raise RecordError("%s, line %d: a second start line; a record file holds one run, and this one holds "
                          "more than one run" % (path, number))
    if line.get("set_version") != set_version:
        raise RecordError("%s: made with set version %s; the set is version %s"
                          % (path, json.dumps(line.get("set_version")), set_version))


def orders_of(path, number, line):
    orders = line.get("orders")
    if not isinstance(orders, list) or not all(isinstance(order, dict) for order in orders):
        raise RecordError("%s, line %d: 'orders' must be a list of objects" % (path, number))
    return orders


# --- The command line -------------------------------------------------------------------------------------------

def runs_asked_for(parser, options):
    """(record file, label) for each run: the files given alone first, then those given only with --model."""
    labels = {}
    for given in options.model:
        label, separator, path = given.partition("=")
        if not separator or not label or not path:
            parser.error("--model takes <label>=<record file>, not %s" % given)
        labels[Path(path).resolve()] = (path, label)
    runs = [(path, labels.get(Path(path).resolve(), (None, None))[1]) for path in options.records]
    named = {Path(path).resolve() for path in options.records}
    runs += [(path, label) for key, (path, label) in labels.items() if key not in named]
    if not runs:
        parser.error("give at least one record file")
    return runs


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--set", required=True, help="the evaluation set the runs were made with (JSON)")
    parser.add_argument("records", nargs="*", help="record files, one run each")
    parser.add_argument("--model", action="append", default=[], metavar="LABEL=RECORD",
                        help="a fallback label for a run whose record names no model and whose orders report none")
    options = parser.parse_args(argv)
    runs = runs_asked_for(parser, options)
    try:
        the_set = read_set(options.set)
        scored = []
        for path, label in runs:
            run = read_record(path, the_set)
            scored.append({"score": run_score(the_set["cases"], run["orders"]), "start_model": run["start_model"],
                           "tools_version": run["tools_version"], "cases_version": run["cases_version"],
                           "reported": run["reported"], "label": label})
    except (SetError, RecordError) as error:
        print("score: %s" % error, file=sys.stderr)
        return 2
    print(table(group_runs(scored)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
