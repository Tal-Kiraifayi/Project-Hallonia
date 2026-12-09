"""Tests for the stand-in endpoint: its transport, its four tools and the record it writes. No game is needed.

Each test starts the endpoint in a thread on a free port and calls it over HTTP, as an AI app would.

    python test_standin_endpoint.py
"""

import http.client
import json
import re
import sys
import tempfile
import threading
import time
import unittest
import urllib.error
import urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import standin_endpoint  # noqa: E402  (the path line above has to come first)

SNAPSHOT_ONE = {"companion": {"name": "Ranger", "state": "alive", "order": "follow"}, "owner": {"dead": False}}
SNAPSHOT_TWO = {"companion": {"name": "Ranger", "state": "alive", "order": "hold"}, "owner": {"asleep": True}}
# The tools file, read here on its own so the comparison does not go through the endpoint's reading of it.
TOOLS_FILE_DATA = json.loads(Path(__file__).resolve().parents[1].joinpath("loop-tools.json").read_text(encoding="utf-8"))
# The argument cases of give_order, held once for the game's side and this one; read when a test asks for them.
ARGUMENT_CASES_FILE = Path(__file__).resolve().parents[1] / "order-argument-cases.json"
PASSES_ARGUMENT_CHECKS = "passes_argument_checks"
MADE_AT = re.compile(r"^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$")
SHORT_WAIT = 1


def case(case_id, words="come with me", snapshot=None, **expected):
    return {"id": case_id, "words": words, "expected": expected or {"word": "follow"}, "why": "a test case",
            "snapshot": snapshot if snapshot is not None else SNAPSHOT_ONE}


TWO_CASES = [case("R01", "come with me", SNAPSHOT_ONE, word="follow"),
             case("R02", "get me some logs", SNAPSHOT_TWO, word="gather", kind="wood", count_min=8, count_max=8)]


def write_set(folder, cases, version=1):
    path = Path(folder, "set.json")
    path.write_text(json.dumps({"version": version, "cases": cases}), encoding="utf-8")
    return path


class Endpoint:
    """The stand-in, built for a set the test writes, serving in a thread until it ends itself or the test closes it."""

    def __init__(self, cases, wait_seconds=SHORT_WAIT, session_seconds=0, run_label="t", model=None):
        self.folder = tempfile.TemporaryDirectory()
        self.record_path = Path(self.folder.name, "record.jsonl")
        self.server = standin_endpoint.build_server(write_set(self.folder.name, cases), self.record_path, port=0,
                                                    wait_seconds=wait_seconds, session_seconds=session_seconds,
                                                    run_label=run_label, **({"model": model} if model else {}))
        self.port = self.server.server_address[1]
        self.thread = threading.Thread(target=self.server.serve_forever, kwargs={"poll_interval": 0.05}, daemon=True)
        self.thread.start()
        self.next_id = 0

    def close(self):
        self.server.shutdown()
        self.server.server_close()
        self.folder.cleanup()

    def post(self, body, headers=None):
        """POST raw bytes or a JSON value to /mcp; the status and the parsed body (None when there is none)."""
        data = body if isinstance(body, bytes) else json.dumps(body).encode("utf-8")
        request = urllib.request.Request("http://127.0.0.1:%d/mcp" % self.port, data=data, method="POST",
                                         headers={"Content-Type": "application/json", **(headers or {})})
        return self.send(request)

    def send(self, request):
        try:
            with urllib.request.urlopen(request, timeout=30) as response:
                status, text = response.status, response.read()
        except urllib.error.HTTPError as error:
            status, text = error.code, error.read()
        return status, (json.loads(text) if text else None)

    def rpc(self, method, params=None):
        self.next_id += 1
        message = {"jsonrpc": "2.0", "id": self.next_id, "method": method}
        if params is not None:
            message["params"] = params
        status, reply = self.post(message)
        if status != 200:
            raise AssertionError("%s answered HTTP %d" % (method, status))
        return reply

    def call(self, tool, **arguments):
        """A tools/call; the JSON object the tool answered in its text."""
        reply = self.rpc("tools/call", {"name": tool, "arguments": arguments})
        if "result" not in reply:
            raise AssertionError("%s answered %s" % (tool, reply))
        return json.loads(reply["result"]["content"][0]["text"])

    def record(self):
        if not self.record_path.exists():
            return []
        return [json.loads(line) for line in self.record_path.read_text(encoding="utf-8").splitlines() if line]

    def case_lines(self):
        return {line["case"]: line for line in self.record() if "case" in line}

    def has_ended(self, within_seconds=3):
        self.thread.join(within_seconds)
        return not self.thread.is_alive()


