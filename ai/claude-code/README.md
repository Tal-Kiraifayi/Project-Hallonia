# Hallonia for Claude Code

The Claude Code package of Hallonia's AI loop: it lets an AI in Claude Code drive your companion in Minecraft. How the loop works is the [loop contract](../../docs/epic-0-loop-contract.md).

| Part | File | What it is for |
|---|---|---|
| Manifest | `.claude-plugin/plugin.json` | The plugin `hallonia`, and its one setting: the port |
| Tool server | `.mcp.json` | The game's endpoint, `hallonia`, at `http://127.0.0.1:<port>/mcp` on this machine, with a 90-second tool timeout |
| Skill | `skills/start-companion-loop/SKILL.md` | Starts the loop |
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

Then ask Claude to start the companion loop, or run the skill `/hallonia:start-companion-loop`. Talk to your companion in the game with `/companion ask <words>`.

## What it does not do

- It holds no secret, token or personal data.
- It writes nothing to your settings and installs nothing else.
- Its sub-agent says nothing to you in chat: in Minion mode the companion only takes orders.

## Checks

`claude plugin validate <path to this folder>` passes. Its warnings about an icon and a privacy policy URL are for a listing in a plugin directory, which Epic 0 does not do.
