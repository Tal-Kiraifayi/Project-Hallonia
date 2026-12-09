"""A stand-in for the game's tool endpoint, for the evaluation set (Epic 0, story S0.2.6). No game runs.

It serves the loop contract's four tools (docs/epic-0-loop-contract.md, section 1) over the MCP Streamable HTTP
transport as the contract's section 7 sets it out, hands the set's cases to an AI one by one as `request` events, and
records every order it receives, so that score.py can score them (section 9: "run by direct calls, not through the
loop"). Python 3 standard library only. It binds to 127.0.0.1 only, holds no secret and writes only the record.

    python standin_endpoint.py --set set.json --record runs/run-1.jsonl [--port 25580] [--wait-seconds 45]
                               [--session-seconds 0] [--run-label <text>] [--model <exact model id>]

--model names the model the run was started on; it goes into the record's first line, so score.py can group runs by
it (null without it). It changes nothing else: the endpoint cannot see which model answers.

The tools' names, descriptions and inputs are read from ai/loop-tools.json, the file the game's endpoint reads from
story S0.2.1 on, so the set is scored on the words the loop plays with. Its version goes into the record's first line as
`tools_version`.

An order's arguments are checked as the game checks them (contract section 3, with S0.2.2's input rules). The cases
both sides are tested against are ai/order-argument-cases.json; its version goes into the record's first line as
`argument_cases_version`, so a score names the checks it was made with. The record of an order keeps every input the AI
sent: the five the contract names, and any other under `unknown_inputs`.

The session ends when the AI waits again after the last case (--session-seconds 0), when that many seconds have
passed since the first wait call and every case is out (above 0), or when the AI calls stop. The endpoint then shuts
itself down and exits with status 0, so a recorded run can wrap it.
"""

import argparse
import json
import sys
import threading
import time
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit

# The contract's numbers and lists. Section 7: transport. Sections 1 and 3: the order. Section 2: the words' limit.
PROTOCOL_REVISION = "2025-11-25"
LONGEST_BODY_BYTES = 64 * 1024
LOOPBACK_ORIGIN_HOSTS = {"127.0.0.1", "localhost", "::1"}
HOST_NAMES = ("127.0.0.1", "localhost")
DEFAULT_PORT = 25580
DEFAULT_WAIT_SECONDS = 45
WORDS = ("follow", "hold", "gather", "resume", "NO_CHANGE")
KINDS = ("wood", "crops")
LOWEST_COUNT, HIGHEST_COUNT = 1, 256
# give_order's inputs (section 1). Every other input is an argument the word does not take.
KNOWN_INPUTS = ("event_id", "word", "kind", "count", "model")
NOT_ARGUMENTS = ("event_id", "word", "model")
GATHER_ARGUMENTS = ("kind", "count")
LONGEST_WORDS = 256
# The outcome of an order that passes every check (section 3); only these three raise the version (section 6).
OUTCOME_OF_WORD = {"follow": "done", "hold": "done", "gather": "started", "resume": "resumed", "no_change": "no_change"}
VERSION_RAISING_OUTCOMES = {"done", "started", "resumed"}

SERVER_INFO = {"name": "hallonia", "version": "standin-1"}
SESSION_ENDED = {"session_ended": True}

# The tools' words: one file, read by the game's endpoint too, so the set is scored on the words the loop plays with.
TOOLS_FILE = Path(__file__).resolve().parents[1] / "loop-tools.json"
# The give_order argument cases, which the game's checks and these are both tested against.
ARGUMENT_CASES_FILE = Path(__file__).resolve().parents[1] / "order-argument-cases.json"


class ToolsError(ValueError):
    """The tools file cannot be used. The message is one line and names the file."""


