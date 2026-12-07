"""Runs the evaluation set on one model, a given number of times, through the AI app's command line (story S0.2.6).

    python run_set.py --model <exact model id> --runs 3 --out <folder> [--plugin-dir <folder>] [--dry-run]

For each run n, one after the other:
1. It starts standin_endpoint.py with the set beside this file, --record <out>/<model>-run<n>.jsonl, --model <id>,
   --run-label <model>-run<n> and --port, and waits until it listens (at most 10 seconds).
2. It starts the Claude Code command line once, headless, in a fresh empty folder <out>/<model>-run<n>-workdir, with
   -p and the start text, --plugin-dir, --model <id>, --settings holding the allow rule for this run only, and
   --output-format stream-json --verbose. The app's output is saved beside the record, as
   <out>/<model>-run<n>.stream.jsonl.
3. It waits for the stand-in to end, and for the app to exit, then starts the next run.
It writes no user setting and installs nothing.

The port is the package's default, 25580, and nothing else: the app calls the port in the package's own `port`
setting, which the runner does not change (it writes no user setting), so a stand-in on another port would go unheard
and the app's calls would reach whatever holds 25580. Run the set only while nothing else holds 25580: with the test
server stopped, or its endpoint off (`ai-loop.enabled: false`, from story S0.2.1 on). --dry-run prints the command lines it would run, and starts and
writes nothing. Score the records afterwards with score.py.

The package: --plugin-dir defaults to ai/claude-code in this repository. The package is built on another branch, so it
must be present there (or named with --plugin-dir) with its sub-agent companion-minion before a real run.

How a run is given its tier (Claude Code documentation, read 2026-12-07; https://code.claude.com/docs/en/sub-agents.md
and https://code.claude.com/docs/en/env-vars.md):
- The app's --model flag sets the main conversation's model. The sub-agent runs on it only if nothing earlier in the
  sub-agent model order sets one. Sub-agents page, "Choose a model": "When more than one source sets a model, Claude
  Code uses the first in this order: 1. The per-invocation `model` parameter, which Claude can pass when it starts
  the subagent. ... 2. The `model` field in the subagent's definition, including `inherit` 3. The
  `CLAUDE_CODE_SUBAGENT_MODEL` environment variable 4. The main conversation's model". The package's sub-agent file
  pins `model: claude-haiku-5-5`, so --model alone does not move the sub-agent off it.
- The documented override: sub-agents page, "Run every subagent on one model": "set `CLAUDE_CODE_SUBAGENT_MODEL` to
  that model and `CLAUDE_CODE_SUBAGENT_MODEL_FORCE` to `1`. Requires Claude Code v2.1.257 or later." and "While
  `CLAUDE_CODE_SUBAGENT_MODEL_FORCE` is on, Claude Code ignores the `model` field in subagent definitions, and Claude
  can't pass a model when it starts a subagent." Environment variables page, `CLAUDE_CODE_SUBAGENT_MODEL`: "Accepts an
  alias such as `haiku` or a full model name. Two sources take precedence over it: a model Claude passes when it
  spawns the agent, and a `model` field in the agent's definition ... To change that, set
  `CLAUDE_CODE_SUBAGENT_MODEL_FORCE`."
  So the runner sets both, with the exact model id, in the app process's environment only, never in a settings file.
- Hypothesis (untested): that the force reaches a sub-agent loaded with --plugin-dir; the pages say "every subagent"
  but show no plugin one. The first real run checks it: the model names the AI reported in its orders (score.py's
  last column) show which model answered.

The two waits after a run are the project's own limits, not the app's: the stand-in is given 60 seconds to end after
the app exits (else it is stopped, and its record has no end line), and the app 120 seconds to exit after the
stand-in ends (else it is stopped).
"""

import argparse
import json
import os
import shlex
import shutil
import socket
import subprocess
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPOSITORY = HERE.parents[1]
STANDIN = HERE / "standin_endpoint.py"
SET = HERE / "set.json"
DEFAULT_PLUGIN_DIR = REPOSITORY / "ai" / "claude-code"
DEFAULT_PORT = 25580  # the loop contract's section 7, and the package's default `port` setting

