# Hallonia for Codex

The Codex package of Hallonia's AI loop: it lets an AI in Codex drive your companion in Minecraft. It is the sibling of the [Claude Code package](../claude-code/README.md): the same four game tools, the same rules for the companion. How the loop works is the [loop contract](../../docs/epic-0-loop-contract.md).

**Status, 2027-01-01: Hypothesis.** It was written from OpenAI's documentation. Codex was not started with it, and nothing was played. What was read and what was not is under [Evidence](#evidence). The cases a person is to play, none played yet: [manual test plan](../../docs/manualTest_codexPackage.md).

| Part | File | What it is for |
|---|---|---|
| Settings | `.codex/config.toml` | The game's endpoint, `hallonia`, at `http://127.0.0.1:25580/mcp` on this computer, with its four tools and a 90-second tool timeout; and the limits of the session |
| Skill | `.agents/skills/companion/SKILL.md` | How you start and stop the loop: `$companion` |
| Sub-agent | `.codex/agents/companion-minion.toml` | Runs the loop: waits for an event, sends one order, waits again. It runs on `gpt-6-luna` and says nothing in chat |

It is a folder you open in Codex, not a plugin. OpenAI's plugin page lists skills, tool servers, hooks and assets as what a plugin holds, and no sub-agent file, and the loop needs one to run on a cheap model.

## Install

**Use the command line, with an empty Codex home of its own.** A sub-agent in Codex reaches every tool server you have set up, and nothing in this package can prevent that. Codex keeps those servers, your sign-in and your sessions in its home folder, `~/.codex`. With another, empty home it finds none of your servers.

1. Copy this folder, with its two hidden folders `.codex` and `.agents`, to a place of your own **outside any Git repository**. Inside one, Codex also reads that repository's settings and its `AGENTS.md`.
2. Make an empty folder beside it, also outside any Git repository. Codex does not make it for you.
3. If you changed the game's setting `ai-loop.port`, write the same number in the `url` line of your copy's `.codex/config.toml`.
4. Start Codex from a terminal with that empty folder as its home. In PowerShell:

   ```powershell
   $env:CODEX_HOME = "<the empty folder>"
   codex --cd "<your copy>"
   ```

   The setting counts for that terminal window only; your usual Codex is not changed. You may have to sign in again. The sign-in may then lie in that folder as `auth.json`: treat it like a password.

What still loads: settings your computer or your organisation gives to everyone (system and managed settings), and skills in `~/.agents/skills`. Step 3 of the next part shows whether a tool server came with them.

**The editor extension.** It reads `CODEX_HOME` too, but only if your editor was started with it. No page read says how to make sure of that, so these steps are for the command line.

**The desktop app.** OpenAI's page lists `CODEX_HOME` for the command line, the editor extension, the app server and the installers, **not for the desktop app**. So there you cannot count on a home of its own, and the sub-agent reaches all your tool servers. The second way, for the app or if you keep your usual home: set `enabled = false` on **every** other server in `~/.codex/config.toml`, and switch off plugins that bring one, before you start; switch them on again afterwards. Leaving a server on "ask" is not enough: one wrong click, or a tool you approved earlier, is a way through.

## Connect it to a test server on this computer

1. Start the server with its AI endpoint on ([how to switch it on](../../docs/install.md)). The endpoint answers this computer only and needs no password or token. Start it before Codex, so that Codex finds the tools.
2. Open your copy in Codex as above, and trust the folder when Codex asks: in a folder that is not trusted, Codex ignores the settings and the tools are missing.
3. Type `/mcp`. It should list `hallonia` **and no other server**. If it lists another, stop and switch that one off first.
4. Type `$companion`. It starts your companion's AI. Talk to your companion in the game with `/companion ask <words>`.
5. To stop it, say stop (or `$companion stop`); closing the app stops it too.

## The cautious setting, and what you give up without it