def read_argument_cases_version(path):
    """The argument cases' version, for the record's first line. Raises ToolsError if the file gives none."""
    try:
        data = json.loads(Path(path).read_text(encoding="utf-8"))
    except (OSError, ValueError) as error:
        raise ToolsError("%s: cannot be read as JSON (%s)" % (path, error)) from None
    version = data.get("version") if isinstance(data, dict) else None
    if not (is_whole_number(version) and version >= 1):
        raise ToolsError("%s: 'version' must be a whole number from 1" % path)
    return version


def read_tools(path):
    """The tools file's version and its tools, as the endpoint lists them. Raises ToolsError for any malformed file."""
    try:
        data = json.loads(Path(path).read_text(encoding="utf-8"))
    except OSError as error:
        raise ToolsError("%s: cannot be read (%s)" % (path, error)) from None
    except ValueError as error:
        raise ToolsError("%s: is not JSON (%s)" % (path, error)) from None
    if not isinstance(data, dict):
        raise ToolsError("%s: must be a JSON object with 'version' and 'tools'" % path)
    version, tools = data.get("version"), data.get("tools")
    if not (is_whole_number(version) and version >= 1):
        raise ToolsError("%s: 'version' must be a whole number from 1" % path)
    if not isinstance(tools, list) or not tools:
        raise ToolsError("%s: 'tools' must be a list that is not empty" % path)
    for tool in tools:
        if not (isinstance(tool, dict) and set(tool) == {"name", "description", "inputSchema"}):
            raise ToolsError("%s: each tool must be an object with name, description and inputSchema only" % path)
        if not (isinstance(tool["name"], str) and tool["name"]):
            raise ToolsError("%s: a tool's name must be text that is not empty" % path)
    names = [tool["name"] for tool in tools]
    if len(set(names)) != len(names):
        raise ToolsError("%s: a tool name is given twice" % path)
    return version, tools


# --- The set file -----------------------------------------------------------------------------------------------

class SetError(ValueError):
    """The set file cannot be used. The message is one line, naming the case where there is one."""


def read_set(path):
    """The set as {"version", "cases"}, checked case by case; a SetError names the first problem."""
    try:
        data = json.loads(Path(path).read_text(encoding="utf-8"))
    except (OSError, ValueError) as error:
        raise SetError("%s: cannot be read as JSON (%s)" % (path, error)) from None
    if not isinstance(data, dict) or not is_whole_number(data.get("version")):
        raise SetError("%s: the set must be an object with a whole-number 'version'" % path)
    cases = data.get("cases")
    if not isinstance(cases, list) or not cases:
        raise SetError("%s: 'cases' must be a list of at least one case" % path)
    seen = set()
    for number, case in enumerate(cases, 1):
        name = case.get("id") if isinstance(case, dict) and isinstance(case.get("id"), str) else "number %d" % number
        problem = case_problem(case) or ("the id is used by an earlier case" if name in seen else None)
        if problem:
            raise SetError("%s: case %s: %s" % (path, name, problem))
        seen.add(name)
    return {"version": data["version"], "cases": cases}


CASE_KEYS = (("id", str, "a string"), ("words", str, "a string"), ("expected", dict, "an object"),
             ("why", str, "a string"), ("snapshot", dict, "an object"))


def case_problem(case):
    if not isinstance(case, dict):
        return "a case must be an object"
    for key, kind, kind_name in CASE_KEYS:
        if key not in case:
            return "'%s' is missing" % key
        if not isinstance(case[key], kind):
            return "'%s' must be %s" % (key, kind_name)
    if not case["id"]:
        return "'id' is empty"
    if len(case["words"]) > LONGEST_WORDS:
        return "'words' is longer than the contract's %d characters" % LONGEST_WORDS
    return expected_problem(case["expected"])


