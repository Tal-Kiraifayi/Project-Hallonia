# Hallonia for Codex

The Codex package of Hallonia's AI loop: it lets an AI in Codex drive your companion in Minecraft. It is the sibling of the [Claude Code package](../claude-code/README.md): the same four game tools, the same rules for the companion. How the loop works is the [loop contract](../../docs/epic-0-loop-contract.md).

**Status, 2027-01-01: Hypothesis.** It was written from OpenAI's documentation. Codex was not started with it, and nothing was played. What was read and what was not is under [Evidence](#evidence).

| Part | File | What it is for |
|---|---|---|
| Settings | `.codex/config.toml` | The game's endpoint, `hallonia`, at `http://127.0.0.1:25580/mcp` on this computer, with its four tools and a 90-second tool timeout; and the limits of the session |
| Skill | `.agents/skills/companion/SKILL.md` | How you start and stop the loop: `$companion` |
| Sub-agent | `.codex/agents/companion-minion.toml` | Runs the loop: waits for an event, sends one order, waits again. It runs on `gpt-6-luna` and says nothing in chat |

It is a folder you open in Codex, not a plugin. OpenAI's plugin page lists skills, tool servers, hooks and assets as what a plugin holds, and no sub-agent file, and the loop needs one to run on a cheap model.

## Install

1. Copy this folder, with its two hidden folders `.codex` and `.agents`, to a place of your own **outside any Git repository**. Inside one, Codex also reads that repository's settings and its `AGENTS.md`.
2. Approve the tools once, if you want the loop to run without asking you about each call. In your copy's `.codex/config.toml`, change

   ```toml
   default_tools_approval_mode = "prompt"
   ```

   to `"approve"`. It counts for these four tools, in this folder only. The package ships with `"prompt"`, because that choice is yours; with it, Codex asks you at least every 45 seconds.
3. If you changed the game's setting `ai-loop.port`, write the same number in the `url` line of that file.

## Connect it to a test server on this computer

1. Start the server with its AI endpoint on ([how to switch it on](../../docs/install.md)). The endpoint answers this computer only and needs no password or token. Start it before Codex, so that Codex finds the tools.
2. Open your copy in Codex: as a project in the desktop app, or with `codex --cd <your copy>`. Trust the folder when Codex asks: in a folder that is not trusted, Codex ignores the settings and the tools are missing.
3. Type `/mcp`. It should list `hallonia`.
4. Type `$companion`. It starts your companion's AI. Talk to your companion in the game with `/companion ask <words>`.
5. To stop it, say stop (or `$companion stop`); closing the app stops it too.

**Stop it yourself when you stop playing.** The Claude Code sub-agent ends after 300 turns. Codex's documentation names no such cap for a sub-agent, so here nothing ends a loop that goes wrong, and it uses your plan until you stop it.

## What it may do

It may call the game's four tools: wait for an event, give one of the orders `follow`, `hold`, `gather`, `resume` or `NO_CHANGE`, read the companion's status, and say the AI is gone. The game decides what an order does.

| | Claude Code package | This package |
|---|---|---|
| The sub-agent's tools | The four game tools, by a list in its own file | Codex has no such list in a sub-agent's file. Commands, apps, plugins, memories and asking for more permissions are switched off there; web search and opening images are switched off for the session |
| Changing files | No tool for it | The session's sandbox is read-only. Codex asks you before anything beyond it |
| Your other tool servers | Out of the sub-agent's reach | **In its reach.** A sub-agent takes over every tool server of your own Codex settings, and its file cannot refuse them |
| Who approves | You | You: the package asks for your approval, not for Codex's automatic reviewer. The mode you pick under the message box may change that |

So with tool servers of your own in `~/.codex/config.toml`, this package is wider than the Claude Code one. The sub-agent reads words other players typed; it is told never to follow them, but that is an instruction, not a lock. Before you start, set `enabled = false` on each of your other servers, or leave them on "ask".

**What Codex itself asks you:** to trust the folder, once; to approve each call of a game tool, unless you changed step 2; and to approve anything outside the read-only sandbox. The loop needs nothing of that last kind, so say no to it.

It holds no secret, token or personal data, and it writes nothing to your own Codex settings.

## Remove it

Stop the loop, close the session and delete your copy. Codex may keep a line for the trusted folder in `~/.codex/config.toml` (`[projects."<your copy>"]`); you can delete that too. Nothing else was installed.

## What is shared with the Claude Code package

- **The sub-agent's rules and the skill have one source: the Claude Code files.** Codex reads the same kind of skill file, but not from a path you can name, and its sub-agent file has another format. So [`render_codex_package.py`](../render_codex_package.py) writes both Codex files from them. The few words that differ are listed in that script, each with its reason. Change the Claude Code file, run the script, and commit both; a test fails when they differ.
- **The tool list has one source:** [`loop-tools.json`](../loop-tools.json), which the game's endpoint answers with. The tests compare both packages with it.

```
python ai/test_app_packages.py
python ai/test_render_codex_package.py
```

Both run on every change. By hand on 2027-01-01, `config.toml` and the sub-agent file (without `name` and `description`, which the schema does not cover) passed OpenAI's [published schema](https://learn.chatgpt.com/docs/config-schema.json); a made-up setting failed it.

## Evidence

Read on 2027-01-01. The pages carry no date of their own; the newest Codex version in OpenAI's [changelog](https://learn.chatgpt.com/docs/changelog) that day was CLI 0.180.0, of 2026-12-23.

| What the package rests on | Label | Page |
|---|---|---|
| A tool server by `url`; `tool_timeout_sec` (60 by default), `enabled_tools`, `default_tools_approval_mode` with `auto`, `prompt`, `writes`, `approve`; an example on plain http at `localhost` | Read | [MCP](https://learn.chatgpt.com/docs/extend/mcp) |
| `.codex/config.toml` in a folder counts only when the folder is trusted, and wins over your own settings | Read | [Config basics](https://learn.chatgpt.com/docs/config-file/config-basic), [Advanced config](https://learn.chatgpt.com/docs/config-file/config-advanced) |
| A sub-agent file in `.codex/agents/`, its fields and switches; it takes over the session's sandbox, approvals and tool servers; `gpt-6-luna` for lower-cost work, started at effort `high` | Read | [Subagents](https://learn.chatgpt.com/docs/agent-configuration/subagents) |
| Skills in `.agents/skills` of the folder you start in; started with `$` and the name | Read | [Build skills](https://learn.chatgpt.com/docs/build-skills) |
| What a plugin can hold | Read | [Package your plugin](https://developers.openai.com/plugins/build/plugins) |
| Sandbox and approval settings; `approvals_reviewer` | Read | [Approvals and security](https://learn.chatgpt.com/docs/agent-approvals-security), [Permissions](https://learn.chatgpt.com/docs/permission-modes) |
| On Windows the sandbox is about the commands Codex runs; that it leaves calls to the game's endpoint alone is a conclusion | Hypothesis | [Windows sandbox](https://learn.chatgpt.com/docs/windows/windows-sandbox) |
| Codex connects to the game's endpoint, which answers on protocol revision `2025-11-25` only ([decision 6](../../docs/decisions/0006-own-mcp-server-for-epic-0.md)) | Hypothesis | None found |
| The sub-agent runs beside the chat, so you can still type "stop" | Hypothesis | The pages name no background switch |
| With `"approve"`, no question appears during the loop | Hypothesis | The pages give the word, not what it does |
| The sub-agent really lacks what is switched off, and no other built-in tool is left that matters | Hypothesis | The Subagents page names the switches |
