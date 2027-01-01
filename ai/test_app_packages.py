"""Tests of the two app packages, ai/claude-code and ai/codex: same game tools, same limits, nothing private in them.

    python ai/test_app_packages.py

The tool names come from ai/loop-tools.json, the list the game's endpoint itself answers with. The port, the time limit
and the server's name come from the loop contract (docs/epic-0-loop-contract.md), sections 7 and 8. The Codex setting
names come from OpenAI's documentation, read on 2027-01-01; the pages are named in ai/codex/README.md.
That the Codex sub-agent and skill say what the Claude Code ones say is tested in test_render_codex_package.py.
"""

import json
import re
import tomllib
import unittest
from pathlib import Path

AI = Path(__file__).resolve().parent
CLAUDE = AI / "claude-code"
CODEX = AI / "codex"
PACKAGES = (CLAUDE, CODEX)

SERVER = "hallonia"
DEFAULT_PORT = 25580
TIMEOUT_SECONDS = 90
ORDER_WORDS = {"follow", "hold", "gather", "resume", "NO_CHANGE"}
CLAUDE_TOOL_PREFIX = "mcp__plugin_hallonia_hallonia__"

# The only hosts a package may name: this computer, and public documentation.
ALLOWED_HOSTS = {"127.0.0.1", "learn.chatgpt.com", "developers.openai.com", "github.com"}
# What Codex can switch off in a sub-agent's own file (the Subagents page, "Custom agent file schema").
CODEX_AGENT_SWITCHES = {"shell_tool", "apps", "plugins", "memories", "request_permissions_tool"}
# Settings a sub-agent's file cannot change (same page): written there, they would promise a limit that is not kept.
CODEX_AGENT_IGNORED = {"sandbox_mode", "approval_policy", "model_provider", "mcp_servers"}


def read(path):
    return path.read_text(encoding="utf-8")


def read_json(path):
    return json.loads(read(path))


def read_toml(path):
    return tomllib.loads(read(path))


def game_tools():
    return [tool["name"] for tool in read_json(AI / "loop-tools.json")["tools"]]


def give_order_inputs():
    tools = {tool["name"]: tool for tool in read_json(AI / "loop-tools.json")["tools"]}
    return set(tools["give_order"]["inputSchema"]["properties"])


def front_matter(path):
    """The `name: value` lines between the two --- lines of a Markdown file."""
    head = read(path).split("---\n")[1]
    return dict(line.split(": ", 1) for line in head.splitlines() if not line.startswith("#"))


def package_files(package):
    return sorted(path for path in package.rglob("*") if path.is_file())


def relative_links(text):
    return [target for target in re.findall(r"\]\(([^)\s]+)\)", text) if not re.match(r"[a-z]+:|#", target)]


class BothPackagesTest(unittest.TestCase):
    def each_file(self):
        for package in PACKAGES:
            files = package_files(package)
            self.assertTrue(files, "%s holds no file" % package.name)
            for path in files:
                yield path, read(path)

    def test_every_relative_link_leads_to_a_file_or_folder(self):
        for path, text in self.each_file():
            for target in relative_links(text):
                self.assertTrue((path.parent / target.split("#")[0]).exists(), "%s links to %s" % (path, target))

    def test_no_address_but_this_computer_and_public_documentation(self):
        for path, text in self.each_file():
            for host in re.findall(r"https?://([^/:\s\"'`)>]+)", text):
                self.assertIn(host, ALLOWED_HOSTS, path)
            for address in re.findall(r"\b\d{1,3}(?:\.\d{1,3}){3}\b", text):
                self.assertEqual(address, "127.0.0.1", path)

    def test_no_path_of_a_person_s_own_computer(self):
        for path, text in self.each_file():
            self.assertNotRegex(text, r"(?i)[a-z]:[\\/]+users|/home/\w|/Users/\w", path)

    def test_each_has_a_readme_a_companion_skill_and_a_sub_agent_that_orders_by_the_five_words(self):
        for package in PACKAGES:
            with self.subTest(package=package.name):
                self.assertTrue((package / "README.md").is_file())
        for instructions in (sub_agent_text_claude(), sub_agent_text_codex()):
            table_words = set(re.findall(r"(?m)^\| `(\w+)` \|", instructions))
            self.assertEqual(table_words, ORDER_WORDS)

    def test_the_skill_ends_the_last_loop_s_count_before_it_starts_one_and_the_sub_agent_does_not(self):
        # Without the stop the game takes a loop started again for the one before it (loop contract, N16).
        for package in (CLAUDE / "skills", CODEX / ".agents" / "skills"):
            start = re.search(r"(?m)^\*\*To start\*\*.*$", read(package / "companion" / "SKILL.md")).group()
            with self.subTest(skill=str(package.relative_to(AI))):
                self.assertIn("`stop`", start)
                self.assertLess(start.index("`stop`"), start.index("start the `companion-minion` sub-agent"))
        for instructions in (sub_agent_text_claude(), sub_agent_text_codex()):
            self.assertNotIn("`stop`", instructions)

    def test_the_sub_agents_name_only_tools_and_inputs_the_game_has(self):
        for instructions in (sub_agent_text_claude(), sub_agent_text_codex()):
            self.assertIn("`wait_for_event`", instructions)
            self.assertIn("`give_order`", instructions)
            sent = set(re.findall(r"(?:giving (?:the|that) event's|in) `(\w+)`", instructions))
            self.assertEqual(sent, {"event_id", "word", "model"})
            self.assertLessEqual(sent, give_order_inputs())


