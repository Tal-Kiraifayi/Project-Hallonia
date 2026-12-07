"""Tests of ai/loop-tools.json: the tools' words, read by the game's endpoint and by the stand-in endpoint alike.

    python ai/test_loop_tools.py

The expected names, inputs and answer codes come from the loop contract (docs/epic-0-loop-contract.md): section 1 for
the tools and their answers, section 3 for give_order's outcomes and effects, section 6 for server_busy.
"""

import json
import sys
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
TOOLS_FILE = HERE / "loop-tools.json"
sys.path.insert(0, str(HERE / "evaluation"))
import standin_endpoint  # noqa: E402  (the path line above has to come first)

NAMES_IN_ORDER = ["wait_for_event", "give_order", "get_status", "stop"]
# Every answer each tool can give, by its code in the contract. A description must name each of them.
ANSWERS = {
    "wait_for_event": ["event", "nothing_yet", "here", "none", "session_ended", "replaced",
                       "more_than_one_companion", "server_busy"],
    "give_order": ["outcome", "effects", "said_to_owner", "version",
                   "done", "started", "starts_after_unit", "refused_backlog_full", "resumed", "nothing_waiting", "busy",
                   "waiting_out_of_range", "no_change",
                   "refused_no_companion", "refused_more_than_one_companion", "refused_unknown_event",
                   "refused_second_order", "refused_stale", "refused_unknown_word", "refused_bad_argument",
                   "refused_not_arrived",
                   "job_set_aside", "job_stopped", "waiting_errand_set_aside", "waiting_errand_dropped",
                   "told_out_of_range", "server_busy"],
    "get_status": ["snapshot", "no_companion", "more_than_one_companion", "server_busy"],
    "stop": ["stopped"],
}
GIVE_ORDER_INPUTS = {"event_id": "string", "word": "string", "kind": "string", "count": "integer", "model": "string"}


def load():
    return json.loads(TOOLS_FILE.read_text(encoding="utf-8"))


def by_name():
    return {tool["name"]: tool for tool in load()["tools"]}


class FileFormTest(unittest.TestCase):
    def test_the_version_is_a_whole_number_from_1(self):
        version = load()["version"]
        self.assertIsInstance(version, int)
        self.assertNotIsInstance(version, bool)
        self.assertGreaterEqual(version, 1)

    def test_the_file_holds_the_version_and_the_tools_and_nothing_else(self):
        self.assertEqual(sorted(load()), ["tools", "version"])

    def test_the_four_tools_of_the_contract_in_order(self):
        self.assertEqual([tool["name"] for tool in load()["tools"]], NAMES_IN_ORDER)

    def test_each_tool_has_a_name_a_description_and_an_input_schema_only(self):
        for tool in load()["tools"]:
            with self.subTest(tool=tool.get("name")):
                self.assertEqual(sorted(tool), ["description", "inputSchema", "name"])
                self.assertTrue(tool["description"].strip())
                self.assertEqual(tool["inputSchema"]["type"], "object")


class InputsTest(unittest.TestCase):
    def test_give_order_takes_event_id_and_word_and_three_optional_inputs(self):
        schema = by_name()["give_order"]["inputSchema"]
        self.assertEqual(schema["required"], ["event_id", "word"])
        self.assertEqual({name: spec["type"] for name, spec in schema["properties"].items()}, GIVE_ORDER_INPUTS)

    def test_the_other_three_tools_take_no_input(self):
        tools = by_name()
        for name in ("wait_for_event", "get_status", "stop"):
            with self.subTest(tool=name):
                self.assertEqual(tools[name]["inputSchema"], {"type": "object", "properties": {}})


class DescriptionsTest(unittest.TestCase):
    def test_each_description_names_every_answer_its_tool_can_give(self):
        tools = by_name()
        for name, codes in ANSWERS.items():
            for code in codes:
                with self.subTest(tool=name, code=code):
                    self.assertIn(code, tools[name]["description"])

    def test_the_word_input_names_the_five_order_words(self):
        word = by_name()["give_order"]["inputSchema"]["properties"]["word"]["description"]
        for order_word in ("follow", "hold", "gather", "resume", "NO_CHANGE"):
            with self.subTest(word=order_word):
                self.assertIn(order_word, word)


class StandinTest(unittest.TestCase):
    def test_the_stand_in_lists_the_file_s_tools_word_for_word(self):
        self.assertEqual(standin_endpoint.TOOLS, load()["tools"])
        self.assertEqual(standin_endpoint.TOOLS_VERSION, load()["version"])


if __name__ == "__main__":
    unittest.main()
