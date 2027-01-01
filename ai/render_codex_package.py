"""Writes the Codex package's sub-agent and skill from the Claude Code package's, so the two cannot drift apart.

The Claude Code files are the one source of what the companion's AI is told. Codex keeps the same two things in other
places and, for the sub-agent, in another format (TOML), and a few words name the app itself. Those words are the
CHANGES below, each with its reason; the rest of the text is carried over as it is. The settings above the text that
Codex has no like for are in AGENT_SETTINGS_KNOWN: a new value there, or a setting this script does not know, stops it,
so that no limit of the Claude Code package is dropped unseen. The tests check that the committed Codex files are this
script's output.

    python render_codex_package.py            writes the two files
    python render_codex_package.py --check    exits 1 if a committed file differs
"""

import argparse
import json
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
CLAUDE_FOLDER = "ai/claude-code"
AGENT_SOURCE = HERE / "claude-code" / "agents" / "companion-minion.md"
SKILL_SOURCE = HERE / "claude-code" / "skills" / "companion" / "SKILL.md"
AGENT_TARGET = HERE / "codex" / ".codex" / "agents" / "companion-minion.toml"
SKILL_TARGET = HERE / "codex" / ".agents" / "skills" / "companion" / "SKILL.md"

CLAUDE_MODEL = "claude-haiku-5-5"
CODEX_MODEL = "gpt-6-luna"
# OpenAI's Subagents page: "If you select GPT-6 Luna explicitly, start with `high`."
CODEX_EFFORT = "high"

# Each change: the words in the Claude Code file, the words for Codex. All of them must still be in the source.
AGENT_CHANGES = (
    # The model the sub-agent is, which it writes into every order.
    (CLAUDE_MODEL, CODEX_MODEL),
)
SKILL_CHANGES = (
    # Codex starts a skill with $ and its name; this package is a folder, not a plugin, so the name has no prefix.
    ("/hallonia:companion", "$companion"),
    # OpenAI's pages name no background switch for a sub-agent, and say Codex waits for results: so it is told not to.
    ("sub-agent of this plugin **in the background**",
     "sub-agent **in the background**, without waiting for it to finish"),
    # Codex has no turn limit for a sub-agent.
    ("or it reached its turn limit. If the game ended the session or it reached its turn limit, say",
     "or it ended for another reason. If the game ended the session or it ended for another reason, say"),
    ("a sub-agent that reached its turn limit", "a sub-agent that ended"),
)

# Settings carried over as they are.
CARRIED_OVER = ("name", "description")
# The sub-agent's settings that are not carried over: the value this package was made for, and where Codex stands.
AGENT_SETTINGS_KNOWN = {
    "model": (CLAUDE_MODEL, "the Codex model is CODEX_MODEL in this script"),
    "tools": (", ".join("mcp__plugin_hallonia_hallonia__" + tool
                        for tool in ("wait_for_event", "give_order", "get_status", "stop")),
              "Codex takes the tools from enabled_tools in ai/codex/.codex/config.toml, for the whole session"),
    "maxTurns": ("300", "Codex has no turn limit for a sub-agent, only the game's own limit of calls; ai/codex/README.md tells the "
                        "owner so"),
}

WRITTEN_BY = "# Written by ai/render_codex_package.py from %s/%s. Change that file, then run the script."

AGENT_FORM = """%(written_by)s

name = %(name)s
description = %(description)s

# The model OpenAI's Subagents page names for "lighter, lower-cost work".
model = "%(model)s"
model_reasoning_effort = "%(effort)s"

developer_instructions = '''
%(rules)s'''

# All that a sub-agent's own file can switch off. The sandbox, the approvals and the tool servers are the session's:
# see ../config.toml.
[features]
shell_tool = false
apps = false
plugins = false
memories = false
request_permissions_tool = false

[skills]
include_instructions = false

[skills.bundled]
enabled = false
"""


def split_front_matter(text):
    """The `name: value` lines between the two --- lines, as a dict, and the text after them."""
    _, head, body = text.split("---\n", 2)
    fields = {}
    for line in head.splitlines():
        name, colon, value = line.partition(": ")
        if not colon or name != name.strip():
            raise ValueError("a front matter line is no `name: value`: %r" % line)
        fields[name] = value
    return fields, body.lstrip("\n")


def refuse_unseen_settings(fields, known):
    """Stops when a setting is new to this script, or when one that is not carried over is gone or has a new value."""
    for name in fields:
        if name not in CARRIED_OVER and name not in known:
            raise ValueError("the source has the setting %s, which this script does not know: decide what it is in "
                             "Codex first" % name)
    for name, (value, in_codex) in known.items():
        if fields.get(name) != value:
            raise ValueError("the source's %s is no longer %r: %s. Decide what the change means there, then change "
                             "AGENT_SETTINGS_KNOWN" % (name, value, in_codex))


def change(text, changes):
    for old, new in changes:
        if old not in text:
            raise ValueError("a change for Codex is no longer in the source: %r" % old)
        text = text.replace(old, new)
    return text


def render_agent(source):
    fields, body = split_front_matter(source)
    refuse_unseen_settings(fields, AGENT_SETTINGS_KNOWN)
    rules = change(body, AGENT_CHANGES)
    if "'''" in rules:
        raise ValueError("the rules hold ''', which would end the TOML string early")
    return AGENT_FORM % {
        "written_by": WRITTEN_BY % (CLAUDE_FOLDER, "agents/companion-minion.md"),
        # A JSON string is a TOML basic string too.
        "name": json.dumps(fields["name"]),
        "description": json.dumps(fields["description"]),
        "model": CODEX_MODEL,
        "effort": CODEX_EFFORT,
        "rules": rules,
    }


def render_skill(source):
    refuse_unseen_settings(split_front_matter(source)[0], {})
    written_by = WRITTEN_BY % (CLAUDE_FOLDER, "skills/companion/SKILL.md")
    return change(source, SKILL_CHANGES).replace("---\n", "---\n%s\n" % written_by, 1)


def rendered():
    """Each file of the Codex package this script writes, with the text it should hold."""
    return {
        AGENT_TARGET: render_agent(AGENT_SOURCE.read_text(encoding="utf-8")),
        SKILL_TARGET: render_skill(SKILL_SOURCE.read_text(encoding="utf-8")),
    }


def main(arguments=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--check", action="store_true", help="exit 1 if a committed file differs")
    options = parser.parse_args(arguments)
    drifted = 0
    for path, text in rendered().items():
        if not options.check:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8", newline="\n")
        elif not path.is_file() or path.read_text(encoding="utf-8") != text:
            print("%s is not the render of its source: run ai/render_codex_package.py" % path.name, file=sys.stderr)
            drifted = 1
    return drifted


if __name__ == "__main__":
    sys.exit(main())