def expected_problem(expected):
    word = expected.get("word")
    if word not in WORDS:
        return "expected.word %s is not one of %s" % (json.dumps(word), ", ".join(WORDS))
    extra = sorted(set(expected) - ({"word", "kind", "count_min", "count_max"} if word == "gather" else {"word"}))
    if extra:
        return "expected.%s is not a key %s takes" % (extra[0], word)
    if word != "gather":
        return None
    for key in ("kind", "count_min", "count_max"):
        if key not in expected:
            return "expected.%s is missing" % key
    if expected["kind"] not in KINDS:
        return "expected.kind %s is not one of %s" % (json.dumps(expected["kind"]), ", ".join(KINDS))
    for key in ("count_min", "count_max"):
        if not is_count(expected[key]):
            return "expected.%s must be a whole number from %d to %d" % (key, LOWEST_COUNT, HIGHEST_COUNT)
    if expected["count_min"] > expected["count_max"]:
        return "expected.count_min is above expected.count_max"
    return None


def is_whole_number(value):
    return isinstance(value, int) and not isinstance(value, bool)


TOOLS_VERSION, TOOLS = read_tools(TOOLS_FILE)
ARGUMENT_CASES_VERSION = read_argument_cases_version(ARGUMENT_CASES_FILE)


def is_count(value):
    return is_whole_number(value) and LOWEST_COUNT <= value <= HIGHEST_COUNT


def is_order_count(value):
    """An order's count: a whole number from 1 to 256. The tool's schema says integer, which in JSON Schema is any
    number with no fraction, so 8.0 is 8 and 8.5 is not (S0.2.2's input rules)."""
    whole = is_whole_number(value) or (isinstance(value, float) and value.is_integer())
    return whole and LOWEST_COUNT <= value <= HIGHEST_COUNT


# --- The record -------------------------------------------------------------------------------------------------

class Record:
    """The record file: JSON Lines, appended, each line written whole and flushed before the next."""

    def __init__(self, path):
        self.path = Path(path)
        self.path.parent.mkdir(parents=True, exist_ok=True)

    def write(self, line):
        with open(self.path, "a", encoding="utf-8") as file:
            file.write(json.dumps(line) + "\n")


def utc_now():
    """The time in UTC, ISO 8601 with milliseconds, as the contract's section 2 gives `made_at`."""
    return datetime.now(timezone.utc).isoformat(timespec="milliseconds").replace("+00:00", "Z")


# --- The session ------------------------------------------------------------------------------------------------

