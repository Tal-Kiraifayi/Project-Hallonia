"""Tests of ai/loop-tools.json: the tools' words, read by the game's endpoint and by the stand-in endpoint alike.

    python ai/test_loop_tools.py

The expected names, inputs and answer codes come from the loop contract (docs/epic-0-loop-contract.md): section 1 for
the tools and their answers, section 3 for give_order's outcomes and effects, section 6 for server_busy. That the
stand-in endpoint lists the file word for word is tested in evaluation/test_standin_endpoint.py, over HTTP.
"""

import json
import re
import unittest
from pathlib import Path

TOOLS_FILE = Path(__file__).resolve().parent / "loop-tools.json"

NAMES_IN_ORDER = ["wait_for_event", "give_order", "get_status", "stop"]
# The answers each tool can give, as JSON keys or values in its description: each must appear quoted, "like_this".
QUOTED_ANSWERS = {
    "wait_for_event": ["event", "nothing_yet", "here", "none", "session_ended", "replaced", "more_than_one_companion",
                       "server_busy", "error"],
    "give_order": ["outcome", "effects", "said_to_owner", "version", "server_busy", "session_ended",
                   "error", "code", "do"],
    "get_status": ["snapshot", "no_companion", "more_than_one_companion", "server_busy", "session_ended",
                   "error", "code", "do"],
    "stop": ["stopped"],
}
# give_order's outcome codes (contract section 3), each a whole word inside the sentence that lists the outcomes.
OUTCOMES = ["done", "started", "starts_after_unit", "refused_backlog_full", "refused_items_in_doubt",
            "resumed", "nothing_waiting", "busy",
            "waiting_out_of_range", "no_change", "refused_no_companion", "refused_more_than_one_companion",
            "refused_unknown_event", "refused_second_order", "refused_stale", "refused_unknown_word",
            "refused_bad_argument", "refused_unloaded", "refused_not_arrived", "refused_pack_not_saved"]
# give_order's effects (contract section 3), each a whole word inside the sentence that lists the effects.
EFFECTS = ["job_set_aside", "job_stopped", "waiting_errand_set_aside", "waiting_errand_dropped", "told_out_of_range"]
GIVE_ORDER_INPUTS = {"event_id": "string", "word": "string", "kind": "string", "count": "integer", "model": "string"}


def names_whole_word(text, code):
    return re.search(r"(?<![A-Za-z0-9_])%s(?![A-Za-z0-9_])" % re.escape(code), text) is not None


def between(text, start, end):
    """The part of text from start up to end, both of which must be in it."""
    first = text.index(start)
    return text[first:text.index(end, first)]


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
    def test_each_description_names_every_answer_its_tool_can_give_quoted(self):
        tools = by_name()
        for name, codes in QUOTED_ANSWERS.items():
            for code in codes:
                with self.subTest(tool=name, code=code):
                    self.assertIn('"%s"' % code, tools[name]["description"])

    def test_give_order_lists_every_outcome_in_its_outcome_sentence(self):
        outcomes = between(by_name()["give_order"]["description"], "outcome is one code", "effects lists")
        for code in OUTCOMES:
            with self.subTest(code=code):
                self.assertTrue(names_whole_word(outcomes, code), code)

    def test_give_order_lists_every_effect_in_its_effects_sentence(self):
        effects = between(by_name()["give_order"]["description"], "effects lists", "said_to_owner holds")
        for code in EFFECTS:
            with self.subTest(code=code):
                self.assertTrue(names_whole_word(effects, code), code)

    def test_a_whole_word_is_not_found_inside_a_longer_code(self):
        self.assertFalse(names_whole_word("server_busy", "busy"))
        self.assertTrue(names_whole_word("nothing_waiting, busy, waiting", "busy"))

    def test_the_word_input_names_the_five_order_words(self):
        word = by_name()["give_order"]["inputSchema"]["properties"]["word"]["description"]
        for order_word in ("follow", "hold", "gather", "resume", "NO_CHANGE"):
            with self.subTest(word=order_word):
                self.assertTrue(names_whole_word(word, order_word), order_word)

    def test_give_order_says_what_refused_unloaded_means(self):
        # The loop contract, section 3, the row refused_unloaded (the Epic 0 design, decision 37): the companion is away,
        # back when the owner comes near again or fetches them with /companion come, and the order is not sent again.
        self.assertIn("refused_unloaded means the companion's body is away with an unloaded area; they are back when the "
                      "owner comes near again or fetches them with /companion come, so do not send that order again.",
                      by_name()["give_order"]["description"])

    def test_give_order_says_what_refused_pack_not_saved_means(self):
        # The loop contract, section 3, the row refused_pack_not_saved (Proposed): it stands still, whatever the order.
        self.assertIn("refused_pack_not_saved means the companion stands still until their pack can be saved, whatever "
                      "the order, so do not send that order again.", by_name()["give_order"]["description"])

    def test_give_order_says_what_refused_items_in_doubt_means(self):
        # The loop contract, section 3, the row refused_items_in_doubt (the owner, 2026-12-27, issue 450): not a full
        # backlog, so the app is told it is not to send a gather again, and that the owner has been told.
        self.assertIn("refused_items_in_doubt means a move of the companion's items failed and could not be undone, so "
                      "it stops work and moves no more items until its owner ends that with /companion fresh "
                      "(operators only) or leaves; it still follows and fights, and the owner has been told, so do not send a gather again.",
                      by_name()["give_order"]["description"])

    def test_model_has_no_maximum_length_so_an_app_never_refuses_the_call(self):
        # The loop contract, section 5: the game cuts a longer model at 64; the schema sets no limit.
        self.assertNotIn("maxLength", by_name()["give_order"]["inputSchema"]["properties"]["model"])


if __name__ == "__main__":
    unittest.main()