class EndpointTestCase(unittest.TestCase):
    def endpoint(self, cases=None, **options):
        endpoint = Endpoint(TWO_CASES if cases is None else cases, **options)
        self.addCleanup(endpoint.close)
        return endpoint


class TransportTest(EndpointTestCase):
    def test_initialize_answers_on_protocol_2025_11_25(self):
        reply = self.endpoint().rpc("initialize", {"protocolVersion": "2026-07-28", "capabilities": {},
                                                    "clientInfo": {"name": "test", "version": "1"}})
        self.assertEqual(reply["result"]["protocolVersion"], "2025-11-25")

    def test_ping_answers_an_empty_result(self):
        self.assertEqual(self.endpoint().rpc("ping")["result"], {})

    def test_server_discover_gets_method_not_found(self):
        self.assertEqual(self.endpoint().rpc("server/discover")["error"]["code"], -32601)

    def test_an_unknown_method_gets_method_not_found(self):
        self.assertEqual(self.endpoint().rpc("resources/list")["error"]["code"], -32601)

    def test_a_notification_gets_202_and_no_body(self):
        self.assertEqual(self.endpoint().post({"jsonrpc": "2.0", "method": "notifications/initialized"}), (202, None))

    def test_a_foreign_origin_gets_403_and_no_body(self):
        self.assertEqual(self.endpoint().post({"jsonrpc": "2.0", "id": 1, "method": "ping"},
                                              {"Origin": "http://example.com"}), (403, None))

    def test_a_loopback_origin_is_accepted(self):
        for origin in ("http://127.0.0.1:8080", "http://localhost", "http://[::1]:3000"):
            with self.subTest(origin=origin):
                status, _ = self.endpoint().post({"jsonrpc": "2.0", "id": 1, "method": "ping"}, {"Origin": origin})
                self.assertEqual(status, 200)

    def test_a_wrong_host_gets_403(self):
        endpoint = self.endpoint()
        status, _ = endpoint.post({"jsonrpc": "2.0", "id": 1, "method": "ping"},
                                  {"Host": "example.com:%d" % endpoint.port})
        self.assertEqual(status, 403)

    def test_a_host_with_another_port_gets_403(self):
        endpoint = self.endpoint()
        status, _ = endpoint.post({"jsonrpc": "2.0", "id": 1, "method": "ping"},
                                  {"Host": "127.0.0.1:%d" % (endpoint.port + 1)})
        self.assertEqual(status, 403)

    def test_localhost_with_the_port_is_an_accepted_host(self):
        endpoint = self.endpoint()
        status, _ = endpoint.post({"jsonrpc": "2.0", "id": 1, "method": "ping"},
                                  {"Host": "localhost:%d" % endpoint.port})
        self.assertEqual(status, 200)

    def test_a_body_over_64_kib_gets_413_and_is_not_read(self):
        # Only the headers are sent: the server must answer from the length alone, without reading a body.
        endpoint = self.endpoint()
        connection = http.client.HTTPConnection("127.0.0.1", endpoint.port, timeout=10)
        self.addCleanup(connection.close)
        connection.putrequest("POST", "/mcp")
        connection.putheader("Content-Type", "application/json")
        connection.putheader("Content-Length", str(64 * 1024 + 1))
        connection.endheaders()
        self.assertEqual(connection.getresponse().status, 413)

    def test_a_body_of_64_kib_exactly_is_read(self):
        endpoint = self.endpoint()
        message = json.dumps({"jsonrpc": "2.0", "id": 1, "method": "ping"}).encode("utf-8")
        status, _ = endpoint.post(message + b" " * (64 * 1024 - len(message)))
        self.assertEqual(status, 200)

    def test_get_gets_405(self):
        endpoint = self.endpoint()
        status, _ = endpoint.send(urllib.request.Request("http://127.0.0.1:%d/mcp" % endpoint.port, method="GET"))
        self.assertEqual(status, 405)

    def test_delete_gets_405(self):
        endpoint = self.endpoint()
        status, _ = endpoint.send(urllib.request.Request("http://127.0.0.1:%d/mcp" % endpoint.port, method="DELETE"))
        self.assertEqual(status, 405)

    def test_a_batch_gets_one_answer_per_request_in_order(self):
        status, replies = self.endpoint().post([{"jsonrpc": "2.0", "id": 1, "method": "ping"},
                                                {"jsonrpc": "2.0", "method": "notifications/initialized"},
                                                {"jsonrpc": "2.0", "id": 2, "method": "server/discover"}])
        self.assertEqual(status, 200)
        self.assertEqual([(reply["id"], "result" in reply) for reply in replies], [(1, True), (2, False)])