class Session:
    """One run of the set: hands out its cases, answers the four tools and writes the record. Safe across threads.

    A case is open from the wait call that hands it out to the next wait call, which closes it and records its orders.
    Every give_order call is recorded: under the open case when it names the open case's event, otherwise on a line
    of its own with "case": null, so that a stray call never counts as an order for a case.
    """

    def __init__(self, the_set, record, wait_seconds, session_seconds, run_label, on_end, model=None):
        self._cases = the_set["cases"]
        self._record = record
        self._wait_seconds = wait_seconds
        self._session_seconds = session_seconds
        self._run = run_label
        self._on_end = on_end
        self._lock = threading.Condition()
        self._handed_out = 0
        self._last_handed_out = None
        self._open_case = None
        self._open_orders = []
        self._answered = 0
        self._version = 0
        self._first_wait_at = None
        self._open_wait = None
        self.ended_why = None
        record.write({"run": run_label, "started": utc_now(), "set_version": the_set["version"],
                      "tools_version": TOOLS_VERSION, "argument_cases_version": ARGUMENT_CASES_VERSION, "model": model})

    # The four tools.

    def wait_for_event(self):
        with self._lock:
            if self.ended_why:
                return SESSION_ENDED
            self._replace_open_wait()
            if self._first_wait_at is None:
                self._first_wait_at = time.monotonic()
            self._close_open_case()
            if self._handed_out < len(self._cases):
                return {"event": self._hand_out_next_case()}
            if self._session_seconds == 0:
                self._end("set_done")
                return SESSION_ENDED
            return self._hold_until_timer_or_end()

    def give_order(self, arguments):
        with self._lock:
            outcome = self._check_order(arguments)
            if outcome in VERSION_RAISING_OUTCOMES:
                self._version += 1
            self._record_order(arguments, outcome)
            return {"outcome": outcome, "effects": [], "said_to_owner": [], "version": self._version}

    def get_status(self):
        with self._lock:
            return {"snapshot": (self._last_handed_out or self._cases[0])["snapshot"]}

    def stop(self):
        with self._lock:
            if not self.ended_why:
                self._end("stop")
            return {"stopped": True}

    # Queries for the command line and the tests.

    def has_open_wait(self):
        with self._lock:
            return self._open_wait is not None

    def summary(self):
        with self._lock:
            return {"answered": self._answered, "handed_out": self._handed_out, "cases": len(self._cases)}

    # The wait call's parts (contract section 6).

    def _replace_open_wait(self):
        """A wait call that is still open answers {"replaced": true} at once; the new one takes its place."""
        if self._open_wait is not None:
            self._open_wait = None
            self._lock.notify_all()

    def _hold_until_timer_or_end(self):
        this_wait = object()
        self._open_wait = this_wait
        timer_ends = time.monotonic() + self._wait_seconds
        session_ends = self._first_wait_at + self._session_seconds
        try:
            while True:
                if self.ended_why:
                    return SESSION_ENDED
                if self._open_wait is not this_wait:
                    return {"replaced": True}
                now = time.monotonic()
                if now >= session_ends:
                    self._end("session_seconds")
                    return SESSION_ENDED
                if now >= timer_ends:
                    return {"nothing_yet": True, "companion": "here"}
                self._lock.wait(min(timer_ends, session_ends) - now)
        finally:
            if self._open_wait is this_wait:
                self._open_wait = None

    def _hand_out_next_case(self):
        case = self._cases[self._handed_out]
        self._handed_out += 1
        self._last_handed_out = self._open_case = case
        self._open_orders = []
        return {"event_id": self._event_id(case), "kind": "request", "made_at": utc_now(), "version": self._version,
                "snapshot": case["snapshot"], "words": {"text": case["words"], "from": "owner", "cut": False}}

    def _event_id(self, case):
        return "%s-%s" % (self._run, case["id"])

    def _close_open_case(self):
        if self._open_case is None:
            return
        self._record.write({"run": self._run, "case": self._open_case["id"], "orders": self._open_orders})
        if self._open_orders:
            self._answered += 1
        self._open_case, self._open_orders = None, []

    def _end(self, why):
        self._close_open_case()
        for case in self._cases[self._handed_out:]:
            self._record.write({"run": self._run, "case": case["id"], "orders": [], "handed_out": False})
        self._record.write({"run": self._run, "ended": utc_now(), "why": why})
        self.ended_why = why
        self._lock.notify_all()
        self._on_end()

    # The order's checks (contract section 3), in the contract's order, as far as they apply with no game.

    def _check_order(self, arguments):
        if self._open_case is None or arguments.get("event_id") != self._event_id(self._open_case):
            return "refused_unknown_event"
        if self._open_orders:
            return "refused_second_order"
        return (argument_refusal(arguments) or presence_refusal(self._open_case["snapshot"])
                or OUTCOME_OF_WORD[arguments["word"].lower()])

    def _record_order(self, arguments, outcome):
        """Every input the AI sent: the five known ones (null when not sent), and every other under unknown_inputs, so
        an input the game would refuse leaves a trace. The outcome is the stand-in's own, beside them."""
        if self.ended_why:
            return  # the record is closed: its last line is the end line
        order = {key: arguments.get(key) for key in KNOWN_INPUTS}
        order["unknown_inputs"] = {key: value for key, value in arguments.items() if key not in KNOWN_INPUTS}
        order["outcome"] = outcome
        if outcome == "refused_unknown_event":
            self._record.write({"run": self._run, "case": None, "event_id": arguments.get("event_id"),
                                "orders": [order]})
        else:
            self._open_orders.append(order)


