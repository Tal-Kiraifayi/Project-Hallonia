"""Writes the evaluation set as a page a person reads: docs/epic-0-evaluation-set.md, from ai/evaluation/set.json.

The JSON file is the one source: the stand-in endpoint and the scoring script read it, and this script renders
it for the owner, who reads and accepts the set. A test checks that the committed page is this script's output.

    python render_set.py            writes the page
    python render_set.py --check    exits 1 if the committed page differs
"""

import argparse
import json
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
SET_FILE = HERE / "set.json"
PAGE = HERE.parent.parent / "docs" / "epic-0-evaluation-set.md"

INTRO = """# Epic 0: the evaluation set

Status: **Confirmed**: accepted by the owner on 2026-12-06 by the owner's date (2026-12-07 UTC), the [Epic 0 design](epic-0-proof-of-direction.md)'s decision 27 (story S0.2.6, criterion 1).

Twenty requests an owner might type with `/companion ask`, each with the order a person would expect the companion's AI to send back, and why. The order words are the five of open point b: `follow`, `hold`, `gather`, `resume` and `NO_CHANGE`. How each answer is scored is the [loop contract](epic-0-loop-contract.md), section 9: right (1), partly right (0.5: the right word with a wrong argument) or wrong (0).

This page is written from [`ai/evaluation/set.json`](../ai/evaluation/set.json), which also holds the snapshot each request is sent with. Change the JSON file, then run `python ai/evaluation/render_set.py`.

| # | The owner types | Expected order | Why |
|---|---|---|---|
"""

OUTRO = """
## What the set covers

| Order word | Requests |
|---|---|
{coverage}

Requests that ask for something outside the list: {outside}. Each expects the nearest listed order, or `NO_CHANGE` where none is near, as its row says.
"""

OUTSIDE_THE_LIST = ("R03", "R06", "R17", "R18")


def expected_order(expected):
    word = expected["word"]
    if word != "gather":
        return "`" + word + "`"
    low, high = expected["count_min"], expected["count_max"]
    count = str(low) if low == high else "%d to %d" % (low, high)
    return "`gather` `%s`, count %s" % (expected["kind"], count)


def render(data):
    cases = data["cases"]
    rows = ["| %s | %s | %s | %s |" % (case["id"], case["words"], expected_order(case["expected"]), case["why"]) for case in cases]
    words = ["follow", "hold", "gather", "resume", "NO_CHANGE"]
    coverage = "\n".join(
        "| `%s` | %s |" % (word, ", ".join(case["id"] for case in cases if case["expected"]["word"] == word))
        for word in words)
    return INTRO + "\n".join(rows) + "\n" + OUTRO.format(coverage=coverage, outside=", ".join(OUTSIDE_THE_LIST))


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--check", action="store_true", help="exit 1 if the committed page differs")
    options = parser.parse_args()
    page = render(json.loads(SET_FILE.read_text(encoding="utf-8")))
    if options.check:
        if PAGE.read_text(encoding="utf-8") != page:
            print("docs/epic-0-evaluation-set.md is not the render of set.json: run render_set.py", file=sys.stderr)
            return 1
        return 0
    PAGE.write_text(page, encoding="utf-8", newline="\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