class ReadToolsTest(unittest.TestCase):
    """Every malformed tools file is one ToolsError naming the file."""

    GOOD_TOOL = {"name": "wait_for_event", "description": "d", "inputSchema": {"type": "object", "properties": {}}}

    def refused(self, text):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder, "loop-tools.json")
            if text is not None:
                path.write_text(text, encoding="utf-8")
            with self.assertRaises(standin_endpoint.ToolsError) as caught:
                standin_endpoint.read_tools(path)
            self.assertIn(str(path), str(caught.exception))

    def file_with(self, version=1, tools=None):
        return json.dumps({"version": version, "tools": [self.GOOD_TOOL] if tools is None else tools})

    def test_a_good_file_gives_its_version_and_tools(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder, "loop-tools.json")
            path.write_text(self.file_with(), encoding="utf-8")
            self.assertEqual(standin_endpoint.read_tools(path), (1, [self.GOOD_TOOL]))

    def test_no_file(self):
        self.refused(None)

    def test_not_json(self):
        self.refused("{not json")

    def test_top_level_not_an_object(self):
        self.refused(json.dumps([self.GOOD_TOOL]))

    def test_no_version(self):
        self.refused(json.dumps({"tools": [self.GOOD_TOOL]}))

    def test_a_version_that_is_not_a_whole_number_from_1(self):
        for version in (0, -1, 1.5, "1", True, None):
            with self.subTest(version=version):
                self.refused(self.file_with(version=version))

    def test_tools_missing_not_a_list_or_empty(self):
        for tools in ({"name": "x"}, "x", []):
            with self.subTest(tools=tools):
                self.refused(json.dumps({"version": 1, "tools": tools}))
        self.refused(json.dumps({"version": 1}))

    def test_a_tool_without_a_name_or_with_another_key(self):
        for tool in ({"description": "d", "inputSchema": {}}, dict(self.GOOD_TOOL, extra=1), "wait_for_event"):
            with self.subTest(tool=tool):
                self.refused(self.file_with(tools=[tool]))

    def test_a_name_that_is_not_text_or_is_empty(self):
        for name in (7, "", None):
            with self.subTest(name=name):
                self.refused(self.file_with(tools=[dict(self.GOOD_TOOL, name=name)]))

    def test_a_name_given_twice(self):
        self.refused(self.file_with(tools=[self.GOOD_TOOL, dict(self.GOOD_TOOL)]))


class ToolListTest(EndpointTestCase):
    def tools(self):
        return {tool["name"]: tool for tool in self.endpoint().rpc("tools/list")["result"]["tools"]}

    def test_the_four_tools_of_the_contract_are_listed(self):
        self.assertEqual(sorted(self.tools()), ["get_status", "give_order", "stop", "wait_for_event"])

    def test_the_tools_are_listed_word_for_word_as_the_tools_file_has_them_in_its_order(self):
        listed = self.endpoint().rpc("tools/list")["result"]["tools"]
        self.assertEqual(listed, TOOLS_FILE_DATA["tools"])

    def test_give_order_takes_event_id_and_word_and_three_optional_inputs(self):
        schema = self.tools()["give_order"]["inputSchema"]
        self.assertEqual(sorted(schema["required"]), ["event_id", "word"])
        self.assertEqual({name: spec["type"] for name, spec in schema["properties"].items()},
                         {"event_id": "string", "word": "string", "kind": "string", "count": "integer",
                          "model": "string"})

    def test_the_other_three_tools_take_no_input(self):
        tools = self.tools()
        for name in ("wait_for_event", "get_status", "stop"):
            with self.subTest(tool=name):
                self.assertEqual(tools[name]["inputSchema"]["type"], "object")
                self.assertEqual(tools[name]["inputSchema"].get("properties", {}), {})