PROMPT = ("Start the hallonia companion loop: run the hallonia:companion-minion sub-agent in the foreground and wait "
          "until it ends.")
# The allow rule of the contract's section 7, given for this run only (--settings), so no user setting changes.
ALLOW_RULE_SETTINGS = json.dumps({"permissions": {"allow": ["mcp__plugin_hallonia_hallonia__*"]}})
SUBAGENT_MODEL, SUBAGENT_MODEL_FORCE = "CLAUDE_CODE_SUBAGENT_MODEL", "CLAUDE_CODE_SUBAGENT_MODEL_FORCE"

LISTEN_SECONDS = 10           # the project's own: how long a stand-in may take to start listening
STANDIN_GRACE_SECONDS = 60    # the project's own: after the app exits
APP_GRACE_SECONDS = 120       # the project's own: after the stand-in ends
NOT_IN_A_FILE_NAME = set('/\\:*?"<>|')


class RunError(RuntimeError):
    """A run that could not be started or finished. The message is one line."""


# --- What would run -------------------------------------------------------------------------------------------

def plan_runs(model, runs, out, port, plugin_dir):
    """Each run's label, files and the two command lines, with nothing started or written."""
    out, plugin_dir = Path(os.path.abspath(out)), Path(os.path.abspath(plugin_dir))
    plan = []
    for number in range(1, runs + 1):
        label = "%s-run%d" % (model, number)
        record = out / (label + ".jsonl")
        plan.append({
            "number": number, "label": label, "model": model, "record": record, "output": out / (label + ".stream.jsonl"),
            "workdir": out / (label + "-workdir"),
            "standin": [sys.executable, str(STANDIN), "--set", str(SET), "--record", str(record), "--port", str(port),
                        "--model", model, "--run-label", label],
            "app": ["claude", "-p", PROMPT, "--plugin-dir", str(plugin_dir), "--model", model,
                    "--settings", ALLOW_RULE_SETTINGS, "--output-format", "stream-json", "--verbose"],
        })
    return plan


def app_environment(model, base):
    """The app's environment: the runner's own, plus the two variables that put the sub-agent on this model."""
    return dict(base, **{SUBAGENT_MODEL: model, SUBAGENT_MODEL_FORCE: "1"})


def port_problem(port):
    """Why the port cannot be used, or None. The app always calls the package's port, so only that one will do."""
    if port != DEFAULT_PORT:
        return ("--port must be %d, the package's default: the app calls the package's own port setting, which this "
                "runner does not change, so on port %d the stand-in would go unheard and the app would call whatever "
                "holds %d" % (DEFAULT_PORT, port, DEFAULT_PORT))
    return None


def first_problem(model, plan):
    """Why the runs cannot start as asked, or None. Checked before anything starts, in a dry run too."""
    if not model or any(character in NOT_IN_A_FILE_NAME or character.isspace() for character in model):
        return "the model id %s cannot name a record file" % model
    for run in plan:
        for path in (run["record"], run["output"]):
            if path.exists():
                return "%s already exists; give an --out folder that holds no earlier run of this model" % path
        if run["workdir"].exists() and any(run["workdir"].iterdir()):
            return "%s is not empty; each run's app starts in a fresh empty folder" % run["workdir"]
    return None


def describe(run, runs):
    environment = shlex.join(["%s=%s" % (SUBAGENT_MODEL, run["model"]), SUBAGENT_MODEL_FORCE + "=1"])
    return "\n".join([
        "run %d of %d (%s)" % (run["number"], runs, run["label"]),
        "  stand-in: " + shlex.join(run["standin"]),
        "  app: %s %s" % (environment, shlex.join(run["app"])),
        "  app folder: %s" % run["workdir"],
        "  app output: %s" % run["output"],
    ])


# --- Running ----------------------------------------------------------------------------------------------------