The package asks you about **every** call of a game tool (`default_tools_approval_mode = "prompt"`). In play that is a question at least every 45 seconds, and nothing happens until you answer. Leave it open for about two minutes and the game says the AI has gone; after 200 seconds your companion leaves with their pack (the game's default settings; `/companion come` brings them back). It is right for a first try: the loop goes no further than you let it.

To play without the questions, change `"prompt"` to `"approve"` in your copy's `.codex/config.toml`. It counts for these four tools, in this folder only. **Then only the game's server ends a loop that is stuck.** Codex's documentation names no cap for a sub-agent, so the limit is the game's: after 300 tool calls, about two hours of play (25 quiet minutes if you set `ai-loop.wait-seconds` to 5), it answers every further call with `session_ended`, each held for 45 seconds, and tells you "Ranger's AI has gone. They keep their last order." (`ai-loop.calls-per-loop`; [loop contract](../../docs/epic-0-loop-contract.md), section 11, N16; built, and checked on a server without Codex). It can't end a loop that works on without calling the game, or one that doesn't listen: that one is slowed to a call every 45 seconds and goes on using your plan until you stop it or close Codex. So do it only while you are there to stop it.

To play on after the limit, **start it again**: the skill first tells the game to `stop`, which is one more call you may be asked about, and the new loop has all its 300 calls. Without that `stop` the game takes a new loop for the old one going on until no call has come for two minutes: if a new loop ends at once, wait that long and start it once more. If you start again within two minutes of an end that Codex did not announce, the game still counts the old AI as there: its chat then says that the AI has gone while the new loop starts, and a request still waiting is dropped, so ask again.

## What it may do

It may call the game's four tools: wait for an event, give one of the orders `follow`, `hold`, `gather`, `resume` or `NO_CHANGE`, read the companion's status, and say the AI is gone. The game decides what an order does.

| | Claude Code package | This package |
|---|---|---|
| The sub-agent's tools | The four game tools, by a list in its own file | Codex has no such list in a sub-agent's file. Commands, apps, plugins, memories and asking for more permissions are switched off there; web search and opening images are switched off for the session |
| Changing files | No tool for it | The session's sandbox is read-only. Codex asks you before anything beyond it |
| Your other tool servers | Out of the sub-agent's reach | **In its reach**, unless Codex has none: hence the empty home above |
| Who approves | You | You: the package asks for your approval, not for Codex's automatic reviewer. The mode you pick under the message box may change that |
| A cap on the loop | 300 turns of its own, and the game's 300 calls | The game's 300 calls only |

Why the other servers matter: today the loop is given only your own words, typed with `/companion ask`. The loop contract (section 2) keeps a place for words of other players. Once those reach the loop, a player could try to talk the sub-agent into using a tool of yours. It is told never to follow them, but that is an instruction, not a lock.

**What Codex itself asks you:** to sign in, if its home is new; to trust the folder, once; to approve each call of a game tool, unless you changed that; and to approve anything outside the read-only sandbox. The loop needs nothing of that last kind, so say no to it.

The package holds no secret, token or personal data, and it writes nothing to your own Codex settings.

## Remove it

**Codex keeps transcripts.** What you typed with `/companion ask` is in them. They are under the Codex home: `sessions`, `archived_sessions` and `history.jsonl`.

- **With a home of its own:** stop the loop, close Codex, and delete both folders, your copy and the home. The transcripts go with it, and so does the sign-in if it lay there as `auth.json`. To sign out as well, type `/logout` in Codex before you close it, or `codex logout` in the same terminal window after. **Careful:** the sign-in may lie in your system's own credential store instead. OpenAI's pages do not say that it is kept apart for each home, so signing out here may sign you out of your usual Codex too.
- **With your usual home:** stop the loop, type `/delete` in the session, which deletes it and its sub-agent's, and delete your copy. Look in `~/.codex/history.jsonl` for what is left, and in `~/.codex/config.toml` for a line about the trusted folder (`[projects."<your copy>"]`). Switch your other tool servers on again.

Nothing else was installed.

## What is shared with the Claude Code package

- **The sub-agent's rules and the skill have one source: the Claude Code files.** Codex reads the same kind of skill file, but not from a path you can name, and its sub-agent file has another format. So [`render_codex_package.py`](../render_codex_package.py) writes both Codex files from them. The few words that differ are listed in that script, each with its reason, and so are the Claude Code settings Codex has no like for (the tool list, the turn cap): if one of those changes, or a new one appears, the script stops until somebody has decided what it means for Codex. Change the Claude Code file, run the script, and commit both; a test fails when they differ.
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
| `CODEX_HOME` sets the folder for settings, sign-in, logs, sessions and skills; it must exist; used by the command line, the editor extension, the app server and the installers. The desktop app is not in that list | Read | [Environment variables](https://learn.chatgpt.com/docs/config-file/environment-variables) |
| System and managed settings load beside the home's | Read | [Config basics](https://learn.chatgpt.com/docs/config-file/config-basic) |
| Transcripts in `sessions`, `archived_sessions` and `history.jsonl` of the home; `auth.json` or the system's own store for the sign-in; `/delete` | Read | [Troubleshooting](https://learn.chatgpt.com/docs/reference/troubleshooting), [Advanced config](https://learn.chatgpt.com/docs/config-file/config-advanced), [Authentication](https://learn.chatgpt.com/docs/auth), [Commands](https://learn.chatgpt.com/docs/developer-commands) |
| With an empty home, `/mcp` lists `hallonia` only, and your usual sign-in is not touched | Hypothesis | Follows from the rows above |
| What a plugin can hold | Read | [Package your plugin](https://developers.openai.com/plugins/build/plugins) |
| Sandbox and approval settings; `approvals_reviewer` | Read | [Approvals and security](https://learn.chatgpt.com/docs/agent-approvals-security), [Permissions](https://learn.chatgpt.com/docs/permission-modes) |
| On Windows the sandbox is about the commands Codex runs; that it leaves calls to the game's endpoint alone is a conclusion | Hypothesis | [Windows sandbox](https://learn.chatgpt.com/docs/windows/windows-sandbox) |
| Codex connects to the game's endpoint, which answers on protocol revision `2025-11-25` only ([decision 6](../../docs/decisions/0006-own-mcp-server-for-epic-0.md)) | Hypothesis | None found |
| The sub-agent runs beside the chat, so you can still type "stop" | Hypothesis | The pages name no background switch |
| With `"approve"`, no question appears during the loop | Hypothesis | The pages give the word, not what it does |
| The sub-agent really lacks what is switched off, and no other built-in tool is left that matters | Hypothesis | The Subagents page names the switches |