class WaitForEventTest(EndpointTestCase):
    def test_the_first_wait_hands_out_the_first_case_as_a_request_event(self):
        event = self.endpoint().call("wait_for_event")["event"]
        self.assertEqual(event["event_id"], "t-R01")
        self.assertEqual(event["kind"], "request")
        self.assertEqual(event["version"], 0)
        self.assertEqual(event["snapshot"], SNAPSHOT_ONE)
        self.assertRegex(event["made_at"], MADE_AT)

    def test_the_words_come_as_the_person_text_object(self):
        event = self.endpoint().call("wait_for_event")["event"]
        self.assertEqual(event["words"], {"text": "come with me", "from": "owner", "cut": False})

    def test_the_cases_are_handed_out_in_file_order(self):
        endpoint = self.endpoint()
        endpoint.call("wait_for_event")
        event = endpoint.call("wait_for_event")["event"]
        self.assertEqual((event["event_id"], event["words"]["text"], event["snapshot"]),
                         ("t-R02", "get me some logs", SNAPSHOT_TWO))

    def test_with_no_run_label_the_event_id_starts_with_run(self):
        self.assertEqual(self.endpoint(run_label=None).call("wait_for_event")["event"]["event_id"], "run-R01")

    def test_a_wait_without_an_order_records_the_case_with_no_order(self):
        endpoint = self.endpoint()
        endpoint.call("wait_for_event")
        endpoint.call("wait_for_event")
        self.assertEqual(endpoint.case_lines()["R01"], {"run": "t", "case": "R01", "orders": []})

    def test_a_case_is_not_recorded_before_the_next_wait(self):
        endpoint = self.endpoint()
        event = endpoint.call("wait_for_event")["event"]
        endpoint.call("give_order", event_id=event["event_id"], word="follow")
        self.assertNotIn("R01", endpoint.case_lines())

    def test_a_second_open_wait_replaces_the_first(self):
        endpoint = self.endpoint([case("R01")], wait_seconds=5, session_seconds=30)
        endpoint.call("wait_for_event")
        answers = {}
        first = threading.Thread(target=lambda: answers.update(first=endpoint.call("wait_for_event")))
        first.start()
        self.assertTrue(wait_until(endpoint.server.session.has_open_wait), "the first wait never opened")
        started = time.monotonic()
        second = threading.Thread(target=lambda: answers.update(second=endpoint.call("wait_for_event")))
        second.start()
        first.join(3)
        self.assertEqual(answers.get("first"), {"replaced": True})
        self.assertLess(time.monotonic() - started, 2)
        endpoint.call("stop")
        second.join(3)
        self.assertEqual(answers.get("second"), {"session_ended": True})

    def test_after_the_cases_a_wait_answers_nothing_yet_after_the_wait_timer(self):
        endpoint = self.endpoint([case("R01")], wait_seconds=SHORT_WAIT, session_seconds=30)
        endpoint.call("wait_for_event")
        started = time.monotonic()
        self.assertEqual(endpoint.call("wait_for_event"), {"nothing_yet": True, "companion": "here"})
        self.assertGreaterEqual(time.monotonic() - started, SHORT_WAIT - 0.1)


