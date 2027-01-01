# Hallonia for Claude Code

The Claude Code package of Hallonia's AI loop: it lets an AI in Claude Code drive your companion in Minecraft. How the loop works is the [loop contract](../../docs/epic-0-loop-contract.md).

| Part | File | What it is for |
|---|---|---|
| Manifest | `.claude-plugin/plugin.json` | The plugin `hallonia`, and its one setting: the port |
| Tool server | `.mcp.json` | The game's endpoint, `hallonia`, at `http://127.0.0.1:<port>/mcp` on this machine, with a 90-second tool timeout |
| Skill | `skills/companion/SKILL.md` | How you start and stop the loop: `/hallonia:companion` |
| Sub-agent | `agents/companion-minion.md` | Runs the loop: waits for an event, sends one order, waits again. It runs on the cheapest model tier (`claude-haiku-5-5`) and says nothing in chat |

## Before you start

- The game must run Hallonia with its AI endpoint on, on this machine. The endpoint answers this machine only and needs no password or token.
- **Approve the tools once.** Add this allow rule to your own Claude Code settings (`~/.claude/settings.json`, under `permissions.allow`):

  ```json
  "mcp__plugin_hallonia_hallonia__*"
  ```

  With it, the loop runs without asking you to approve each call. The package does not write it for you: it writes nothing to your settings.

- **The port.** The plugin's `port` setting is 25580 unless you change it. It must match the game's setting `ai-loop.port`.

## Try it

Until it is offered through a plugin marketplace (Epic 5), load it for a session from this folder:

```
claude --plugin-dir <path to this folder>
```

Then run `/hallonia:companion`. It starts your companion's AI in the background. Talk to your companion in the game with `/companion ask <words>`. To stop it, say stop (or run `/hallonia:companion stop`); closing the app stops it too.

## How long one start lasts

The game's server ends every AI app's loop after 300 tool calls (`ai-loop.calls-per-loop`; [loop contract](../../docs/epic-0-loop-contract.md), section 11, N16). This package has a limit of its own, which comes first at the game's default setting. The sub-agent has a cap of **300 turns** (`maxTurns` in its file), so a loop that goes wrong cannot run on for ever. One turn is one tool call. That was measured once with Claude Code 2.1.335 against a stand-in that answers every wait with "nothing yet" at once: one start made **300 tool calls** (299 waits and one status read) before the cap ended it. In an hour of play:

| What | Calls in an hour |
|---|---|
| Waits that end with "nothing yet": at most one every 45 seconds, 3,600 / 45 | 80 |
| A request every 2 to 3 minutes: one wait that returns it, one order | 2 × 20 to 30 = 40 to 60 |
| Other events (an errand finished, a nudge after 5 quiet minutes): one wait, one `NO_CHANGE`, at a generous 10 an hour | 20 |
| Total | 140 to 160 |

The estimate assumes one wait at a time and the game's default settings `ai-loop.wait-seconds` (45) and `ai-loop.nudge-minutes` (5); shorter settings (the server accepts 5 to 45 seconds and 1 to 60 minutes) use the turn budget faster: at 5 seconds a wait, 300 quiet calls last 25 minutes. So one start lasts 300 / 160 to 300 / 140, about 1.9 to 2.1 hours at that pace, enough for the hour with room to spare. When the cap is reached the loop ends: Claude says so in one line and that `/hallonia:companion` starts it again, and the game tells you "Ranger's AI has gone. They keep their last order." (the server counts `ai-loop.gone-after-seconds` from the loop's last wait call; with its default of 120, that is within about two minutes after the loop ends). Your companion keeps working on their last order only for a short while: this cap ends the loop in silence, as closing the app does, so 200 seconds after the loop's last call (`ai-loop.leave-after-seconds`) they leave with their pack. Starting the loop again brings them back, and so does `/companion come`.

**You can start it again at once.** The skill first tells the game to `stop`, and the new loop has all its 300 calls. Without that `stop` the game's server takes a new loop for the old one going on, with the calls it has left, until no call has come for two minutes (`ai-loop.gone-after-seconds`): if a new loop ends at once, wait that long and start it once more. If you start again within two minutes of an end that Claude did not announce, the game still counts the old AI as there: its chat then says that the AI has gone while the new loop starts, and a request still waiting is dropped, so ask again.

## What it does not do

- It holds no secret, token or personal data.
- It writes nothing to your settings and installs nothing else.
- Its sub-agent says nothing to you in chat: in Minion mode the companion only takes orders. It acts only on your requests: when the game tells it an errand finished or nudges it after a quiet spell, it answers that nothing changes.

## Checks

`claude plugin validate <path to this folder>` passes, with no error and no warning on the plugin itself. It also runs checks for a listing in a plugin directory, which warn about a missing icon, a missing privacy policy address and no marketplace install line. Those are for a listing, which Epic 0 does not do.