def sub_agent_text_claude():
    return read(CLAUDE / "agents" / "companion-minion.md")


def sub_agent_text_codex():
    return read_toml(CODEX / ".codex" / "agents" / "companion-minion.toml")["developer_instructions"]


class ClaudeCodePackageTest(unittest.TestCase):
    def test_the_plugin_is_named_after_the_server_and_its_port_has_the_game_s_default(self):
        plugin = read_json(CLAUDE / ".claude-plugin" / "plugin.json")
        self.assertEqual(plugin["name"], SERVER)
        self.assertEqual(plugin["userConfig"]["port"]["default"], str(DEFAULT_PORT))

    def test_one_tool_server_on_this_computer_with_the_contract_s_time_limit_and_nothing_else(self):
        self.assertEqual(read_json(CLAUDE / ".mcp.json"), {"mcpServers": {SERVER: {
            "type": "http", "url": "http://127.0.0.1:${user_config.port}/mcp", "timeout": TIMEOUT_SECONDS * 1000}}})

    def test_the_sub_agent_has_the_game_s_tools_and_no_other(self):
        tools = front_matter(CLAUDE / "agents" / "companion-minion.md")["tools"].split(", ")
        self.assertEqual(tools, [CLAUDE_TOOL_PREFIX + name for name in game_tools()])

    def test_the_skill_is_named_after_its_folder(self):
        self.assertEqual(front_matter(CLAUDE / "skills" / "companion" / "SKILL.md")["name"], "companion")


class CodexPackageTest(unittest.TestCase):
    def setUp(self):
        self.config = read_toml(CODEX / ".codex" / "config.toml")
        self.agent = read_toml(CODEX / ".codex" / "agents" / "companion-minion.toml")

    def test_one_tool_server_on_this_computer_with_the_game_s_tools_and_no_sign_in_setting(self):
        self.assertEqual(self.config["mcp_servers"], {SERVER: {
            "url": "http://127.0.0.1:%d/mcp" % DEFAULT_PORT, "tool_timeout_sec": TIMEOUT_SECONDS,
            "enabled_tools": game_tools(), "default_tools_approval_mode": "prompt"}})

    def test_the_session_is_as_narrow_as_codex_lets_a_project_make_it(self):
        rest = {name: value for name, value in self.config.items() if name != "mcp_servers"}
        self.assertEqual(rest, {"sandbox_mode": "read-only", "approval_policy": "on-request",
                                "approvals_reviewer": "user", "web_search": "disabled",
                                "features": {"view_image": False}})

    def test_the_sub_agent_has_the_three_fields_codex_needs_and_a_model_of_its_own(self):
        for field in ("name", "description", "developer_instructions", "model", "model_reasoning_effort"):
            with self.subTest(field=field):
                self.assertTrue(self.agent[field].strip())
        self.assertEqual(self.agent["name"], "companion-minion")

    def test_the_sub_agent_has_everything_switched_off_that_its_file_can_switch_off(self):
        self.assertEqual(self.agent["features"], dict.fromkeys(CODEX_AGENT_SWITCHES, False))
        self.assertEqual(self.agent["skills"], {"include_instructions": False, "bundled": {"enabled": False}})

    def test_the_sub_agent_s_file_sets_nothing_codex_would_ignore_there(self):
        self.assertEqual(CODEX_AGENT_IGNORED & set(self.agent), set())

    def test_the_skill_is_named_after_its_folder(self):
        self.assertEqual(front_matter(CODEX / ".agents" / "skills" / "companion" / "SKILL.md")["name"], "companion")


if __name__ == "__main__":
    unittest.main()