class SessionEndTest(EndpointTestCase):
    def test_the_wait_after_the_last_case_answers_session_ended(self):
        endpoint = self.endpoint()
        endpoint.call("wait_for_event")
        endpoint.call("wait_for_event")
        self.assertEqual(endpoint.call("wait_for_event"), {"session_ended": True})

    def test_the_endpoint_shuts_itself_down_when_the_session_ends(self):
        endpoint = self.endpoint([case("R01")])
        endpoint.call("wait_for_event")
        endpoint.call("wait_for_event")
        self.assertTrue(endpoint.has_ended())

    def test_the_record_ends_with_set_done_after_the_last_case(self):
        endpoint = self.endpoint()
        for _ in range(3):
            endpoint.call("wait_for_event")
        last = endpoint.record()[-1]
        self.assertEqual((last["run"], last["why"]), ("t", "set_done"))
        self.assertRegex(last["ended"], MADE_AT)

    def test_with_session_seconds_the_session_ends_when_they_have_passed_since_the_first_wait(self):
        endpoint = self.endpoint([case("R01")], wait_seconds=SHORT_WAIT, session_seconds=2)
        started = time.monotonic()
        endpoint.call("wait_for_event")
        answers = [endpoint.call("wait_for_event") for _ in range(2)]
        self.assertEqual(answers, [{"nothing_yet": True, "companion": "here"}, {"session_ended": True}])
        self.assertGreaterEqual(time.monotonic() - started, 1.9)
        self.assertEqual(endpoint.record()[-1]["why"], "session_seconds")

    def test_stop_answers_stopped_and_the_next_wait_answers_session_ended(self):
        endpoint = self.endpoint()
        endpoint.call("wait_for_event")
        status, replies = endpoint.post([
            {"jsonrpc": "2.0", "id": 1, "method": "tools/call", "params": {"name": "stop", "arguments": {}}},
            {"jsonrpc": "2.0", "id": 2, "method": "tools/call", "params": {"name": "wait_for_event", "arguments": {}}}])
        self.assertEqual(status, 200)
        self.assertEqual([json.loads(reply["result"]["content"][0]["text"]) for reply in replies],
                         [{"stopped": True}, {"session_ended": True}])

    def test_stop_ends_the_session_and_the_endpoint(self):
        endpoint = self.endpoint()
        endpoint.call("wait_for_event")
        endpoint.call("stop")
        self.assertEqual(endpoint.record()[-1]["why"], "stop")
        self.assertTrue(endpoint.has_ended())

    def test_cases_never_handed_out_are_recorded_with_no_order_and_handed_out_false(self):
        endpoint = self.endpoint()
        endpoint.call("wait_for_event")
        endpoint.call("stop")
        self.assertEqual(endpoint.case_lines(), {
            "R01": {"run": "t", "case": "R01", "orders": []},
            "R02": {"run": "t", "case": "R02", "orders": [], "handed_out": False}})


class RecordTest(EndpointTestCase):
    def test_the_first_line_names_the_run_its_start_the_set_version_the_tool_words_and_the_model(self):
        record = self.endpoint().record()
        self.assertTrue(record, "the record is empty")
        first = record[0]
        self.assertEqual(sorted(first), ["argument_cases_version", "model", "run", "set_version", "started",
                                         "tools_version"])
        self.assertEqual((first["run"], first["set_version"]), ("t", 1))
        self.assertEqual(first["tools_version"], TOOLS_FILE_DATA["version"])
        self.assertRegex(first["started"], MADE_AT)

    def test_the_first_line_names_the_version_of_the_argument_cases_the_checks_are_proven_on(self):
        version = json.loads(ARGUMENT_CASES_FILE.read_text(encoding="utf-8"))["version"]
        self.assertEqual(self.endpoint().record()[0].get("argument_cases_version"), version)

    def test_without_a_model_the_first_line_holds_null(self):
        self.assertIsNone(self.endpoint().record()[0].get("model", "absent"))

    def test_the_first_line_holds_the_exact_model_id_given(self):
        self.assertEqual(self.endpoint(model="claude-test-5-5").record()[0].get("model"), "claude-test-5-5")

    def test_a_whole_run_is_one_start_line_one_line_per_case_and_one_end_line(self):
        endpoint = self.endpoint()
        for _ in range(3):
            endpoint.call("wait_for_event")
        kinds = [("started" in line, line.get("case"), "ended" in line) for line in endpoint.record()]
        self.assertEqual(kinds, [(True, None, False), (False, "R01", False), (False, "R02", False),
                                 (False, None, True)])