def perform(run, port, claude):
    """One run: the stand-in, then the app, then both waited for. Returns one line on how it ended."""
    run["workdir"].mkdir(parents=True, exist_ok=True)
    if something_listens(port):
        raise RunError("port %d is already in use; give another --port" % port)
    standin = subprocess.Popen(run["standin"])
    app = None
    try:
        wait_until_listening(port, standin)
        with open(run["output"], "wb") as output:
            app = subprocess.Popen([claude] + run["app"][1:], cwd=run["workdir"], env=app_environment(run["model"], os.environ),
                                   stdin=subprocess.DEVNULL, stdout=output)
            notes = wait_for_both(standin, app)
        return "%s: stand-in exit %s, app exit %s%s" % (run["label"], standin.returncode, app.returncode,
                                                        "".join("; " + note for note in notes))
    finally:
        for process in (app, standin):
            if process is not None and process.poll() is None:
                process.terminate()
                process.wait()


def something_listens(port):
    try:
        with socket.create_connection(("127.0.0.1", port), timeout=1):
            return True
    except OSError:
        return False


def wait_until_listening(port, standin):
    deadline = time.monotonic() + LISTEN_SECONDS
    while time.monotonic() < deadline:
        if standin.poll() is not None:
            raise RunError("the stand-in ended with status %s before it listened" % standin.returncode)
        if something_listens(port):
            return
        time.sleep(0.2)
    raise RunError("the stand-in did not listen on port %d within %d seconds" % (port, LISTEN_SECONDS))


def wait_for_both(standin, app):
    """Wait for the stand-in to end (the set done or stopped), then for the app to exit; stop either if it hangs."""
    notes = []
    while standin.poll() is None and app.poll() is None:
        time.sleep(0.5)
    if standin.poll() is None and not ended_within(standin, STANDIN_GRACE_SECONDS):
        notes.append("the stand-in did not end within %d s after the app exited; stopped, record left open"
                     % STANDIN_GRACE_SECONDS)
    if not ended_within(app, APP_GRACE_SECONDS):
        notes.append("the app did not exit within %d s after the stand-in ended; stopped" % APP_GRACE_SECONDS)
    return notes


def ended_within(process, seconds):
    try:
        process.wait(seconds)
        return True
    except subprocess.TimeoutExpired:
        process.terminate()
        process.wait()
        return False


# --- The command line -------------------------------------------------------------------------------------------

def parse_arguments(argv):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--model", required=True, help="the exact model id, for the app and the record")
    parser.add_argument("--runs", type=int, default=3)
    parser.add_argument("--out", required=True, help="the folder for the records, the app output and the app folders")
    parser.add_argument("--port", type=int, default=DEFAULT_PORT, help="must be %d, the package's default" % DEFAULT_PORT)
    parser.add_argument("--plugin-dir", default=str(DEFAULT_PLUGIN_DIR), help="the Claude Code package (ai/claude-code)")
    parser.add_argument("--dry-run", action="store_true", help="print the command lines; start and write nothing")
    options = parser.parse_args(argv)
    if options.runs < 1:
        parser.error("--runs must be 1 or more")
    return options


def main(argv=None):
    options = parse_arguments(argv)
    plan = plan_runs(options.model, options.runs, options.out, options.port, options.plugin_dir)
    problem = port_problem(options.port) or first_problem(options.model, plan)
    if problem:
        print("run_set: %s" % problem, file=sys.stderr)
        return 2
    if options.dry_run:
        print("\n".join(describe(run, options.runs) for run in plan))
        return 0
    claude = shutil.which("claude")
    if claude is None:
        print("run_set: the Claude Code command line, claude, is not on PATH", file=sys.stderr)
        return 2
    if not Path(options.plugin_dir, "agents", "companion-minion.md").is_file():
        print("run_set: the package is not at %s (no agents/companion-minion.md)" % options.plugin_dir, file=sys.stderr)
        return 2
    for run in plan:
        try:
            print("run_set: " + perform(run, options.port, claude), file=sys.stderr, flush=True)
        except RunError as error:
            print("run_set: %s: %s" % (run["label"], error), file=sys.stderr)
            return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