def argument_refusal(arguments):
    """The argument checks of section 3, in its order: refused_unknown_word, refused_bad_argument, or None when the
    order passes both."""
    word = arguments.get("word")
    if not isinstance(word, str) or word.lower() not in OUTCOME_OF_WORD:
        return "refused_unknown_word"
    if not arguments_fit_word(word.lower(), arguments):
        return "refused_bad_argument"
    return None


def presence_refusal(snapshot):
    """The check after the argument checks (section 3): refused_unloaded when the case's snapshot says the companion's
    body is away with an unloaded area (the Epic 0 design, decision 37), or None. No case of the set says so; the
    stand-in knows the word all the same, as the game's endpoint answers it."""
    companion = snapshot.get("companion") if isinstance(snapshot, dict) else None
    state = companion.get("state") if isinstance(companion, dict) else None
    return "refused_unloaded" if state == "unloaded" else None


def arguments_fit_word(word, arguments):
    """gather takes a kind and may take a count (8 if left out); every other word takes no argument. An argument is
    every input but event_id, word and model, so a key the contract does not name is an unknown argument. A null counts
    as left out, whatever its key (S0.2.2's input rules)."""
    given = {key: value for key, value in arguments.items() if key not in NOT_ARGUMENTS and value is not None}
    if word != "gather":
        return not given
    if not set(given) <= set(GATHER_ARGUMENTS):
        return False
    kind = given.get("kind")
    return isinstance(kind, str) and kind.lower() in KINDS and ("count" not in given or is_order_count(given["count"]))


# --- MCP over Streamable HTTP (contract section 7) --------------------------------------------------------------

TOOL_CALLS = {
    "wait_for_event": lambda session, arguments: session.wait_for_event(),
    "give_order": lambda session, arguments: session.give_order(arguments),
    "get_status": lambda session, arguments: session.get_status(),
    "stop": lambda session, arguments: session.stop(),
}


def answer_payload(payload, session):
    """The JSON-RPC answer to one message or a batch; None when nothing needs an answer (notifications only)."""
    messages = payload if isinstance(payload, list) else [payload]
    replies = [reply for reply in (answer_message(message, session) for message in messages) if reply is not None]
    if not replies:
        return None
    return replies if isinstance(payload, list) else replies[0]


def answer_message(message, session):
    if "id" not in message:
        return None
    reply = {"jsonrpc": "2.0", "id": message["id"]}
    params = message.get("params") if isinstance(message.get("params"), dict) else {}
    method = message.get("method")
    if method == "initialize":
        reply["result"] = {"protocolVersion": PROTOCOL_REVISION, "capabilities": {"tools": {"listChanged": False}},
                           "serverInfo": SERVER_INFO}
    elif method == "ping":
        reply["result"] = {}
    elif method == "tools/list":
        reply["result"] = {"tools": TOOLS}
    elif method == "tools/call":
        reply.update(call_tool(params, session))
    else:  # server/discover (revision 2026-07-28) included: the client falls back to initialize on 2025-11-25
        reply["error"] = {"code": -32601, "message": "method not found"}
    return reply


def call_tool(params, session):
    tool = TOOL_CALLS.get(params.get("name"))
    arguments = params.get("arguments") if params.get("arguments") is not None else {}
    if tool is None:
        return {"error": {"code": -32602, "message": "unknown tool"}}
    if not isinstance(arguments, dict):
        return {"error": {"code": -32602, "message": "arguments must be an object"}}
    answer = tool(session, arguments)
    return {"result": {"content": [{"type": "text", "text": json.dumps(answer)}], "isError": False}}


def origin_is_allowed(origin):
    """No Origin (an app, not a browser page), or an Origin on a loopback host. Any other is refused."""
    return origin is None or (urlsplit(origin).hostname or "") in LOOPBACK_ORIGIN_HOSTS


def host_is_allowed(host, port):
    """127.0.0.1:<port> or localhost:<port>: closes the DNS-rebinding door for a request with no Origin."""
    return host is not None and host.lower() in ["%s:%d" % (name, port) for name in HOST_NAMES]