class GiveOrderTest(EndpointTestCase):
    def test_follow_is_done_and_raises_the_version(self):
        endpoint = self.endpoint()
        event = endpoint.call("wait_for_event")["event"]
        self.assertEqual(endpoint.call("give_order", event_id=event["event_id"], word="follow"),
                         {"outcome": "done", "effects": [], "said_to_owner": [], "version": 1})

    def test_gather_is_started_and_the_next_event_carries_the_new_version(self):
        endpoint = self.endpoint()
        endpoint.call("give_order", event_id=endpoint.call("wait_for_event")["event"]["event_id"], word="hold")
        event = endpoint.call("wait_for_event")["event"]
        self.assertEqual(event["version"], 1)
        self.assertEqual(endpoint.call("give_order", event_id=event["event_id"], word="gather", kind="wood", count=8),
                         {"outcome": "started", "effects": [], "said_to_owner": [], "version": 2})

    def test_resume_is_resumed(self):
        self.assertEqual(answer_and_record(word="resume")[0]["outcome"], "resumed")

    def test_no_change_is_no_change_and_does_not_raise_the_version(self):
        answer, _ = answer_and_record(word="NO_CHANGE")
        self.assertEqual((answer["outcome"], answer["version"]), ("no_change", 0))

    def test_letter_case_of_the_word_and_kind_is_ignored(self):
        self.assertEqual(answer_and_record(word="Gather", kind="CROPS")[0]["outcome"], "started")

    def test_an_order_is_recorded_with_its_event_id_arguments_model_and_outcome(self):
        _, orders = answer_and_record(word="gather", kind="wood", count=12, model="some-model")
        self.assertEqual(orders, [{"event_id": "t-R01", "word": "gather", "kind": "wood", "count": 12,
                                   "model": "some-model", "unknown_inputs": {}, "outcome": "started"}])

    def test_an_order_with_no_arguments_is_recorded_with_them_empty(self):
        _, orders = answer_and_record(word="follow")
        self.assertEqual(orders, [{"event_id": "t-R01", "word": "follow", "kind": None, "count": None, "model": None,
                                   "unknown_inputs": {}, "outcome": "done"}])

    def test_an_order_is_recorded_with_every_input_it_was_sent_unknown_keys_included(self):
        _, orders = answer_and_record(word="follow", colour="red", speed=None, outcome="done")
        self.assertEqual(orders, [{"event_id": "t-R01", "word": "follow", "kind": None, "count": None, "model": None,
                                   "unknown_inputs": {"colour": "red", "speed": None, "outcome": "done"},
                                   "outcome": "refused_bad_argument"}])

    def test_a_refused_order_is_recorded_with_its_event_id(self):
        _, orders = answer_and_record(word="dance")
        self.assertEqual([(order.get("event_id"), order["outcome"]) for order in orders],
                         [("t-R01", "refused_unknown_word")])

    def test_a_second_order_for_the_same_event_is_refused_and_recorded(self):
        endpoint = self.endpoint()
        event_id = endpoint.call("wait_for_event")["event"]["event_id"]
        endpoint.call("give_order", event_id=event_id, word="follow")
        answer = endpoint.call("give_order", event_id=event_id, word="hold")
        self.assertEqual((answer["outcome"], answer["version"]), ("refused_second_order", 1))
        endpoint.call("wait_for_event")
        self.assertEqual([order["outcome"] for order in endpoint.case_lines()["R01"]["orders"]],
                         ["done", "refused_second_order"])

    def test_a_second_order_is_refused_as_second_before_its_word_is_looked_at(self):
        endpoint = self.endpoint()
        event_id = endpoint.call("wait_for_event")["event"]["event_id"]
        endpoint.call("give_order", event_id=event_id, word="follow")
        self.assertEqual(endpoint.call("give_order", event_id=event_id, word="dance")["outcome"],
                         "refused_second_order")

    def test_an_order_for_an_event_never_handed_out_is_refused_as_unknown(self):
        endpoint = self.endpoint()
        endpoint.call("wait_for_event")
        self.assertEqual(endpoint.call("give_order", event_id="t-R02", word="follow")["outcome"],
                         "refused_unknown_event")

    def test_an_order_for_an_earlier_event_is_refused_as_unknown(self):
        endpoint = self.endpoint()
        earlier = endpoint.call("wait_for_event")["event"]["event_id"]
        endpoint.call("wait_for_event")
        self.assertEqual(endpoint.call("give_order", event_id=earlier, word="follow")["outcome"],
                         "refused_unknown_event")

    def test_an_order_for_an_unknown_event_is_recorded_apart_from_the_cases(self):
        endpoint = self.endpoint()
        endpoint.call("wait_for_event")
        endpoint.call("give_order", event_id="t-R99", word="follow")
        endpoint.call("stop")
        stray = [line for line in endpoint.record() if line.get("case", "") is None]
        self.assertEqual(stray, [{"run": "t", "case": None, "event_id": "t-R99", "orders": [
            {"event_id": "t-R99", "word": "follow", "kind": None, "count": None, "model": None, "unknown_inputs": {},
             "outcome": "refused_unknown_event"}]}])
        self.assertEqual(endpoint.case_lines()["R01"]["orders"], [])

    def test_an_order_for_a_case_whose_companion_is_away_is_refused_unloaded_and_recorded(self):
        # The loop contract, section 3, the row refused_unloaded (the Epic 0 design, decision 37): after the argument
        # checks, a companion whose snapshot says unloaded is refused, and the version does not rise.
        away = {"companion": {"name": "Ranger", "state": "unloaded", "order": "hold"}, "owner": {"dead": False}}
        endpoint = self.endpoint([case("R01", snapshot=away)])
        event_id = endpoint.call("wait_for_event")["event"]["event_id"]
        self.assertEqual(endpoint.call("give_order", event_id=event_id, word="follow"),
                         {"outcome": "refused_unloaded", "effects": [], "said_to_owner": [], "version": 0})
        endpoint.call("wait_for_event")
        self.assertEqual([order["outcome"] for order in endpoint.case_lines()["R01"]["orders"]], ["refused_unloaded"])

    def test_a_bad_argument_to_a_companion_away_is_refused_for_the_argument_first(self):
        away = {"companion": {"name": "Ranger", "state": "unloaded", "order": "hold"}, "owner": {"dead": False}}
        endpoint = self.endpoint([case("R01", snapshot=away)])
        event_id = endpoint.call("wait_for_event")["event"]["event_id"]
        self.assertEqual(endpoint.call("give_order", event_id=event_id, word="gather", kind="stone")["outcome"],
                         "refused_bad_argument")

    def test_get_status_answers_the_first_case_snapshot_before_any_wait(self):
        self.assertEqual(self.endpoint().call("get_status"), {"snapshot": SNAPSHOT_ONE})

    def test_get_status_answers_the_snapshot_of_the_case_handed_out_last(self):
        endpoint = self.endpoint()
        endpoint.call("wait_for_event")
        endpoint.call("wait_for_event")
        self.assertEqual(endpoint.call("get_status"), {"snapshot": SNAPSHOT_TWO})


class RefusalTest(unittest.TestCase):
    """Each refusal on a fresh event, since any order received for an event uses up its one order."""

    def assertRefused(self, outcome, **arguments):
        answer, orders = answer_and_record(**arguments)
        self.assertEqual((answer["outcome"], answer["version"]), (outcome, 0))
        self.assertEqual([order["outcome"] for order in orders], [outcome])

    def test_an_unknown_word_is_refused(self):
        self.assertRefused("refused_unknown_word", word="dance")

    def test_a_missing_word_is_refused_as_unknown(self):
        self.assertRefused("refused_unknown_word")

    def test_gather_without_a_kind_is_refused(self):
        self.assertRefused("refused_bad_argument", word="gather")

    def test_gather_with_an_unknown_kind_is_refused(self):
        self.assertRefused("refused_bad_argument", word="gather", kind="stone")

    def test_a_count_of_0_is_refused(self):
        self.assertRefused("refused_bad_argument", word="gather", kind="wood", count=0)

    def test_a_count_of_257_is_refused(self):
        self.assertRefused("refused_bad_argument", word="gather", kind="wood", count=257)

    def test_a_count_that_is_not_a_whole_number_is_refused(self):
        self.assertRefused("refused_bad_argument", word="gather", kind="wood", count=2.5)

    def test_counts_of_1_and_256_are_taken(self):
        for count in (1, 256):
            with self.subTest(count=count):
                self.assertEqual(answer_and_record(word="gather", kind="wood", count=count)[0]["outcome"], "started")

    def test_an_argument_on_follow_is_refused(self):
        self.assertRefused("refused_bad_argument", word="follow", kind="wood")

    def test_a_count_on_no_change_is_refused(self):
        self.assertRefused("refused_bad_argument", word="NO_CHANGE", count=8)

    def test_an_unknown_word_with_a_bad_argument_is_refused_for_the_word_first(self):
        self.assertRefused("refused_unknown_word", word="dance", count=0)