class McpHandler(BaseHTTPRequestHandler):
    def do_POST(self):
        if urlsplit(self.path).path.rstrip("/") != "/mcp":
            return self.answer_empty(404)
        if not origin_is_allowed(self.headers.get("Origin")):
            return self.answer_empty(403)
        if not host_is_allowed(self.headers.get("Host"), self.server.server_address[1]):
            return self.answer_empty(403)
        length = self.body_length()
        if length is None:
            return self.answer_empty(400)
        if length > LONGEST_BODY_BYTES:
            return self.answer_empty(413)  # answered from the header alone: the body is not read
        try:
            payload = json.loads(self.rfile.read(length))
        except ValueError:
            return self.answer_empty(400)
        if not all(isinstance(message, dict) for message in (payload if isinstance(payload, list) else [payload])):
            return self.answer_empty(400)
        replies = answer_payload(payload, self.server.session)
        if replies is None:
            return self.answer_empty(202)
        self.answer_json(replies)

    def do_GET(self):
        self.answer_empty(405)  # no event stream is offered; the transport allows 405 here

    do_DELETE = do_GET

    def body_length(self):
        try:
            length = int(self.headers.get("Content-Length") or 0)
        except ValueError:
            return None
        return length if length >= 0 else None

    def answer_empty(self, status):
        self.send_response(status)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def answer_json(self, body):
        data = json.dumps(body).encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, format, *args):  # the endpoint writes nothing but the record and its two lines
        pass


class StandinServer(ThreadingHTTPServer):
    daemon_threads = False  # server_close waits for every answer in flight, the last session_ended included


def build_server(set_path, record_path, port=DEFAULT_PORT, wait_seconds=DEFAULT_WAIT_SECONDS, session_seconds=0,
                 run_label=None, model=None):
    """The endpoint for one run, bound to 127.0.0.1 and ready to serve; it shuts itself down when the session ends."""
    the_set = read_set(set_path)
    server = StandinServer(("127.0.0.1", port), McpHandler)

    def shut_down():
        threading.Thread(target=server.shutdown, daemon=True).start()

    server.session = Session(the_set, Record(record_path), wait_seconds, session_seconds, run_label or "run",
                             on_end=shut_down, model=model)
    return server


# --- The command line -------------------------------------------------------------------------------------------

def parse_arguments(argv):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--set", required=True, help="the evaluation set (JSON)")
    parser.add_argument("--record", required=True, help="the record file (JSON Lines, appended)")
    parser.add_argument("--port", type=int, default=DEFAULT_PORT)
    parser.add_argument("--wait-seconds", type=float, default=DEFAULT_WAIT_SECONDS)
    parser.add_argument("--session-seconds", type=float, default=0)
    parser.add_argument("--run-label", default=None, help="names the run in event ids and the record (default: run)")
    parser.add_argument("--model", default=None, help="the exact model id the run was started on, for the record")
    options = parser.parse_args(argv)
    if options.wait_seconds <= 0 or options.session_seconds < 0:
        parser.error("--wait-seconds must be above 0 and --session-seconds 0 or above")
    return options


def main(argv=None):
    options = parse_arguments(argv)
    try:
        server = build_server(options.set, options.record, options.port, options.wait_seconds,
                              options.session_seconds, options.run_label, options.model)
    except SetError as error:
        print("standin endpoint: %s" % error, file=sys.stderr)
        return 2
    session = server.session
    print("standin endpoint: serving %d cases at http://127.0.0.1:%d/mcp"
          % (session.summary()["cases"], server.server_address[1]), file=sys.stderr, flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()
    summary = session.summary()
    print("standin endpoint: ended (%s): %d cases answered of %d handed out, %d in the set"
          % (session.ended_why or "interrupted, record left open", summary["answered"], summary["handed_out"],
             summary["cases"]), file=sys.stderr, flush=True)
    return 0 if session.ended_why else 130


if __name__ == "__main__":
    sys.exit(main())