class OrderArgumentCasesTest(unittest.TestCase):
    """Every case of ai/order-argument-cases.json, the list the game's side is tested against too (in the Paper module,
    OrderArgumentCasesTest), sent to the stand-in as an AI would send it, on a fresh event. The stand-in answers a
    passing order with its word's outcome; any of those is the cases' passes_argument_checks."""

    def cases_file(self):
        return json.loads(ARGUMENT_CASES_FILE.read_text(encoding="utf-8"))

    def test_the_case_file_has_a_version_its_three_outcomes_and_well_formed_cases(self):
        data = self.cases_file()
        self.assertTrue(standin_endpoint.is_whole_number(data.get("version")) and data["version"] >= 1,
                        "'version' must be a whole number from 1")
        self.assertEqual(data.get("outcomes"), ["refused_unknown_word", "refused_bad_argument", PASSES_ARGUMENT_CHECKS])
        self.assertTrue(data.get("cases"), "the file has no case")
        names = [item.get("name") for item in data["cases"]]
        self.assertEqual(len(set(names)), len(names), "a name is given twice")
        for item in data["cases"]:
            with self.subTest(case=item.get("name")):
                self.assertEqual(sorted(item), ["expected", "inputs", "name", "why"])
                self.assertTrue(isinstance(item["name"], str) and item["name"])
                self.assertIsInstance(item["inputs"], dict)
                self.assertNotIn("event_id", item["inputs"], "the event comes from the side under test")
                self.assertIn(item["expected"], data["outcomes"])

    def test_every_case_is_answered_by_the_stand_in_as_the_contract_gives(self):
        passing = set(standin_endpoint.OUTCOME_OF_WORD.values())
        cases = self.cases_file()["cases"]
        self.assertTrue(cases, "the file has no case")
        for item in cases:
            with self.subTest(case=item["name"]):
                outcome = answer_and_record(**item["inputs"])[0]["outcome"]
                self.assertEqual(PASSES_ARGUMENT_CHECKS if outcome in passing else outcome, item["expected"],
                                 "inputs %s" % json.dumps(item["inputs"]))


class SetFileTest(unittest.TestCase):
    def read(self, cases, version=1):
        with tempfile.TemporaryDirectory() as folder:
            return standin_endpoint.read_set(write_set(folder, cases, version))

    def assertRefusedNaming(self, text, cases):
        with self.assertRaises(standin_endpoint.SetError) as raised:
            self.read(cases)
        self.assertIn(text, str(raised.exception))
        self.assertNotIn("\n", str(raised.exception))

    def test_a_good_set_is_read_with_its_cases_in_order(self):
        read = self.read(TWO_CASES, version=3)
        self.assertEqual((read["version"], [item["id"] for item in read["cases"]]), (3, ["R01", "R02"]))

    def test_an_unknown_word_is_refused_naming_the_case(self):
        self.assertRefusedNaming("R02", [case("R01"), case("R02", word="dance")])

    def test_a_missing_key_is_refused_naming_the_case_and_the_key(self):
        broken = case("R02")
        del broken["snapshot"]
        self.assertRefusedNaming("R02", [case("R01"), broken])
        self.assertRefusedNaming("snapshot", [case("R01"), broken])

    def test_gather_without_its_counts_is_refused_naming_the_case(self):
        self.assertRefusedNaming("R01", [case("R01", word="gather", kind="wood")])

    def test_a_duplicate_id_is_refused_naming_it(self):
        self.assertRefusedNaming("R01", [case("R01"), case("R01")])

    def test_a_count_outside_1_to_256_is_refused(self):
        self.assertRefusedNaming("R01", [case("R01", word="gather", kind="wood", count_min=0, count_max=8)])
        self.assertRefusedNaming("R01", [case("R01", word="gather", kind="wood", count_min=8, count_max=257)])

    def test_a_lowest_count_above_the_highest_is_refused(self):
        self.assertRefusedNaming("R01", [case("R01", word="gather", kind="wood", count_min=9, count_max=8)])

    def test_an_unknown_kind_is_refused(self):
        self.assertRefusedNaming("R01", [case("R01", word="gather", kind="stone", count_min=1, count_max=8)])

    def test_an_argument_on_a_word_that_takes_none_is_refused(self):
        self.assertRefusedNaming("R01", [case("R01", word="follow", kind="wood")])

    def test_a_set_with_no_cases_is_refused(self):
        with self.assertRaises(standin_endpoint.SetError):
            self.read([])


def answer_and_record(**arguments):
    """One order for a one-case run's only event: the answer, and the orders the record holds for that case."""
    endpoint = Endpoint([case("R01")])
    try:
        event_id = endpoint.call("wait_for_event")["event"]["event_id"]
        answer = endpoint.call("give_order", event_id=event_id, **arguments)
        endpoint.call("wait_for_event")
        return answer, endpoint.case_lines().get("R01", {}).get("orders")
    finally:
        endpoint.close()


def wait_until(condition, seconds=3):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if condition():
            return True
        time.sleep(0.02)
    return False


if __name__ == "__main__":
    unittest.main()
