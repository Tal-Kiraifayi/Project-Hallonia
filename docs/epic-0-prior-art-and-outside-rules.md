# Epic 0: prior art and outside rules

Status: **Proposed**.

This document holds the findings of feature F0.1 of the [Epic 0 design](epic-0-proof-of-direction.md): story S0.1.1 (prior art) and story S0.1.2 (outside rules). The design was read at commit `8865243`, and the line numbers quoted here are that commit's.

How to read it:

- Every finding was read at its primary source on 2026-12-07 (UTC). Each carries one mark: **Verified** (read at the primary source), **Not verified** (not read, or not settled, with what was tried) or **Conflicting** (two sources disagree; both are given, neither is chosen).
- Where a table has a "Mark / read" column, the date is the date read.
- Nothing was installed, downloaded, signed up for or run.
- This document states what sources say. It gives no legal opinion and no recommendation, apart from section 2 criterion 2 (marked Proposed) and the "what it means" column of section 1, which are the results the findings support.

## 1. Blockers first, and what touches F0.2

This section answers S0.1.2 criterion 6: "Anything that would block F0.2, or change a limit or open point of F0.2 in this file, is listed first, with the line of this file it touches".

**Blockers found: none.** No project already built and no outside rule read stops F0.2 as designed. Eight findings (findings 2 and 4 each in two rows) touch a limit, an open point or a criterion of F0.2. Each is listed with the line it touches. None of them is decided here: each goes to the design's owner.

Line numbers are those of the design at commit `8865243`. The findings are set out with their links in section 2 (findings 5 and 8 in the prior art; finding 3 in "The official MCP Java SDK and the MCP specification") and in section 3 (findings 1, 2a, 2b, 4a, 4b and 6 in criteria 2, 3 and 4; finding 7 in criterion 5).

| # | Finding | Mark | Touches in the design | What it means for that line |
|---|---|---|---|---|
| 1 | A Claude Code plugin cannot ship permission rules that pre-approve its own tools for a session. The user's or the project's settings must hold an allow rule of the form `mcp__plugin_<plugin>_<server>__*`. A project-level allow rule applies only after the workspace trust dialog is accepted. A plugin skill's `allowed-tools` grant lasts for one invocation only | Verified | F0.2 limits, "The owner approves the tools once, and is not asked again during play" (line 130); section 3, "Marketplace install" (line 44); S0.2.0 criterion 7, "the MCP server and plugin names as the app's allow rule needs them" (line 168) | The limit holds. "Approves once" is done by one allow rule in the owner's or the project's settings, not by the plugin. The open conflict on `AI-09` at the top of the requirements closes: the proposal's section 5.1 is right |
| 2a | Codex: the vendor's documentation shows a plain `http://` tool server on the local machine (`url = "http://localhost:3000/mcp"`) | Verified | S0.2.0 criterion 7 (line 168) | Settled for Codex |
| 2b | Claude Code: the vendor's documentation does not settle it for a server a user or a plugin adds: every example uses `https`, and no sentence requires it there. For an entry delivered through managed settings the managed MCP page says the `url` is an `https://` URL and that Claude Code "refuses a plain `http://` URL", including one that points at `localhost`. Two of the reviewed projects (Blockpal AI and MMCP) document a `claude mcp add --transport http` command with a loopback address; that is other projects' documentation, not the vendor's | Not verified | S0.2.0 criterion 7, "the answer on plain `http://` if F0.1 passed it on" (line 168) | Passed to the contract spike as a question, with the hands-on checklist in section 3, criterion 3. The managed-entry rule is a reason to try it early: a refusal would change the answer on the bridge (finding 5) |
| 3 | The MCP specification (revision 2026-07-28, Streamable HTTP transport): a server MUST validate the `Origin` header and answer an invalid one with 403; when running locally it SHOULD bind to 127.0.0.1 only; it SHOULD authenticate every connection. The official Java SDK has Origin and Host validation off by default | Verified | S0.2.1 criterion 4, "The endpoint is bound to the loopback addresses the contract names and to no other" (line 181); S0.2.0 criterion 7 (line 168) | The design covers binding. It does not mention Origin validation, or whether a token is used on a loopback endpoint. Both are open for the contract |
| 4a | Claude Code, time limits on a tool call to an HTTP server, from the documentation: a per-server `timeout` (milliseconds) is a hard limit that progress notifications do not extend; with no timeout set, the limit is `MCP_TOOL_TIMEOUT`, about 28 hours when that is unset; a per-request timer to the first response byte is at least 60 seconds; a call with no response and no progress is cut after an idle window of 5 minutes for an HTTP server and 30 minutes for a stdio server; a main-conversation call that runs past two minutes is moved to a background task. The proposal's provider table says of Claude Code "Silent calls are cut at 30 minutes": that is the documentation's value for a stdio server, not for an HTTP one | Conflicting | Open point (j), "45 seconds, in settings; the app's tool timeout at least twice that" (line 154); F0.2 limits, the wait tool row (line 129); S0.2.0 criterion 8 (line 169) | 45 seconds fits under every limit read. "At least twice that" is a per-server `timeout` of 90000 or more. Which idle window applies depends on the transport the contract chooses |
| 4b | Codex: `tool_timeout_sec` defaults to 60 in the vendor's documentation | Verified | Open point (j) (line 154); S0.2.0 criterion 8 (line 169) | The default is below "at least twice 45 seconds", so it has to be set to 90 or more |
| 5 | The reviewed projects that serve MCP over HTTP from inside the game (Numen for an outside AI, Blockpal AI, MMCP) need no bridge process for Claude Code. A bridge appears only for a client that speaks stdio only (Claude Desktop), or where the tool server is itself a separate process (the Mineflayer project, mcpfabric) | Verified | S0.2.0 criterion 7, "whether a bridge process is part of the proof (`T-03`)" (line 168) | An input to that question, not an answer: finding 2b has to be settled hands-on first, and the managed-entry rule there points the other way |
| 6 | Usage terms. Anthropic: plan limits "assume ordinary, individual usage of Claude Code and the Agent SDK"; "ordinary" is not defined; the consumer terms bar access "through automated or non-human means" except with an API key or where explicitly permitted; sub-agent requests count toward the same limits. OpenAI: programmatic and CI use is steered to API keys; a plan's allowance has weekly limits and, on the Plus and Standard Business plans, a five-hour window; Pro plans have no five-hour limit. No text read caps how long an interactive session may loop | Verified | F0.2 limits, "The game never starts an AI program" (line 127); open point (h), the hour (line 151); S0.2.5 criterion 3 (line 223); F0.6 (line 318) | No change. The first limit is what keeps the loop inside a session the owner started and is present in. Whether an hour-long loop is "ordinary" is not answered by the text: a risk for the owner at the gate (F0.7), stated here and not judged |
| 7 | Minecraft: Java Edition shipped 4 game drops and 2 hotfixes in the 12 months to 2026-12-07, about one drop every 84 to 91 days. 26.4 is at release-candidate stage in the official version manifest | Verified | S0.2.5 criterion 6, "Hours to move to the next Minecraft release" (line 226) | A release is likely to land during the epic, so this measure is likely to be taken |
| 8 | MMCP, the one reviewed Paper plugin that connects an AI to a body, drives a Citizens player NPC and reaches into the game's own classes by reflection for using items. RPP, the other reviewed Paper plugin with a body, publishes no source, so what it uses is not known | Verified | S0.2.5 criterion 5, "Paper internals used (target 0)" (line 225) | A data point for the target, not a change: the one prior art whose source could be read did not reach zero |

Findings that do not touch F0.2 but need an owner outside this feature:

| # | Finding | Mark | Where it belongs |
|---|---|---|---|
| 9 | The Minecraft usage guidelines list as essential a prominent disclaimer ("NOT AN OFFICIAL MINECRAFT [PRODUCT]. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT"), contact details for whoever is responsible, and that "Minecraft" is not the dominant part of a name | Verified | The README and any listing; the open decision on the product name (requirements section 12, item 11) |
| 10 | The EULA and the usage guidelines say nothing about NPCs, bots, automation or AI, and nothing on whether an entity that is not an account may wear a player skin. The usage guidelines say that what they do not cover Mojang probably does not want, and that permissions "may be revoked at any time"; the EULA says Mojang may withdraw them "at any time without notice" | Verified | Requirements section 8: the item "The full Minecraft EULA and usage guidelines" is read; the silence is the finding |
| 11 | Numen removed its Paper build on 2026-11-25. Its decision record gives the reason as the server-only rule making everything that touches people hard on Paper (items, screens, rendering, storage), not the body. The record is in Chinese; the wording here is a translation | Verified | The proposal's main risks: the same server-only rule binds Hallonia in later epics |

Findings 9 and 10 are in section 3, criterion 1. Finding 11 is in section 2, "Numen: why it left Paper".

## 2. S0.1.1 Prior art

### S0.1.1, criterion 1

"Numen, Blockpal AI, RPP (proposal spike 10) and `yuniko-software/minecraft-mcp-server` (requirements 7.5) are each described: what it does, how it connects an AI to the game, its licence as its repository states it"

Proof named in the design: Review. Each project below has its fields in a table. The "Source" column names the repository and file, or the page.

#### Numen

Repository: https://github.com/Dwinovo/minecraft-numen (default branch `1.21.1`). Other repositories under the same name were seen and are not the match: `Dwinovo/numen-mcp` (MIT, archived), `Dwinovo/numen-api` (LGPL-3.0, archived, merged into the main repository), `Dwinovo/numen-pathfinding-benchmark` (a dataset) and `Haruka06317/numen-compat` (an "unofficial" compatibility plugin). Only `minecraft-numen` matches an AI-driven Minecraft companion over MCP.

| Field | Finding | Mark / read | Source |
|---|---|---|---|
| What it does | A mod described as "Your personal agent in Minecraft": an agent that explores, decides and acts. The player picks a model provider and enters their own API key (OpenAI and Anthropic API protocols), or lets an external agent drive it ("External Brain"). The model writes Lua programs that run in a sandbox over atomic actions (perception, movement, digging, building, interaction); other mods add Lua APIs through plugins | Verified / 2026-12-07 | https://github.com/Dwinovo/minecraft-numen, file `README_EN.md` |
| Protocol to the AI app | MCP over HTTP. The repository has its own MCP implementation (module `mcp/`: Streamable HTTP server, bearer token, OAuth client code; decision record control/0019, "own MCP implementation") | Verified / 2026-12-07 | https://github.com/Dwinovo/minecraft-numen, module `mcp/` and decision record control/0019 |
| MCP endpoint address | The main repository's `McpConfig.java` sets the defaults: host `127.0.0.1` (loopback) and port 8765. The path `/mcp` appears only in the archived `numen-mcp` listing and was not confirmed in the main repository | Verified / 2026-12-07 | https://github.com/Dwinovo/minecraft-numen, file `mcp/src/main/java/com/dwinovo/numen/mcp/server/McpConfig.java` |
| Where it runs | The brain (loop, model calls, the external-brain MCP entrance) runs on the owner's game client. The body runs on the server. Between them a JSON-RPC link runs over Minecraft's own connection (a custom packet), with no extra port. For multiplayer the README says it is "installed on both sides". Decision record runtime/0008, dated 2026-11-25, supersedes earlier records | Verified / 2026-12-07 | https://github.com/Dwinovo/minecraft-numen, decision record runtime/0008; `README_EN.md` |
| Older text that differs | The README of the archived `numen-api` subtree says the MCP endpoint is hosted by the server. The later dated record moved it to the owner's client. The later record and `README_EN.md` are taken as current | Verified / 2026-12-07 | https://github.com/Dwinovo/minecraft-numen, file `numen-api/README_EN.md`; decision record runtime/0008 |
| Body | A server-side fake player (`ServerPlayer`), "same kind as Carpet's fake player", with no real network channel. Not a mannequin and not a Mineflayer bot (the record says Mineflayer was considered and rejected) | Verified / 2026-12-07 | https://github.com/Dwinovo/minecraft-numen, decision record body/0001 |
| Platforms and versions | Fabric and NeoForge (Forge on 1.20.1 to 1.20.4). The README table gives 1.20.1 to 1.21.11 and 26.1.2, 26.2. A branch `26.3` and the release `v0.1.5-26.3-beta` also exist. Paper was removed (decision record runtime/0007, 2026-11-25) | Verified / 2026-12-07 | https://github.com/Dwinovo/minecraft-numen, file `README_EN.md`; branch `26.3`; decision record runtime/0007 |
| Language and runtime | Java (21 for 1.21.x, 25 for 26.x per the README); Lua for model-written programs | Verified / 2026-12-07 | https://github.com/Dwinovo/minecraft-numen, file `README_EN.md` |
| Licence | The file `LICENSE` is the GNU Lesser General Public License version 3 (29 June 2007); GitHub reports `lgpl-3.0`; `gradle.properties` has `license=LGPL-3.0-only`. Art is "All Rights Reserved" except diagrams (CC BY 4.0). The archived `numen-mcp` repository is MIT | Verified / 2026-12-07 | https://github.com/Dwinovo/minecraft-numen, files `LICENSE`, `gradle.properties`, `licenses/ASSETS.txt` |
| Reuse notes beyond the licence text | The README says plugins that use the project through its API are not bound by the code licence; CONTRIBUTING says separately distributed plugins may use any licence. No Mojang non-affiliation notice was found in `README_EN.md` or `licenses/ASSETS.txt` | Verified / 2026-12-07 | https://github.com/Dwinovo/minecraft-numen, files `README_EN.md`, `CONTRIBUTING`, `licenses/ASSETS.txt` |
| Maintained | Last commit on the default branch: 2026-12-06T13:11:38Z. Branch `26.3`: last commit 2026-11-10T17:38:58Z. Latest release `v0.1.5-26.3-beta`, 2026-11-10; all 30 releases are marked prerelease. Minecraft 26.x is stated | Verified / 2026-12-07 | https://github.com/Dwinovo/minecraft-numen, commits and releases |
| MCP tools (fixed) | Seven fixed tools seen: `list_companions`, `create_companion`, `delete_companion`, `get_events`, `say`, `get_replies`, `answer_consent`. `get_events` is a long wait (up to 50 seconds) that returns events. Receipts of program runs carry events too (decision record control/0012) | Verified / 2026-12-07 | https://github.com/Dwinovo/minecraft-numen, file `numen-api/common/.../mcp/server/ExternalHost.java` |
| MCP tools (full count) | The outside brain "calls any registered tool", so the total depends on registered Lua and plugin tools. They were not counted (see criterion 3) | Not verified / 2026-12-07 | `numen-api/README_EN.md` |

#### Numen: why it left Paper

| Field | Finding | Mark / read | Source |
|---|---|---|---|
| The decision | Decision record runtime/0007, "Remove Paper: only a server on the mod loaders", accepted and implemented, dated 2026-11-25: remove Paper completely and design for players who have Numen's client. Restoring Paper later would mean taking it from commit `5f27ef09e`, as a custom job for a particular server. The record is in Chinese; the wording here is a translation | Verified / 2026-12-07 | https://github.com/Dwinovo/minecraft-numen, file `docs/adr/runtime/0007-paper-removed.md` |
| The reason given | From October the project moved toward a server-side agent: server mandatory, client optional. To serve players without Numen's client, every feature that touches people (UI, items, in-world rendering, storage) first had to answer what to do with a server only. On Paper you cannot add your own items, and players use the vanilla client. Translated from Chinese | Verified / 2026-12-07 | Same file |
| A technical cost named | On Paper a fake player joining waits for the platform to admit it, so summon and respawn were asynchronous (it may be refused, or be on its way). On NeoForge and Fabric the body arrives at once. The asynchronous code was deleted. Translated from Chinese | Verified / 2026-12-07 | Same file |
| What the body record says | The body is a server-side fake player, "of the same kind as Carpet's fake player", going through vanilla's join flow. The first idea was a client mod where the AI calls Mineflayer; three problems were listed (packet handling written in Node, servers ban such bots, hard to adapt to other mods). The record on Paper says what was too hard was a pure server-side product for the features around the body; it does not say that driving a body on Paper was impossible. Translated from Chinese | Verified / 2026-12-07 | https://github.com/Dwinovo/minecraft-numen, file `docs/adr/body/0001-server-side-player.md` (dated 2026-06-13) |
| Platforms left | NeoForge and Fabric (Forge on older branches); end-to-end tests only on NeoForge; published Paper packages get no updates. The brain, memory and keys moved back to the owner's client (record runtime/0008). Translated from Chinese | Verified / 2026-12-07 | Same files |

#### Blockpal AI

Repository: https://github.com/MilkdromedaStudios/Blockpal-AI (default branch `main`; formerly "Nexus AI" and "AI Assistant" per its `CLAUDE.md`). Own page: https://www.curseforge.com/minecraft/mc-mods/blockpal-ai (project 1667377). No separate website. Same-name repositories seen and not matched: `blockpal-io/DelegationManagerUI`, `blockpal1/DelegationManagerUI` and `read-alphy/blockpal-website`.

| Field | Finding | Mark / read | Source |
|---|---|---|---|
| What it does | "A friendly AI companion for Minecraft (Fabric)". It adds a player-like character called Ethan that takes goals in chat, by command or by voice and builds, mines, fights and uses chests. It gets a rendered picture of its view and writes a short script that presses its own keys and mouse buttons; the README says it "never teleports". The brain can be an AI app over MCP, an OpenAI-compatible key, a local Ollama or model, or a free built-in service | Verified / 2026-12-07 | https://github.com/MilkdromedaStudios/Blockpal-AI, file `README.md` |
| Protocol to the AI app | MCP over HTTP, JSON-RPC, protocol version string `2025-06-18`, served by the JDK's `HttpServer` inside the game at `http://localhost:8000/blockpal` by default, with a bearer token shown by `/ai mcp`. Claude Code connects directly (`claude mcp add --transport http ...`). Claude Desktop uses a bundled `.mcpb` extension that is a stdio-to-HTTP bridge (Node) | Verified / 2026-12-07 | https://github.com/MilkdromedaStudios/Blockpal-AI, files `McpServer.java`, wiki page `MCP-Server.md`, folder `assets/mcpb/` |
| Where it runs | Inside the Minecraft game process: a Fabric mod installed on client and server (singleplayer and multiplayer). The game must stay running | Verified / 2026-12-07 | Same repository, file `README.md` |
| Body | A mod-registered entity `AiAssistantEntity extends PathfinderMob`. Not a logged-in player account, not Mineflayer. It acts through simulated key and mouse input scripts (`BotInput`, per the README) | Verified / 2026-12-07 | Same repository, source file for `AiAssistantEntity`; `README.md` |
| Versions: the repository | Minecraft 26.3 (`depends minecraft ~26.3`, Java 25 or later), Fabric Loader 0.20.1 or later and Fabric API. The CurseForge page gives other versions (next row) | Conflicting / 2026-12-07 | https://github.com/MilkdromedaStudios/Blockpal-AI, files `README.md`, `fabric.mod.json` |
| Versions: the CurseForge page | Minecraft 26.2 and 26.1.2, Fabric Loader 0.19.3 or later. The repository gives other versions (previous row) | Conflicting / 2026-12-07 | https://www.curseforge.com/minecraft/mc-mods/blockpal-ai |
| Other platforms | Paper and NeoForge: not stated. Bedrock via Geyser is stated | Verified / 2026-12-07 | https://github.com/MilkdromedaStudios/Blockpal-AI, file `README.md` |
| Language | Java 25 or later (Gradle) | Verified / 2026-12-07 | Same repository |
| Licence | The file `LICENSE` reads "MIT License", "Copyright (c) 2026 Milkdromeda Studios"; `fabric.mod.json` has `"license": "MIT"`; GitHub reports `mit`; the CurseForge page also says MIT | Verified / 2026-12-07 | https://github.com/MilkdromedaStudios/Blockpal-AI, files `LICENSE`, `fabric.mod.json`; CurseForge page |
| Reuse notes beyond the licence text | None found in the README, `LICENSE` or wiki: no non-affiliation notice and no commercial-use clause. The file `.tmp-ai-origin-audit.json` records that most current Java lines came from AI-authored pull requests (29,385 of 29,964 blame lines marked "ai_pr"). The repository's `CLAUDE.md` says Java files are covered by an ignore rule and force-added | Verified / 2026-12-07 | https://github.com/MilkdromedaStudios/Blockpal-AI, files `.tmp-ai-origin-audit.json`, `CLAUDE.md` |
| Maintained | Last commit on `main`: 2026-11-12T05:43:16Z ("Port Blockpal to Minecraft Fabric 26.3 (#91)"); other branches pushed to 2026-11-18. No GitHub Releases. Latest tag `modrinth-published/3.27.0_mc26.2`; `mod_version=3.28.0` in `gradle.properties`. The CurseForge page shows "last updated Sep 1, 2026" as the page fetch rendered it, which is older than the repository | Verified / 2026-12-07 | https://github.com/MilkdromedaStudios/Blockpal-AI, commits, tags and `gradle.properties`; CurseForge page |
| MCP tools | 14 registered in `McpTools.java`: `list_bots`, `select_bot`, `look`, `observe`, `api_reference`, `run_code`, `script_status`, `stop`, `say`, `inventory`, `pvt_status`, `pvt_train`, `combat_status`, `queue_task`. The wiki lists the first ten and says there is no teleport, set-block or whole-map tool | Verified / 2026-12-07 | https://github.com/MilkdromedaStudios/Blockpal-AI, file `McpTools.java`; wiki page `MCP-Server.md` |

#### RPP

Match: "Unstable Simulator Bots (RPP, Realistic Player Plugin)", Modrinth project https://modrinth.com/project/ViXkvjLp (public API: https://api.modrinth.com/v2/project/ViXkvjLp). Its `source_url` and `issues_url` fields are empty. Other mannequin NPC plugins met while searching, none of them RPP: NPCS, InteractiveNPC, "NPC Mannequins in Survival", UltMannequin, FancyNpcs.

| Field | Finding | Mark / read | Source |
|---|---|---|---|
| What it does | "A Realistic Bot/Player Plugin For Minecraft Servers". Mannequins that follow, roam, patrol waypoint networks, guard, fight back, pick up items, eat, keep an inventory and persist across restarts. Commands: `/rpp spawn [amount]`, `follow`, `stop`, `sneak`, `stand`, `remove`, `attack <player>`, `roam [radius]`, `settings`, `waypoint`, `patrol`, `rename`, `list`, `jump`; permission `rppbot.use`, default op | Verified / 2026-12-07 | https://modrinth.com/project/ViXkvjLp |
| How it connects an AI | It does not. No MCP and no AI app connection: commands and an in-game GUI only. It runs as a server plugin | Verified / 2026-12-07 | https://modrinth.com/project/ViXkvjLp |
| Body | The Mannequin entity ("uses the Mannequin entity") | Verified / 2026-12-07 | https://modrinth.com/project/ViXkvjLp |
| Platforms and versions | Paper 26.2 or later, Folia, Purpur; game versions 26.2 and 26.3; server side required, client unsupported | Verified / 2026-12-07 | https://api.modrinth.com/v2/project/ViXkvjLp |
| Language and runtime | Not stated on the page (the file is a `.jar`); not read | Not verified | https://modrinth.com/project/ViXkvjLp |
| Licence | No repository, so no licence file. The Modrinth licence field reads `LicenseRef-All-Rights-Reserved`; the page says "Licensed ARR". Closed source. No licence text grants redistribution or embedding | Verified / 2026-12-07 | https://api.modrinth.com/v2/project/ViXkvjLp |
| Restrictions | The page says it must not be used for player spoofing, on pain of a ban. The Modrinth site footer carries a non-affiliation line for the whole site | Verified / 2026-12-07 | https://modrinth.com/project/ViXkvjLp |
| Maintained | Latest version 1.8.0 published 2026-10-26 (1.7.0 on 2026-10-24); project published 2026-07-16; file `RPP-26.3.jar`. No commits, because no repository. Minecraft 26.x is stated (26.2, 26.3) | Verified / 2026-12-07 | https://api.modrinth.com/v2/project/ViXkvjLp |
| MCP tools | 0. The 14 chat commands above are for players, not an AI bridge | Verified / 2026-12-07 | https://modrinth.com/project/ViXkvjLp |

#### yuniko-software/minecraft-mcp-server

Repository: https://github.com/yuniko-software/minecraft-mcp-server (default branch `main`, not archived). No separate site. It is also listed on glama.ai, which is a directory and not a source.

| Field | Finding | Mark / read | Source |
|---|---|---|---|
| What it does | "A Minecraft bot powered by large language models and Mineflayer API", using MCP so Claude and other models can control a Minecraft character: move, place and dig blocks, use inventory and furnaces, chat, fly. Setup: open a singleplayer world to LAN and add the server to the Claude Desktop configuration via `npx` | Verified / 2026-12-07 | https://github.com/yuniko-software/minecraft-mcp-server, file `README.md` |
| Protocol to the AI app | MCP over stdio (`StdioServerTransport`), launched by the MCP client | Verified / 2026-12-07 | Same repository, file `src/main.ts` |
| Where it runs | A separate Node.js process on the owner's machine; no mod or plugin on the game side. The bot connects over the normal Minecraft network protocol (host, port, username arguments) | Verified / 2026-12-07 | Same repository, files `README.md`, `src/main.ts` |
| Body | A logged-in player account driven by Mineflayer (`mineflayer`, `mineflayer-pathfinder`) | Verified / 2026-12-07 | Same repository, file `package.json` |
| Platforms and versions | The README says "Currently supports Minecraft version 1.21.11"; tested notes mention 1.21.8. Any server it can join (LAN example); Paper, NeoForge and Fabric are not named. Minecraft 26.x is not stated | Verified / 2026-12-07 | Same repository, file `README.md` |
| Language and runtime | TypeScript, Node 20.10.0 or later | Verified / 2026-12-07 | Same repository, file `package.json` |
| Licence | The file `LICENSE` is "Apache License, Version 2.0, January 2004", "Copyright [2025] [Yuniko Software]"; GitHub reports `apache-2.0`. `package.json` has no `license` field (all keys checked) | Verified / 2026-12-07 | Same repository, files `LICENSE`, `package.json` |
| Reuse notes beyond the licence text | None in the README or CONTRIBUTING: no non-affiliation notice and no commercial clause. Apache-2.0 carries its own patent and notice terms | Verified / 2026-12-07 | Same repository, files `README.md`, `CONTRIBUTING` |
| Maintained | Last commit on `main`: 2026-04-04T20:59:29Z. Latest release and tag `2.0.4`, 2026-02-26 | Verified / 2026-12-07 | https://github.com/yuniko-software/minecraft-mcp-server, commits and releases |
| MCP tools | 22 `registerTool` calls in `src/tools/` (the README lists 18; the crafting tools are not in the README). 21 names seen: `get-position`, `move-to-position`, `look-at`, `jump`, `move-in-direction`, `fly-to`, `list-inventory`, `find-item`, `equip-item`, `place-block`, `dig-block`, `get-block-info`, `find-blocks`, `smelt-item`, `find-entity`, `send-chat`, `read-chat`, `detect-gamemode`, `list-recipes`, `craft-item`, `get-recipe`; one more crafting tool is not named, and the total of 22 is a count by search | Verified / 2026-12-07 | Same repository, folder `src/tools/` |

#### Comparison (facts only)

| Project | Protocol to AI app | Where the bridge runs | Kind of body | Platforms stated | Language | Licence | Last commit (default branch) |
|---|---|---|---|---|---|---|---|
| Numen (Dwinovo/minecraft-numen) | MCP over HTTP (own implementation); brain-to-body link is JSON-RPC over Minecraft's own connection | MCP endpoint on the owner's game client; body on the server | Server-side fake player (`ServerPlayer`) | Fabric, NeoForge (Forge on 1.20.1 to 1.20.4); MC 1.20.1 to 1.21.11, 26.1.2, 26.2, 26.3 branch; Paper removed | Java (Lua for model programs) | LGPL-3.0 (`LICENSE`); art all rights reserved; diagrams CC BY 4.0 | 2026-12-06 |
| Blockpal AI (MilkdromedaStudios/Blockpal-AI) | MCP over HTTP, `2025-06-18`, bearer token; stdio-to-HTTP `.mcpb` bridge for Claude Desktop | Inside the game process (Fabric mod, client and server) | Mod entity `AiAssistantEntity extends PathfinderMob`, acting through simulated input | Fabric only; MC 26.3 (repository), 26.2 and 26.1.2 (CurseForge): Conflicting | Java 25 or later | MIT (`LICENSE`, `fabric.mod.json`) | 2026-11-12 |
| RPP (Unstable Simulator Bots, Modrinth) | None (no AI or MCP) | Server plugin; commands only | Mannequin entity | Paper 26.2 or later, Folia, Purpur; MC 26.2, 26.3 | Not stated | All Rights Reserved (Modrinth field); no repository | No repository; latest version 1.8.0 on 2026-10-26 |
| yuniko-software/minecraft-mcp-server | MCP over stdio | Separate Node.js process on the owner's machine | Logged-in player account via Mineflayer | Any server it can join; MC 1.21.11 stated | TypeScript, Node 20.10 or later | Apache-2.0 (`LICENSE`); no licence field in `package.json` | 2026-04-04 |

Sources for the table: the rows above, read 2026-12-07. Every cell is Verified except the Blockpal AI version cell (Conflicting) and RPP's language (Not verified).

#### Met while searching: MMCP and mcpfabric

Two further projects were opened because they sit close to the design.

**MMCP**, https://github.com/angwdev/mmcp (default branch `main`, commit `ef52bdb47a22`, 2026-12-02T19:04Z).

| Field | Finding | Mark / read | Source |
|---|---|---|---|
| What it does | A Paper 26.3 plugin (Java 25) that runs an MCP server inside the Minecraft server. An AI client such as Claude Code works on the live server through typed tools: the Paper API, other plugins' public APIs, and a Citizens player NPC that the AI drives as its body. Players can give the body tasks in chat with `/agent`. With `llm.enabled: false` (the default) a task becomes an `agent.order` event for the connected MCP client; with `true` MMCP runs the task itself through the Anthropic or an OpenAI-compatible API. Every tool has a tier (READ, WRITE, DESTRUCTIVE, ADMIN); there are bearer tokens, roles and an audit log | Verified / 2026-12-07 | https://github.com/angwdev/mmcp, file `README.md` |
| Protocol and where it runs | Streamable HTTP, protocol "2025-11-25" as stated in the README and wiki; no stdio and no SSE endpoint (only the `/mcp` servlet is registered). It runs inside the Paper server process on an embedded Jetty 12 | Verified / 2026-12-07 | https://github.com/angwdev/mmcp, files `README.md`, `wiki/MCP-Clients.md`, `core/src/main/java/net/angw/mmcp/server/McpHttpServer.java` |
| Address and authentication | Default `bind: 0.0.0.0`, `port: 8765`, path `/mcp`; the config comment says to expose it only privately. The README example is `http://127.0.0.1:8765/mcp` through a tunnel. Bearer token written once to `plugins/MMCP/token.txt` with a SHA-256 hash kept; constant-time compare, per-address lockout, session cap. The README says it "rejects browser `Origin`s" and can require a `Host` from an allow-list (default empty). The SDK validator it uses answers 403 to an Origin header that is present and not in the (empty) allowed list | Verified / 2026-12-07 | https://github.com/angwdev/mmcp, files `core/src/main/resources/config.yml` (lines 13 to 15), `AuthFilter.java`, `README.md` |
| Bridge | None needed for Claude Code (`claude mcp add --transport http mmcp http://127.0.0.1:8765/mcp --header "Authorization: Bearer $MMCP_TOKEN"`). Claude Desktop needs a stdio-to-HTTP bridge (`mcp-remote`, Node). Codex: not documented in the pages read | Verified / 2026-12-07 | https://github.com/angwdev/mmcp, file `wiki/MCP-Clients.md` |
| Body | A Citizens NPC of type PLAYER, created in `AgentModule.java` (lines 614 and 914), kept in MMCP's own Citizens registry. The form can be changed (`agent_shape`). Not a Mannequin. Requires the Citizens plugin (optional dependency; without it the agent module is inactive) | Verified / 2026-12-07 | https://github.com/angwdev/mmcp, file `core/src/agent/java/net/angw/mmcp/agent/AgentModule.java`; `Body.java` |
| Paper internals | The build uses `compileOnly(libs.paper.api)` and a Citizens jar; the README says "No paperweight". `Interact.java` reaches into Mojang-mapped server classes by reflection (for example `net.minecraft.server.level.ServerPlayerGameMode`, methods `useItemOn` and `useItem`) for placing, using and eating. The README says a Paper change marks the module INCOMPATIBLE through a `probe()` | Verified / 2026-12-07 | https://github.com/angwdev/mmcp, files `Interact.java`, `core/build.gradle.kts`, `README.md` (row S7) |
| MCP implementation | The official MCP Java SDK `io.modelcontextprotocol.sdk:mcp` 2.2.0 with `HttpServletStreamableServerTransportProvider` and `McpServer.sync(...)`, plus Jetty `jetty-ee11-servlet` 12.1.15 and a Jackson 3 JSON mapper. Libraries are not shaded: Paper downloads them (`MmcpLoader`, `mmcp-libraries.txt`) | Verified / 2026-12-07 | https://github.com/angwdev/mmcp, files `gradle/libs.versions.toml`, `core/build.gradle.kts`, `McpHttpServer.java` |
| Tools | 39 core tools and 23 agent-body tools (README), plus 65 from module plugins and 5 deprecated aliases. 20 of 62 names: `mmcp_catalog`, `job_status`, `job_cancel`, `audit_query`, `server_status`, `server_logs`, `command_run`, `file_read`, `file_write`, `world_get`, `block_get`, `block_set`, `entity_list`, `player_list`, `chat_send`, `events_poll`, `events_wait`, `scoreboard_get`, `agent_spawn`, `agent_goto`. Other body tools include `agent_observe`, `agent_follow`, `agent_stop`, `agent_look`, `agent_chat`, `agent_attack`, `agent_break`, `agent_place`, `agent_use`, `agent_inventory`, `agent_craft`, `agent_build`, `agent_behavior`, `agent_remember`, `agent_recall` | Verified / 2026-12-07 | https://github.com/angwdev/mmcp, file `README.md` ("Tools" table) |
| Long wait | `events_wait` "waits up to timeout_seconds (max 60)": inputs `after`, `types`, `limit` (1 to 200, default 50), `timeout_seconds` (1 to 60, default 30); marked `.longRunning()`. Long tools return a job that `job_status` waits for (`default-wait-seconds: 20`, `max-wait-seconds: 60`). The SDK request timeout is set to 120 seconds | Verified / 2026-12-07 | https://github.com/angwdev/mmcp, files `core/.../tools/EventTools.java`, `config.yml` (lines 87 to 90), `McpHttpServer.java` |
| Public addon API | Another plugin can implement `net.angw.mmcp.api.Addon` and register it; an addon adds tools, skills (MCP prompts) and docs (MCP resources), and can add an `EntityHook`, a `Protection` check and a `BlockLogger`. In what was read it cannot own or create a body. The text says "`mmcp-api` is the only part that stays stable between versions"; releases are 0.1.0 and 0.2.0 while the text mentions API minors 1.1 to 1.3 | Verified / 2026-12-07 | https://github.com/angwdev/mmcp, files `docs/ADDONS.md`, `api/src/main/java/net/angw/mmcp/api/package-info.java` |
| Licence | The file `LICENSE` is "MIT License", "Copyright (c) 2026 angwdev"; GitHub reports MIT; the README says MIT | Verified / 2026-12-07 | https://github.com/angwdev/mmcp, files `LICENSE`, `README.md` |
| Platforms and maturity | Paper 26.3 only (Fabric: no; NeoForge: no), Java 25. Repository created 2026-12-02T04:38Z; last commit 2026-12-02T19:04:01Z; releases v0.1.0 (2026-12-02T04:55Z) and v0.2.0 (2026-12-02T14:11Z), neither a prerelease; 1 contributor, 0 stars, 0 forks, 0 open issues. Continuous integration builds only the API, the docs index and the Gradle plugins; the README says the core needs the Citizens jar and "is built and tested locally" | Verified / 2026-12-07 | https://github.com/angwdev/mmcp, files `wiki/Changelog-and-Releases.md`, `README.md`; GitHub API |
| Reuse notes beyond the licence text | None found: a search of the README, `docs/AGENT.md`, `docs/ADDONS.md` and three wiki pages for Mojang, affiliation, trademark, commercial and redistribution found no hits. The README says other plugins' jars (Citizens) are never bundled | Verified / 2026-12-07 | https://github.com/angwdev/mmcp, files named |

**mcpfabric**, https://github.com/denfry/mcpfabric (default branch `main`, commit `2416c470d441`, 2026-12-01T08:58Z).

| Field | Finding | Mark / read | Source |
|---|---|---|---|
| What it does | A Fabric and NeoForge mod that embeds a local HTTP bridge in Minecraft, plus a small TypeScript MCP server that exposes the bridge as tools. Works on the client and on dedicated servers | Verified / 2026-12-07 | https://github.com/denfry/mcpfabric, file `README.md` |
| Connection | AI client to an MCP server (Node and TypeScript, Node 22.16 or later, a separate process) over stdio (default) or Streamable HTTP (`MCPFABRIC_TRANSPORT=http`, default port 25600, path `/mcp`), and from there to the mod's embedded HTTP bridge (`POST /rpc` JSON-RPC plus `GET /events` SSE) on `127.0.0.1:25599`, with a bearer token, loopback only. Token and address are written to `~/.mcpfabric/bridge.json` while the game runs. So a separate process is always needed | Verified / 2026-12-07 | https://github.com/denfry/mcpfabric, files `README.md`, `mcp-server/package.json` |
| Body | Not an NPC. On a client the AI "plays as you": it drives the player's own game client (key mapping input, screenshots, A* navigation; tools marked "Client-only"). On a dedicated server the tools are admin tools (commands, world edits, entities, players) with no body of its own | Verified / 2026-12-07 | https://github.com/denfry/mcpfabric, files `README.md`, `mcp-server/src/tools.ts` |
| MCP implementation | TypeScript SDK packages `@modelcontextprotocol/server` 2.4.0 or later (and client, core, node). The protocol version string was not read | Verified / 2026-12-07 | https://github.com/denfry/mcpfabric, file `mcp-server/package.json` |
| Tools | The README says "70+ tools". A count of `name:` entries gives 83 in `mcp-server/src/tools.ts`, plus 28 in `src/agent/tools.ts` and 5 in `src/script/tools.ts` (some gated by configuration). 15 names: `get_status`, `get_block`, `set_block`, `fill_blocks`, `query_entities`, `run_command`, `send_chat`, `get_self`, `get_inventory`, `look_at`, `break_block`, `place_block`, `navigate_to`, `screenshot`, `poll_events`. `poll_events` is a poll with `sinceId` and `limit` and no wait input. `navigate_to` returns at once and is polled with `navigation_status`; `run_sequence` is bounded by `timeoutTicks` (maximum 2400) | Verified / 2026-12-07 | https://github.com/denfry/mcpfabric, file `mcp-server/src/tools.ts` |
| Licence | The file `LICENSE` is "MIT License", "Copyright (c) 2026 dabinayo"; `package.json` has `"license": "MIT"` | Verified / 2026-12-07 | https://github.com/denfry/mcpfabric, files `LICENSE`, `mcp-server/package.json` |
| Platforms and maintenance | Minecraft 1.21.1 to 1.21.11 and 26.1 to 26.3; Java 21 (1.21.x) and 25 (26.x); Fabric (one jar per version) and NeoForge (13 jars; 26.3 NeoForge only as beta). Paper not supported (loader mod only). Releases v1.1.0 (2026-12-01) and `neoforge-v1.1.0` the same day, then v1.0.3 (2026-11-30), v1.0.2 (2026-11-29), v1.0.1 and v1.0.0 (2026-11-27) (first 10 releases listed). 4 contributors, 26 stars, 2 open issues; created 2026-10-05 | Verified / 2026-12-07 | https://github.com/denfry/mcpfabric, files `README.md`, `LICENSE`; GitHub API |

#### Met while searching: the official MCP Java SDK and the MCP specification

The result of criterion 2 rests on these two.

**The official MCP Java SDK**, https://github.com/modelcontextprotocol/java-sdk, tag `v2.2.0` (commit `81aed210cea9`).

| Field | Finding | Mark / read | Source |
|---|---|---|---|
| Licence and release | MIT ("Copyright (c) 2025 the original author or authors"). v2.2.0 published 2026-11-16T10:37Z, not a prerelease (2.1.0 on 2026-10-16); the default branch is at 2.2.1-SNAPSHOT | Verified / 2026-12-07 | https://github.com/modelcontextprotocol/java-sdk, file `LICENSE` and releases |
| Minimum Java | 17 (`java.version` 17 in `pom.xml`; the README badge says "Java 17+") | Verified / 2026-12-07 | Same repository, file `pom.xml` |
| Modules | The artifact `io.modelcontextprotocol.sdk:mcp` provides STDIO, SSE and Streamable HTTP (`docs/server.md`). It is a thin module that depends on `mcp-core` (the classes) and `mcp-json-jackson3` (the JSON binding); a `mcp-json-jackson2` module also exists. Spring transports are no longer in this SDK (they moved to Spring AI 2.0 and later) | Verified / 2026-12-07 | Same repository, files `docs/server.md`, `mcp/pom.xml`, `mcp-core/pom.xml`, `mcp-json-jackson3/pom.xml` |
| Dependencies | `mcp-core` needs slf4j-api 2.0.20, jackson-annotations 2.22, jspecify and reactor-core (Project Reactor; bom 2026.0.0-RC1 in the parent POM). `jakarta.servlet-api` 6.1.0 has scope `provided`, so a servlet container must be supplied. `mcp-json-jackson3` adds jackson-databind 3.1.8 and json-schema-validator 3.0.8; with `mcp-json-jackson2` it would be Jackson 2.22.4 instead | Verified / 2026-12-07 | Same repository, the POMs at the tag |
| Server transports | Legacy server (`io.modelcontextprotocol.server.transport`): `StdioServerTransportProvider`, `HttpServletStreamableServerTransportProvider` (Streamable HTTP, servlet), `HttpServletStatelessServerTransport`, and `HttpServletSseServerTransportProvider` (SSE, marked "Deprecated" in the docs). Modern server (specification 2026-07-28, since 2.2.0; the docs say it may change in minor releases until 3.0): `HttpServletMcpTransport` and `StdioMcpTransport`. WebFlux and WebMvc variants are external (Spring AI) | Verified / 2026-12-07 | Same repository, files `docs/server.md`, `docs/server-modern.md`, folder `mcp-core/src/main/java/io/modelcontextprotocol/server/transport/` |
| Running inside another Java process | The HTTP transports are servlets, so a servlet container is required; the docs say "without requiring external web frameworks" and register it as a Servlet. No transport class over the JDK's own `com.sun.net.httpserver` was found in the file list of the tag. MMCP embeds Jetty 12 for this | Verified / 2026-12-07 | Same repository, file list of the tag; https://github.com/angwdev/mmcp |
| Origin and Host checks | The docs warn that HTTP transports "do not validate the `Origin` or `Host` headers by default"; validation is opt-in through `.httpHeaderValidator(DefaultServerTransportSecurityValidator.builder().allowedOrigin("http://localhost:*")...)` | Verified / 2026-12-07 | Same repository, file `docs/server.md`, section "HTTP Transport Security" |
| Long calls and progress | Legacy docs: no section on long-running tool calls or progress; `requestTimeout` on the server builder applies to server-to-client requests such as ping; `keepAliveInterval` defaults to every 30 minutes on open streams; an uncaught handler exception becomes a JSON-RPC error. Modern docs: a handler can send progress before the result "as an SSE stream" (`notifier.progress(...)`); progress is a no-op when the request carries no progress token; `keepAliveInterval` defaults to 30 seconds. MMCP's code (`McpHttpServer.java`, lines 313 to 316) shows the legacy API can send a `ProgressNotification`; that is code, not documentation | Verified / 2026-12-07 | Same repository, files `docs/server.md`, `docs/server-modern.md` at `v2.2.0`; https://github.com/angwdev/mmcp |

**The MCP specification**, https://modelcontextprotocol.io. The current revision is **2026-07-28** ("The current protocol version is 2026-07-28", https://modelcontextprotocol.io/specification/versioning.md). The pages were read as `.md` renderings of `/specification/2026-07-28/...`. The previous revision, 2025-11-25, was read for comparison; MMCP and the Java SDK's legacy server still speak it. The pages carry no "last updated" date other than the revision date.

| Field | Finding | Mark / read | Source |
|---|---|---|---|
| Origin | Servers MUST validate the `Origin` header on all incoming connections, to prevent DNS rebinding attacks; an invalid Origin gets HTTP 403. The same three points are in revision 2025-11-25 | Verified / 2026-12-07 | https://modelcontextprotocol.io/specification/2026-07-28/basic/transports/streamable-http, section "Security & Endpoint" |
| Binding | When running locally, servers SHOULD bind only to 127.0.0.1 rather than 0.0.0.0 | Verified / 2026-12-07 | Same page |
| Authentication | Servers SHOULD implement proper authentication for all connections | Verified / 2026-12-07 | Same page |
| Sessions | In 2026-07-28, sessions and `Mcp-Session-Id` are removed from Streamable HTTP (changelog item 1) | Verified / 2026-12-07 | https://modelcontextprotocol.io/specification/2026-07-28/changelog |
| Progress | The client puts a `progressToken` in the request `_meta`; the server MAY send `notifications/progress` (the value must increase; total and message are optional; rate limiting SHOULD be implemented; notifications MUST stop after completion). Request-scoped notifications flow on that request's response stream | Verified / 2026-12-07 | https://modelcontextprotocol.io/specification/2026-07-28/basic/patterns/progress |
| Time-outs | "Implementations SHOULD establish timeouts for all sent requests"; the sender SHOULD cancel on expiry; implementations MAY reset the clock on progress but SHOULD always enforce a maximum. The tools page lists timeouts for tool calls under server security considerations | Verified / 2026-12-07 | https://modelcontextprotocol.io/specification/2026-07-28/basic/patterns/cancellation; https://modelcontextprotocol.io/specification/2026-07-28/server/tools |
| Cancellation | On Streamable HTTP, closing the response stream is the cancellation and the server MUST treat a disconnect as cancellation; on stdio the client sends `notifications/cancelled`. Servers SHOULD stop processing and free resources | Verified / 2026-12-07 | https://modelcontextprotocol.io/specification/2026-07-28/basic/patterns/cancellation |
| Tasks | Experimental tasks moved out of the core protocol into an official extension, `io.modelcontextprotocol/tasks` (polling by `tasks/get`), in 2026-07-28 (changelog item 6) | Verified / 2026-12-07 | https://modelcontextprotocol.io/specification/2026-07-28/changelog |

### S0.1.1, criterion 2

"For the bridge and the tool endpoint the result is Adopt, Adapt or build our own, with the reason (comply or explain)"

Status: **Proposed**. This is the result the findings support; the owner confirms it with the document.

| Element | Result | Reason |
|---|---|---|
| The protocol between the AI app and the game | **Adopt** MCP, as the requirements already say (`AI-03`) | Every reviewed project that connects an AI uses it; both apps of Epic 0 support it |
| The tool endpoint: the tools themselves and what they do in the game | **Build our own**, on Hallonia's shared core | No reviewed project can be the endpoint. Each fails on the platform, the body, or both: Numen has no Paper build and runs its AI side on the owner's game client; Blockpal AI is Fabric only and drives its own mob entity by simulated key presses; MMCP is Paper only, a few days old with one contributor, and its body is a Citizens NPC reached through the game's own classes; mcpfabric drives the player's own game client; the Mineflayer project logs in a player account and states Minecraft 1.21.11; RPP has no AI connection and no public source. The design also requires an AI's order to enter by the same entry point as a typed command, which only Hallonia's own code has |
| The tool endpoint: the MCP protocol layer under those tools | **Adopt** the official MCP Java SDK (MIT, version 2.2.0, Java 17 or later), subject to the contract spike | It is the protocol's own implementation and MMCP shows it running inside a Paper server. The cost the spike must weigh: its HTTP transports are servlets, so a servlet container has to be embedded (MMCP embeds Jetty 12), and Reactor, Jackson and a JSON schema validator have to be packaged into both a Paper plugin and a NeoForge mod. If that cannot be done on both platforms, the recorded fallback is a small Streamable HTTP server of our own, as Blockpal AI does on the JDK's HTTP server |
| The bridge (`T-03`) | **Build our own, and only if the contract spike shows one is needed** | No reviewed project has a bridge that fits: the separate processes of the Mineflayer project and of mcpfabric are their tool servers, and Blockpal AI's bundled bridge is a stdio-to-HTTP shim for one desktop app. Finding 5 (section 1) says the proof may not need one |
| Patterns to learn from, without copying code | **Adapt** | A wait tool with a time limit is used by Numen (`get_events`, up to 50 seconds) and MMCP (`events_wait`, up to 60 seconds): the same shape as Hallonia's wait tool (open point j). A bearer token with a loopback address is used by Blockpal AI and MMCP |

Licence notes for the table: Hallonia is MIT. Numen's code is LGPL-3.0, so copying from it would bring that licence's terms; its art is all rights reserved. Blockpal AI, MMCP, mcpfabric and the official SDK are MIT; the Mineflayer project is Apache-2.0; RPP is all rights reserved with no source. Blockpal AI's own repository records that most of its Java lines came from AI-authored pull requests.

Not evaluated, named so nobody takes silence for a result: `mcp-remote` (a stdio-to-HTTP proxy that MMCP's documentation names for Claude Desktop); `BadgersMC/PaperMCP` (AGPL-3.0, a Paper plugin for server administration, met in passing).

### S0.1.1, criterion 3

"A project that could not be found or opened is recorded as Not verified, with what was tried"

Every project named in criterion 1 was found and opened. What could not be opened, read or counted is below. Each item is Not verified.

| Item | What was tried | What stands instead | Mark / read | Source tried |
|---|---|---|---|---|
| Numen's own site | A page fetch returned only the title "Numen". The page is probably rendered by script, so its contents were not read | The repository and the CurseForge project were used. No Mojang non-affiliation notice was found in the README or the assets file; the website is unread | Not verified / 2026-12-07 | https://numen.dwinovo.cn |
| Numen's full count of MCP tools | The fixed tools in `ExternalHost.java` were read (7). The registered Lua and plugin tools were not counted | The total depends on registered tools | Not verified / 2026-12-07 | https://github.com/Dwinovo/minecraft-numen |
| Numen's and Blockpal AI's CurseForge file lists | The project pages were read; their dates were taken as the page fetch summarised them. The file lists were not read directly | Repository dates are given; Blockpal AI's CurseForge page shows an older date than its repository | Not verified / 2026-12-07 | https://www.curseforge.com/minecraft/mc-mods/blockpal-ai; CurseForge project 1581109 |
| A source repository for RPP | `gh search repos` for "Realistic Player Plugin", "rppbot", "Unstable Simulator Bots" and "RPP minecraft"; the repository search API; code search for `rppbot.use`. Hits were unrelated: `decomposingDog/rppbot` is a Python project; `bladehuntmc/rpp` and `chunkzero/rpp` are resource-pack tools. The Modrinth fields `source_url` and `issues_url` are empty | It is not verified that none exists. No primary source for code exists as far as the project's own page shows | Not verified / 2026-12-07 | https://modrinth.com/project/ViXkvjLp |
| RPP's language and runtime | The Modrinth page does not state them; the `.jar` was not downloaded | None | Not verified / 2026-12-07 | https://modrinth.com/project/ViXkvjLp |
| mcpfabric's protocol version string | The package list was read; the string was not searched for. The `docs/` pages of the repository were not read | The SDK package version (2.4.0 or later) is known | Not verified / 2026-12-07 | https://github.com/denfry/mcpfabric |
| The protocol version string literal in MMCP | README and wiki say "2025-11-25". The literal is set inside the SDK, not in MMCP source, and was not searched for | The README and wiki statement | Not verified / 2026-12-07 | https://github.com/angwdev/mmcp |
| Parts of MMCP | Wiki pages beyond `MCP-Clients` and the changelog excerpt were not read; `docs/AGENT.md` was not read in full; the GitHub Packages contents were not read | See the MMCP table | Not verified / 2026-12-07 | https://github.com/angwdev/mmcp |
| Parts of the official Java SDK | `docs/server.md` was read only by search for progress and time-out terms beyond the lines quoted; `docs/client.md` and the conformance table at the tag were not read | See the SDK table | Not verified / 2026-12-07 | https://github.com/modelcontextprotocol/java-sdk |
| `BadgersMC/PaperMCP` | Met in search results; only its one-line description was read: "A plugin and MCP client to connect AI agents to your Minecraft console" (AGPL-3.0, pushed 2026-10-28). Not opened further | Named as not evaluated in criterion 2 | Not verified / 2026-12-07 | https://github.com/BadgersMC/PaperMCP |

No account was made and nothing was downloaded or run. A search engine and a page-summarising fetch were used to find primary sources; the findings come from repository files, Modrinth's public API and the project pages.

## 3. S0.1.2 Outside rules

### S0.1.2, criterion 1

"The Minecraft EULA and usage guidelines are read in full for anything on NPCs, AI or bots; the finding is stated with the link"

Proof named in the design: Review. This section states what the pages say and what they do not say. It gives no legal conclusion. All findings: Verified, read 2026-12-07.

#### Pages read

The pages were fetched with `curl` (HTTP 200) and converted to text. No account, sign-up or consent choice was used.

| Page | Link | Date the page states | How it was read |
|---|---|---|---|
| Minecraft EULA ("Minecraft End(er)-User License Agreement (EULA)") | https://www.minecraft.net/en-us/eula | None. The server header `Last-Modified` reads 2026-12-04 21:36 GMT; that is a header, not a statement by the page | In full, about 16,700 characters, from the title to the company addresses |
| Minecraft Usage Guidelines ("Minecraft Usage Guidelines for Fans and Creators") | https://www.minecraft.net/en-us/usage-guidelines (the short link http://aka.ms/MCUsageGuidelines resolves to it and returned identical content) | None. `Last-Modified` 2026-12-04 21:43 GMT (header only); footer "2026 Mojang AB" | In full, about 190 lines of guideline text |
| Community Standards for Minecraft | https://www.minecraft.net/en-us/community-standards | None | In full (short) |
| Microsoft Services Agreement | https://www.microsoft.com/en-us/servicesagreement (the form without `/en-us/` returned HTTP 403 to `curl`) | "Published: July 30, 2026"; "Effective: September 30, 2026" | By keyword search across the whole text of about 17,900 words, plus the full text of every clause quoted below; not top to bottom |
| Xbox Community Standards | https://www.xbox.com/en-US/legal/community-standards | "Last updated: May 2024" | By keyword search plus the cheating, spam and fraud sections; not top to bottom |

The pages state their order. The EULA says it and the Microsoft Services Agreement "together, apply to all Minecraft services". The Usage Guidelines say they are to be followed along with the policies but do "not form part of the policies"; the EULA calls them "extra permissions". The EULA says the Minecraft Shop and Minecraft Education have separate terms.

Headings of the EULA, in order: Summary; Introduction; Account terms; what you can and can't do with Minecraft software and content; using mods; content; online safety; Community Standards for Minecraft; Realms; privacy; general stuff; company information. Headings of the Usage Guidelines, in order: Purpose; Target audience; Important legal agreements; Subject to change; All uses; Essential guidelines; Naming guidelines; Personal use; Commercial use (with sub-headings including Servers and hosting and Extended functionality and modifications); In summary.

Links on the pages that were not opened, because they are not terms for servers, mods or tools: the Microsoft Privacy Statement, the archived Mojang account terms, Microsoft Digital Safety, the Microsoft copyright notice, and the partnership proposal page (https://aka.ms/mc-partnerships). The Minecraft Java Edition server download page and Help Center articles were not opened either.

#### The terms searched for, page by page

| Term | EULA | Usage Guidelines | Community Standards for Minecraft | Microsoft Services Agreement | Xbox Community Standards |
|---|---|---|---|---|---|
| NPC, "non-player" | does not appear | does not appear | does not appear | does not appear | does not appear |
| "bot", "bots" | does not appear | does not appear | does not appear | appears: section 5 (third-party "bots") and Bing, health-bot and Rewards sections; not about Minecraft play | does not appear |
| "automat..." | does not appear | does not appear | does not appear | appears (code of conduct 3.a.v; automatic updates; Rewards) | does not appear |
| "artificial intelligence", "AI", "machine learning" | does not appear | does not appear | does not appear | appears: code of conduct preamble; section 14.s "AI Services" | only in the site navigation menu, not in the standards text |
| scraping, training | does not appear | does not appear | does not appear | appears: 3.a.vi; 14.s.iii; 14.s.iv | does not appear |
| tools, plug-ins, mods | appears (summary, using mods, content) | appears ("mods", "plug-in", "admin tool") | "mods" appears once | "mods" does not appear | "mods" appears (cheating list) |
| "server software" | appears (server version of Java Edition; Modded Versions of server software) | "server" appears many times; "server software" does not | does not appear | does not appear | does not appear |
| "automated means" for access | does not appear | does not appear | does not appear | see the clauses below | does not appear |

Not found on any of these pages: a statement that names NPCs, companion characters, bots or automated players in Minecraft; a statement that permits or forbids automated or AI-driven players in Minecraft; a statement on the rate or load of automated access to Mojang services.

Word counts for "bot", "NPC", "automat" and "artificial intelligence" on the EULA and usage guidelines pages were checked again at the page (see section 4).

#### Clauses that came up

| # | Page and clause | What it says | Mark / read | Source |
|---|---|---|---|---|
| 1 | Microsoft Services Agreement, section 3, Code of Conduct, a.v | The rules apply when using the Services, "including AI services that make decisions, or take actions, autonomously". One rule forbids fraudulent or misleading activity, with examples including creating fake accounts and "automating inauthentic activity" | Verified / 2026-12-07 | https://www.microsoft.com/en-us/servicesagreement |
| 2 | Same, a.vi | No circumventing restrictions on access to or use of the Services; "impermissible scraping" and jailbreaking an AI system are examples | Verified / 2026-12-07 | Same page |
| 3 | Same, section 5, Using Third-Party Apps and Services | Services may let a user access third-party "bots or applications"; those parties' own terms apply and Microsoft is not responsible for them. The sentence is general and does not mention Minecraft | Verified / 2026-12-07 | Same page |
| 4 | Same, section 8.b, Software License | The licence to Microsoft-provided software excludes circumventing protection measures, reverse engineering, hacking or exploiting the Services, unauthorised use that could interfere with others or reach data or accounts, and enabling access or modifying a Microsoft-authorised device through "unauthorized third-party applications". The last item names Microsoft-authorised devices such as Xbox consoles | Verified / 2026-12-07 | Same page |
| 5 | Same, section 14.a.viii (Xbox), Cheating and Tampering Software | Microsoft may automatically check a device for unauthorised software that "enables cheating or tampering" and block access | Verified / 2026-12-07 | Same page |
| 6 | Same, section 14.a.xi (Xbox), Mojang services | The Minecraft EULA "supplements these Terms" and applies to Minecraft websites, services, software and games | Verified / 2026-12-07 | Same page |
| 7 | Same, section 14.s, AI Services, iii and iv | "AI services" are Microsoft services that use AI technology. A customer may not scrape data from them unless permitted, and may not use them or their data to create, train or improve AI technology. The section defines AI services as Microsoft's own features; it does not mention Minecraft or third-party AI apps | Verified / 2026-12-07 | Same page |
| 8 | Same, section 14.s.ix, Usage Restrictions | AI services acting with or without human oversight may not be used for a list of purposes (consequential decisions without human oversight, deception, exploiting vulnerabilities, social scoring, certain biometric uses, and others). No Minecraft reference | Verified / 2026-12-07 | Same page |
| 9 | Xbox Community Standards, 7 Harmful behavior, cheating, tampering and exploits | Cheating is not acceptable. The "don't" list includes using "mods" in games that do not allow modded content, using specialised software to gain an unfair advantage over other players, and manipulating game stats | Verified / 2026-12-07 | https://www.xbox.com/en-US/legal/community-standards |
| 10 | Xbox Community Standards, 3 Turn that spam into substance | The list includes repeated messages or invites to players who have not shown interest; "inauthentic behavior" to grow a following is discouraged. This is about Xbox network social features; the page does not say whether it applies to Minecraft servers | Verified / 2026-12-07 | Same page |
| 11 | Community Standards for Minecraft | Mojang affirms the Xbox Community Standards for all Minecraft players; mods, skins, builds, realms and packs that portray hate or encourage illegal activity are not permitted; fraud is defined as deceit or misrepresentation for personal or financial gain; Mojang may suspend or ban for breaking the Standards or the EULA | Verified / 2026-12-07 | https://www.minecraft.net/en-us/community-standards |

#### Mods and plugins

| Finding | Mark / read | Source |
|---|---|---|
| The EULA says a Java Edition owner may add "modifications, tools, or plugins", all called Mods. A Mod is original work that does not contain a substantial part of Mojang's code or content. Mojang has the final say on what is a Mod. Modded Versions of the game client or server software may not be distributed; a Mod itself may be ("Mods are okay to distribute"). The creator owns an own-made Mod and may not sell it or try to make money from it. Mojang asks that Mods not be used for griefing, takes no responsibility if updates break Mods, and may take down Mods that break the Usage Guidelines | Verified / 2026-12-07 | https://www.minecraft.net/en-us/eula, section "using mods" |
| The EULA summary says developing tools, plug-ins and services is allowed as long as they do not seem official, for example through the logos ("You may develop tools, plug-ins and services") | Verified / 2026-12-07 | https://www.minecraft.net/en-us/eula |
| The Usage Guidelines, Extended functionality and modifications, define a mod as "an original plug-in that extends the functionality of Minecraft". It may be created, used or distributed if (1) only the mod and not a modded version of Minecraft is distributed, (2) it creates no play-to-earn function (real-world or cashable currency), and (3) it cannot be used to directly or indirectly verify whether a player owns out-of-game content, products or services that affect in-game features (an NFT is the example) | Verified / 2026-12-07 | https://www.minecraft.net/en-us/usage-guidelines |
| Free versus paid: the EULA says own-made Mods may not be sold or used to make money. The Usage Guidelines section on mods does not mention price. Its Commercial use section counts sharing the name, brand or assets as commercial "regardless of whether you receive payment or provide it for free". The pages give no separate rule for a free, open-source mod | Verified / 2026-12-07 | https://www.minecraft.net/en-us/eula; https://www.minecraft.net/en-us/usage-guidelines |

#### Running a server and charging

| Finding | Mark / read | Source |
|---|---|---|
| The EULA says the server version of Java Edition may be installed on a server to host online play, and bars distributing, commercially using or making money from what Mojang made | Verified / 2026-12-07 | https://www.minecraft.net/en-us/eula |
| Usage Guidelines, Servers and hosting ("You may host a server for Minecraft"): charging for access is allowed if the cost is the same for all and payers get all enabled mods, except mods and admin tools reserved for administrators. Access goes only to users with a genuine paid-for version and cannot be tied to out-of-game content, products or services. Donations are allowed if there is no donor-only item. Entitlements must not ruin play or give a competitive advantage; cosmetics are allowed except capes; in-game ads under conditions; in-game currency with no real-world value; all-ages suitability; the host is responsible for end-user data privacy; Minecraft's dialogs and prompts, including the EULA, must not be hidden or altered; no malware or illegal activity. Mojang may decide whether monetisation is consistent with its brand | Verified / 2026-12-07 | https://www.minecraft.net/en-us/usage-guidelines |
| Personal use and Commercial use: running servers, blogs or fan sites counts as sharing, which is treated as a commercial thing whether or not money is taken, and the Commercial use guidelines then apply | Verified / 2026-12-07 | https://www.minecraft.net/en-us/usage-guidelines |
| Constructed promotions: companies, brands, agencies, non-profits, governments, individual artists and other entities may not use Minecraft assets to build a world, mod or server to promote unrelated products or brands without written approval | Verified / 2026-12-07 | https://www.minecraft.net/en-us/usage-guidelines |
| What the pages do not say: whether a free plugin installed by a server owner is itself a commercial use. The only commercial triggers stated are sharing the name, brand or assets, charging for server access, and the constructed-promotion limit | Verified / 2026-12-07 | https://www.minecraft.net/en-us/usage-guidelines |

#### The name "Minecraft" and the disclaimer

| Finding | Mark / read | Source |
|---|---|---|
| Definitions: "name" includes the name of games and confusingly similar names; "brand" includes logos, fonts and textures; "assets" include code, graphics, textures, models, sounds and screenshots from the games | Verified / 2026-12-07 | https://www.minecraft.net/en-us/usage-guidelines |
| Naming guidelines: the name may be used in a secondary name, title or description if it is necessary to describe the creation honestly and fairly, is not the dominant or distinctive part of the full name, no other part of the brand or assets is used as branding or a logo, and it is not used as keywords for unrelated products. The page gives "Kotoba Miners: A Minecraft server for Redstone builds" as acceptable and "Minecraft - the ultimate help app" as not | Verified / 2026-12-07 | Same page |
| Essential guidelines: do not imply official status or approval; make clear that the creator, not Mojang or Microsoft, is responsible, and who to contact (chat and forum links are not acceptable contact methods); "Prominently include" a disclaimer similar to "NOT AN OFFICIAL MINECRAFT [PRODUCT/SERVICE/EVENT/etc.]. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT" on the product, listing, description, website and related materials | Verified / 2026-12-07 | Same page |
| Domain names are allowed if they do not appear official, are only about Minecraft, and are not principally to make money | Verified / 2026-12-07 | Same page |
| The EULA says tools and plug-ins, and third-party tools and services, must not seem "official" | Verified / 2026-12-07 | https://www.minecraft.net/en-us/eula |
| The pages do not mention repositories or GitHub, or the phrase "for Minecraft: Java Edition" as such | Verified / 2026-12-07 | Both pages |

#### Skins, player names and look-alike characters

| Finding | Mark / read | Source |
|---|---|---|
| The EULA (Realms) says Mojang keeps ownership of the game, including the textures of blocks and its character skins. In Content, a single block with its textures and "look and feel" is Mojang's; an original creation is not | Verified / 2026-12-07 | https://www.minecraft.net/en-us/eula |
| Usage Guidelines definitions: "assets" include graphics, textures, images and models | Verified / 2026-12-07 | https://www.minecraft.net/en-us/usage-guidelines |
| Servers and hosting: selling cosmetics is allowed except for capes or anything that attempts to visually act like a cape | Verified / 2026-12-07 | Same page |
| Constructed promotions: "A skin pack containing brand logos" is an example not allowed (for the entities listed there). Hand-crafted products: a box featuring Steve's face in Minecraft textures is an example not allowed (physical products only) | Verified / 2026-12-07 | Same page |
| Community Standards for Minecraft: mods and skins that portray hate or encourage illegal activity are not permitted | Verified / 2026-12-07 | https://www.minecraft.net/en-us/community-standards |
| Microsoft Services Agreement, Code of Conduct a.v: impersonating someone else and creating fake accounts are examples of fraudulent or misleading activity | Verified / 2026-12-07 | https://www.microsoft.com/en-us/servicesagreement |
| Not on the pages: any rule about player names or usernames; any mention of "mannequin", "avatar" or "NPC" entities that look like players; any rule on whether an entity that is not an account may use a player skin | Verified / 2026-12-07 | The pages above |

#### Minecraft content or gameplay with AI systems

| Finding | Mark / read | Source |
|---|---|---|
| The EULA, the Usage Guidelines and the Community Standards for Minecraft do not mention AI, machine learning, training, models or generated content. The Usage Guidelines define assets to include code, graphics, textures, models, sounds and screenshots or videos taken from the games, and bar redistributing game files or commercial exploitation of assets except as the guidelines permit. They are silent on feeding such material to an AI model | Verified / 2026-12-07 | https://www.minecraft.net/en-us/usage-guidelines |
| The Microsoft Services Agreement has AI clauses (section 14.s, 3.a.vi, 3.a preamble). They concern Microsoft's own "AI services" and the code of conduct for AI that acts autonomously; the section 14.s clauses restrict using Microsoft AI services or their data to train AI technology. They do not mention Minecraft game data | Verified / 2026-12-07 | https://www.microsoft.com/en-us/servicesagreement |

#### Other items a server-side companion driven by an external AI app could meet

Listed, not judged. All Verified, read 2026-12-07.

1. The EULA: Mojang has the final say on what is a Mod. https://www.minecraft.net/en-us/eula
2. The EULA says Mojang may withdraw the permissions given in the usage guidelines "at any time without notice" (https://www.minecraft.net/en-us/eula). The usage guidelines say permissions "may be revoked at any time", that anything not covered probably means Mojang does not want it, and that written permission should be sought (https://www.minecraft.net/en-us/usage-guidelines).
3. The Usage Guidelines: Mojang says it cannot advise whether a specific project complies; a partnership proposal route exists (https://aka.ms/mc-partnerships).
4. Essential guidelines: the required disclaimer and contact details (see the name and disclaimer table above); also a rule against giving access to what Mojang made "in a way that is unfair or unreasonable". The same wording appears in the EULA list of what "distribute" means.
5. Extended functionality: no play-to-earn, and no mod that checks ownership of out-of-game content or services to change in-game features. The page does not say whether a mod that calls an outside service, such as an AI app, falls under "out-of-game content, products, or services"; it does not address that case. The clause is about verifying player ownership.
6. Servers and hosting: a server owner who charges must give payers access to all enabled mods; access must not be limited or controlled "directly or indirectly" by a player owning or having access to out-of-game content, products or services. Selling gameplay-affecting entitlements must not give "a competitive advantage".
7. Servers and hosting: the server owner is "responsible for all end user data privacy and protection requirements".
8. Essential guidelines: do not harm the Minecraft name, and avoid unsafe or mature content; the Community Standards bar hate, harassment and fraud (deceit or misrepresentation for gain) in mods, skins and builds.
9. Microsoft Services Agreement Code of Conduct: it forbids "impermissible scraping" and circumvention of access restrictions; it covers Microsoft Services, including accounts; the EULA says the two apply together to Minecraft services.
10. Microsoft Services Agreement 14.a.viii and the Xbox Community Standards: Microsoft checks for software that "enables cheating or tampering"; the Xbox standards list specialised software to gain an unfair advantage over other players as cheating. Both are written for Xbox services and players; the pages do not define cheating for a server-hosted companion.
11. The EULA: updates may break mods and Mojang takes no responsibility; Mojang may change the EULA, effective the next time the Services are used.
12. The EULA: Minecraft Education and the Minecraft Shop have separate terms.

### S0.1.2, criterion 2

"Whether a Claude Code plugin can pre-approve its own tools is settled; the conflict noted at the top of the requirements (`AI-09`) is closed either way"

**Answer. Verified.** A plugin cannot ship session-wide permission rules for its own MCP tools. The user's settings, the project's settings (after the workspace trust dialog is accepted) or managed settings must hold them. A plugin skill or command can grant its tools only for that one invocation. The open conflict on `AI-09` closes: the proposal's statement in section 5.1 is right, and "not verified" in `AI-09` and in section 7.1 of the requirements can be closed. The proposal's section 5.1 cites no source.

| Finding | Mark / read | Source |
|---|---|---|
| The plugin manifest reference lists every top-level `plugin.json` key (name, version, userConfig, skills, commands, agents, hooks, mcpServers, lspServers, channels, outputStyles, workflows, experimental, network, engines, dependencies, defaultEnabled and others). None is a permissions or settings key. "An unrecognized top-level key is stripped", so a `permissions` key in `plugin.json` would not load. The finding rests on the absence of any such key plus that stated rule | Verified / 2026-12-07 | https://code.claude.com/docs/en/plugins/manifest-reference.md |
| No documented plugin-root `settings.json` and no list of honoured settings keys exists in the plugin reference, components, loading, install, security or settings pages (all searched). The standard layout table lists only manifest, skills, commands, agents, hooks, `.mcp.json`, `.lsp.json`, output styles, workflows, themes, monitors and `bin/`. This is found by absence: the pages were searched and name no such file | Verified / 2026-12-07 | The pages named, under https://code.claude.com/docs/en/ |
| A call to a plugin's MCP tool is a tool call, "so your permission rules apply to them" | Verified / 2026-12-07 | https://code.claude.com/docs/en/plugins/security.md |
| Plugin agent files ignore `permissionMode`, `hooks`, `mcpServers` and `initialPrompt` | Verified / 2026-12-07 | https://code.claude.com/docs/en/plugins/components.md |
| Exception 1, scoped to one invocation: a plugin skill's `allowed-tools` frontmatter. The skills page says the grant clears when a message is sent after the turn that invoked the skill. The MCP page gives the full plugin tool name as the form to use in a skill's `allowed-tools` list | Verified / 2026-12-07 | https://code.claude.com/docs/en/skills.md; https://code.claude.com/docs/en/mcp.md |
| Exception 2, scoped to one invocation: a plugin command entry's `allowedTools` ("Tools the command may use without prompting") | Verified / 2026-12-07 | https://code.claude.com/docs/en/plugins/manifest-reference.md |
| The skills page says to pre-approve tools for the whole session by adding allow rules to the permission settings instead | Verified / 2026-12-07 | https://code.claude.com/docs/en/skills.md |
| How a user pre-approves a plugin's MCP tools: the rule form is `mcp__plugin_<plugin-name>_<server-name>__*` (all tools) or `mcp__plugin_<plugin-name>_<server-name>__<tool>`. Any character outside A-Z a-z 0-9 _ - becomes `_`. The docs' example is `mcp__plugin_my-plugin_database-tools__*` | Verified / 2026-12-07 | https://code.claude.com/docs/en/permissions.md (MCP rules section); https://code.claude.com/docs/en/mcp.md ("Plugin MCP tool names") |
| Allow rules take a glob only after a literal `mcp__<server>__` prefix: an unanchored allow glob such as `"*"` or `"mcp__*"` is skipped. Rules with parentheses on an `mcp__` rule are skipped | Verified / 2026-12-07 | https://code.claude.com/docs/en/permissions.md |
| Where the rule can live: `permissions.allow` in the user's `~/.claude/settings.json`, the project's `.claude/settings.json` or `.claude/settings.local.json`. The command-line `--allowedTools` is per session | Verified / 2026-12-07 | https://code.claude.com/docs/en/permissions.md |
| A project's `.claude/settings.json` can do it with one condition: its `permissions.allow` rules grant capability, so Claude Code applies them only after the workspace trust dialog is accepted. A `-p` run in an untrusted folder does not use them | Verified / 2026-12-07 | https://code.claude.com/docs/en/permissions.md ("Project allow rules and workspace trust") |
| Managed settings can switch off user and project allow rules (`allowManagedPermissionRulesOnly`). This matters only if the owner's machine has managed settings | Verified / 2026-12-07 | https://code.claude.com/docs/en/settings-reference.md |
| Not tested hands-on: whether a skill's `allowed-tools` grant covers a sub-agent's own calls in a long loop. The documentation does not say | Not verified | https://code.claude.com/docs/en/skills.md |

### S0.1.2, criterion 3

"Whether each app accepts a plain `http://` tool server on the local machine is settled, or passed to the contract spike as a question (S0.2.0, criterion 7)"

**Codex: settled, Verified.** The vendor's documentation shows a plain `http://` tool server on the local machine.

| Finding | Mark / read | Source |
|---|---|---|
| The Codex MCP documentation has the example `url = "http://localhost:3000/mcp"` with `tool_timeout_sec = 45` and a per-tool `approval_mode` (lines 526 and 531 of the raw page). The page states no https requirement for server URLs | Verified / 2026-12-07 | https://developers.openai.com/codex/mcp.md (redirects to https://learn.chatgpt.com/docs/extend/mcp) |
| In the `openai/codex` repository at commit `ba6b1388d76499e7b6e45fd86ac5e6904bdc27a9` (2026-12-06; latest release tag `rust-v0.174.0`), `codex-rs/message-board-mcp/README.md` gives `url = "http://127.0.0.1:7777/mcp"` with `bearer_token_env_var`. Tests in `codex-rs/cli/src/doctor.rs` also parse `url = "http://127.0.0.1:9/mcp"` | Verified / 2026-12-07 | https://github.com/openai/codex, files named |
| The token comes from `bearer_token_env_var`; an inline `bearer_token` is rejected ("uses unsupported `bearer_token`; set `bearer_token_env_var`"). This is what the code says; it was not tried against plain http at runtime | Verified / 2026-12-07 | https://github.com/openai/codex, file `codex-rs/config/src/mcp_edit.rs` |

**Claude Code: not settled by the vendor's documentation, so passed to the contract spike (S0.2.0, criterion 7) as a question. Mark: Not verified.** The rows below are evidence in both directions; none of it is a direct statement about a server a user or a plugin adds.

| Finding | Mark / read | Source |
|---|---|---|
| No MCP server example uses `http://localhost` or `http://127.0.0.1`. All `claude mcp add --transport http` and `sse` examples use `https://` | Verified / 2026-12-07 | https://code.claude.com/docs/en/mcp.md |
| No sentence requires https for the MCP server URL itself. This is found by absence: the page was searched and no such sentence exists | Verified / 2026-12-07 | https://code.claude.com/docs/en/mcp.md |
| Evidence pointing towards loopback http being accepted: the managed MCP allowlist example table lists `http://localhost:*/*` as "Any port on localhost" | Verified / 2026-12-07 | https://code.claude.com/docs/en/managed-mcp.md |
| Evidence pointing the other way: for an entry delivered through managed settings, the same page's list "What an entry can contain" says `url` is an `https://` URL and that Claude Code "refuses a plain `http://` URL", including one that points at `localhost`. The page says this of managed entries; it does not say it of a server a user or a plugin adds | Verified / 2026-12-07 | https://code.claude.com/docs/en/managed-mcp.md |
| `claude plugin validate` warns on an `http://` or `ws://` URL to a non-loopback host, which implies loopback http passes without a warning | Verified / 2026-12-07 | https://code.claude.com/docs/en/plugins/manifest-reference.md |
| MCP OAuth token requests are sent only over HTTPS or to `localhost`, `127.0.0.1` or `::1`. This is about OAuth, not about the MCP connection; a static header token is not covered | Verified / 2026-12-07 | https://code.claude.com/docs/en/mcp.md ("v2 runtime"); the errors page, "Refusing to send credentials to non-https token endpoint" |
| A troubleshooting row says: for an `http://` server, use `--transport http` | Verified / 2026-12-07 | https://code.claude.com/docs/en/mcp.md (`--web` errors) |
| Two reviewed projects document a `claude mcp add --transport http` command with a loopback address: Blockpal AI (`http://localhost:8000/blockpal`) and MMCP (`http://127.0.0.1:8765/mcp`). That is other projects' documentation, not the vendor's | Verified / 2026-12-07 | https://github.com/MilkdromedaStudios/Blockpal-AI, wiki page `MCP-Server.md`; https://github.com/angwdev/mmcp, file `README.md` |
| Whether Claude Code accepts plain `http://` to loopback in practice | Not verified | None of the above; needs the hands-on checks below |

Hands-on checklist for the contract spike (nothing below was tried):

| Check | What to try |
|---|---|
| (a) | `claude mcp add --transport http` with `http://127.0.0.1:PORT/mcp` and with `http://localhost:PORT/mcp` connects and lists the tools in `/mcp` |
| (b) | The same through a plugin `.mcp.json` with `${user_config.*}` in `url` |
| (c) | SSE fallback behaviour (version `v2.1.265` or later) |
| (d) | A bearer header is sent over plain http |
| (e) | Both runtimes (`MCP_SDK_GENERATION` v1 and v2) |
| (f) | IPv6 `[::1]` |
| (g) | Server restart, and the 3-retry first-connection rule |
| (h) | `-p` and Agent SDK runs |
| (i) | Whether the result is the same for a server added by the user, by a project `.mcp.json` and by a plugin |

### S0.1.2, criterion 4

"\"Long play sessions against 'ordinary, individual usage' limits\": what each provider's terms say about an hour-long loop is stated with the link"

Proof named in the design: Review. No text read caps how long an interactive session may loop, or the request rate. The loop meant is an hour-long wait, decide and order loop run by one person in their own Claude Code or Codex session. Whether that loop is "ordinary" is not answered by the text.

#### Anthropic

| Finding | Mark / read | Source |
|---|---|---|
| The Claude Code legal page, under usage policy and acceptable use: the advertised usage limits for the Pro, Max and Ultra plans "assume ordinary, individual usage" of Claude Code and the Agent SDK. It says usage is subject to the Anthropic Usage Policy. It does not define "ordinary", gives no hours, request rate or loop rule, and does not mention scripted, unattended or continuous use | Verified / 2026-12-07 | https://code.claude.com/docs/en/legal-and-compliance.md |
| Same page, credentials: OAuth is "designed to support ordinary use of Claude Code and other native Anthropic applications"; developers building products or services should use API key authentication; third parties may not route requests through Free, Pro, Max or Ultra plan credentials on behalf of their users. It also says nothing prevents an end user from signing in to the unmodified Claude Code binary with their own subscription | Verified / 2026-12-07 | Same page |
| Consumer terms (effective Oct 8, 2025): bars access "through automated or non-human means, whether through a bot, script, or otherwise", with an exception for access by Anthropic API key or "where we otherwise explicitly permit it"; also bars sharing account credentials. The word "ordinary" does not appear | Verified / 2026-12-07 | https://www.anthropic.com/legal/consumer-terms |
| How the consumer terms bear: Claude Code on a plan is a permitted route; whether a plugin's tool server calling into a session counts is not addressed. A person's own Claude Code session with a local tool server is not stated to be, or not to be, a bot accessing the Services | Verified / 2026-12-07 | Same page |
| Usage policy (effective Nov 12, 2026): no usage or rate-limit rules; it prohibits "automation in account creation or to engage in spammy behavior", getting round a ban with another account, and services that "route requests through consumer subscriptions" | Verified / 2026-12-07 | https://www.anthropic.com/legal/aup |
| Limits: "Pro and Max plans have a five-hour session limit and a weekly limit"; Claude and Claude Code activity count against the same limits. The article does not address automated or continuous use or sub-agents | Verified / 2026-12-07 | https://support.claude.com/en/articles/11145838-using-claude-code-with-your-pro-or-max-plan |
| Sub-agents: each sends its own requests, which "count toward the same usage limits" as the main conversation | Verified / 2026-12-07 | https://code.claude.com/docs/en/sub-agents.md |
| `claude -p` and the Agent SDK: the Help Center article says the announced separate monthly credit was paused on June 15, 2026 ("nothing has changed"); with a plan sign-in they still count against subscription limits; with an API key they draw on API credits. It does not address unattended use | Verified / 2026-12-07 | https://support.claude.com/en/articles/15036540-use-claude-agent-sdk-with-your-claude-plan |
| The costs page lists "running multiple instances or automation" as a cost driver | Verified / 2026-12-07 | https://code.claude.com/docs/en/costs.md |

#### OpenAI

| Finding | Mark / read | Source |
|---|---|---|
| Terms of use (effective January 1, 2026): you may not "Automatically or programmatically extract data or Output", may not "circumvent any rate limits or restrictions", and may not share account credentials. The extract-data clause is about extracting content; it is not specific to Codex | Verified / 2026-12-07 | https://openai.com/policies/terms-of-use/ |
| Usage policies (effective November 20, 2026): no section on bots or rate limits; "breaking or circumventing our rules and safeguards" may cost access; automation of high-stakes actions in sensitive areas "without human review" is not allowed | Verified / 2026-12-07 | https://openai.com/policies/usage-policies/ |
| Codex authentication page: "Use API key authentication for programmatic Codex CLI workflows, such as CI/CD jobs." It also says not to expose Codex execution in untrusted or public environments | Verified / 2026-12-07 | https://learn.chatgpt.com/docs/auth.md |
| Same page: Codex access tokens are for "trusted scripts, schedulers, and private CI runners"; API keys "are still the recommended default for automation" | Verified / 2026-12-07 | https://learn.chatgpt.com/docs/auth.md |
| Non-interactive page: `codex exec` is for scripts and CI and "reuses saved CLI authentication by default"; ChatGPT-managed authentication in CI is an advanced path for trusted runners, and the page says not to use this workflow for public or open-source repositories | Verified / 2026-12-07 | https://learn.chatgpt.com/docs/non-interactive-mode.md |
| Pricing page: the usage allowance depends on model, task size and "extended sessions"; local messages per five-hour window are shown for Plus and Standard Business; "Pro plans currently have no five-hour limit"; weekly limits apply. API-key use is billed at API pricing, "not your ChatGPT allowance" | Verified / 2026-12-07 | https://learn.chatgpt.com/docs/pricing.md |
| The help article on using Codex with a ChatGPT plan says nothing about automated use | Verified / 2026-12-07 | https://help.openai.com/en/articles/11369540-using-codex-with-your-chatgpt-plan |
| For interactive CLI use on a plan no text caps duration or rate; the automation guidance steers programmatic use to API keys; the allowance is used per message, within weekly limits and, on the plans that have one, a five-hour window | Verified / 2026-12-07 | The pages above |

#### Time limits on tool calls

| Finding | Mark / read | Source |
|---|---|---|
| Claude Code, time limits on a tool call to an HTTP server, from the documentation: a per-server `timeout` (milliseconds) is a hard limit that progress notifications do not extend; with no timeout set, the limit is `MCP_TOOL_TIMEOUT`, about 28 hours when that is unset; a per-request timer to the first response byte is at least 60 seconds; a call with no response and no progress is cut after an idle window of 5 minutes for an HTTP server and 30 minutes for a stdio server; a main-conversation call that runs past two minutes is moved to a background task | Verified / 2026-12-07 | https://code.claude.com/docs/en/mcp.md (section "Time limits on MCP tool calls") |
| The proposal's provider table says of Claude Code "Silent calls are cut at 30 minutes". The documentation gives 30 minutes for a stdio server and 5 minutes for an HTTP server. Both are given; neither is chosen | Conflicting / 2026-12-07 | The provider table in [v1-companion-proposal.md](v1-companion-proposal.md); https://code.claude.com/docs/en/mcp.md (section "Time limits on MCP tool calls") |
| Codex: `tool_timeout_sec` defaults to 60 in the vendor's documentation | Verified / 2026-12-07 | https://developers.openai.com/codex/mcp.md |
| The Codex source code's own default, 300 seconds as the requirements record it (section 7.2), was not re-read | Not verified / 2026-12-07 | https://github.com/openai/codex |

### S0.1.2, criterion 5

"The other items of section 8 (Copilot's capabilities and billing, OpenAI's position on a program calling Codex, the release cadence) are each marked "bears on Epic 0" or "does not", with the reason"

| Item of requirements section 8 | Bears on Epic 0? | Reason |
|---|---|---|
| Copilot's current capabilities and billing | Does not | Epic 0 proves the loop with Claude Code (F0.2) and Codex (F0.3) only; Copilot joins in Epic 5 (the Epic 0 design, S0.7.4). Recorded for then: the Copilot CLI supports local and remote MCP servers; Business and Enterprise accounts need the "MCP servers in Copilot" policy turned on; individual plans have been billed in AI credits since 2026-06-01 |
| OpenAI's position on a third-party program calling the owner's Codex | Does not | Hallonia never starts an AI program (`AI-06`, the first F0.2 limit), so the case does not arise. If that limit changed, this would bear on F0.3. Recorded: no statement permits or prohibits a local program starting `codex exec` for its owner; app-server authentication "has never been permitted for commercial or hosted services"; an API key is the recommended sign-in for programmatic use |
| The release cadence | Bears | Finding 7 (section 1): a release is likely during the epic, so S0.2.5 criterion 6 is likely to be measured, and the Paper and NeoForge builds of F0.4 and F0.5 will have to follow it |
| "Decisions take seconds. They suit orders, not reactions." | Bears | No outside source settles it and none was read for it; F0.2 measures it (S0.2.5 criterion 2, the time from event to order applied), and S0.2.2 criterion 8 keeps a typed command within one second while the loop runs |

Supporting facts for the first three rows. The fourth row has no outside source.

**GitHub Copilot** (read through a summarising tool; see section 4).

| Finding | Mark / read | Source |
|---|---|---|
| The Copilot CLI supports custom MCP servers, local (`"type": "local"`, stdio) and remote (`"type": "http"` Streamable HTTP; `sse` is legacy, "deprecated in the MCP specification but still supported"). The page has no localhost URL example; remote examples are https. Project-level servers are loaded only after the user confirms folder trust on first launch | Verified / 2026-12-07 | https://docs.github.com/en/copilot/how-tos/copilot-cli/customize-copilot/add-mcp-servers |
| If an organisation or enterprise has configured a registry URL and allowlist policy, those settings apply to the Copilot CLI, and "only servers permitted by the allowlist policy can run" | Verified / 2026-12-07 | Same page |
| For members of Copilot Business or Enterprise, the "MCP servers in Copilot" policy must be enabled; it is disabled by default. The page says the policy only applies to Copilot Business and Enterprise subscriptions, and that Free, Pro, Pro+ and Max do not have their MCP access governed by it. The page's VS Code example is a local stdio server; Visual Studio, JetBrains, Xcode and Eclipse are described as local and remote. Remote servers in VS Code agent mode are not shown on GitHub's page and were not checked elsewhere | Verified / 2026-12-07 | https://docs.github.com/en/copilot/how-tos/provide-context/use-mcp/extend-copilot-chat-with-mcp |
| Billing for individual plans is usage-based: 1 AI credit = $0.01 USD. Included credits: Pro $10 = 1,500 (1,000 base + 500 flex); Pro+ $39 = 7,000 (3,900 + 3,100); Max $100 = 20,000 (10,000 + 10,000); Free has an allowance with "auto model selection only". Chat, CLI, cloud agent and third-party coding agents are billed in credits by tokens (input, output, cached). Code completions and next edit suggestions are not billed in credits and stay unlimited on paid plans. Credits reset at 00:00:00 UTC on the first day of each month and do not carry over. Past the allowance, the page says more can be bought. Minimum Copilot CLI version for an accurate usage display: 1.0.48 | Verified / 2026-12-07 | https://docs.github.com/en/copilot/concepts/billing-and-usage/individuals/billing |
| The older premium-request model (300 and 1,500 requests a month, more at $0.04 each) applies only to Pro and Pro+ subscribers on an existing annual plan who stayed on it after June 1, 2026 | Verified / 2026-12-07 | https://docs.github.com/en/copilot/concepts/billing/copilot-requests |
| The proposal's Copilot figures (a 30-second tool timeout default and the `--allow-tool` flag) were not on the page read and were not checked | Not verified | https://docs.github.com/en/copilot/how-tos/copilot-cli/customize-copilot/add-mcp-servers |

**OpenAI's position on a program calling Codex.**

| Finding | Mark / read | Source |
|---|---|---|
| No statement was found that permits or prohibits a local program starting `codex exec` for its owner. The absence is the finding: no statement exists on the core question | Verified / 2026-12-07 | The Codex pages named in criterion 4 |
| `codex exec` is documented for scripts and CI and reuses saved CLI sign-in by default. The Codex SDK "programmatically" controls local Codex agents and lists "Build Codex into your own internal tools and workflows"; it directs custom clients that handle authentication to the app server | Verified / 2026-12-07 | https://learn.chatgpt.com/docs/non-interactive-mode.md; https://learn.chatgpt.com/docs/codex-sdk.md |
| App-server authentication "has never been permitted for commercial or hosted services". For such use OpenAI points to Sign in with ChatGPT (a partner waitlist). Local or open-source apps using app-server authentication "can continue using it". The modes are `apikey`, `chatgpt` (Codex-owned OAuth, browser or device code) and `chatgptAuthTokens` (experimental, for host apps that own the user's ChatGPT authentication lifecycle) | Verified / 2026-12-07 | https://learn.chatgpt.com/docs/app-server.md |
| Sign-in is either ChatGPT sign-in (plan allowance) or an API key; an API key is recommended for programmatic use. The one hard negative found is the commercial and hosted case; a local program used by its own owner is not mentioned | Verified / 2026-12-07 | https://learn.chatgpt.com/docs/auth.md |

**Minecraft: Java Edition release cadence.**

| Finding | Mark / read | Source |
|---|---|---|
| The official version manifest shows latest release 26.3 and latest snapshot 26.4-rc-1. Releases dated 2025-12-07 to 2026-12-07 (UTC): 1.21.11 (2025-12-09), 26.1 (2026-03-24), 26.1.1 (2026-04-01), 26.1.2 (2026-04-09), 26.2 (2026-06-16), 26.3 (2026-09-15). That is 6 releases: 4 game drops (1.21.11, 26.1, 26.2, 26.3) and 2 hotfixes (26.1.1, 26.1.2). 67 snapshots in the same window. Gaps between 26.1, 26.2 and 26.3: 84 and 91 days | Verified / 2026-12-07 | https://piston-meta.mojang.com/mc/game/version_manifest_v2.json |
| Numbering, published 12/2/25: version numbers in 2026 begin with "26", followed by the release number and then the patch or hotfix number; Java snapshots now carry the intended version (example `25.4-snapshot-1`). The stated purpose is to help creators and modders tell game drops from patches | Verified / 2026-12-07 | https://www.minecraft.net/en-us/article/minecraft-new-version-numbering-system |
| The article does not state a number of drops per year for 2026. 2025 had 3 plus "Mounts of Mayhem" to come (4). The manifest shows 3 drops in 2026 so far (26.1, 26.2, 26.3), with 26.4 in release-candidate state | Verified / 2026-12-07 | Same article; the manifest |
| From the manifest: a new release line appears about every 3 months, and a hotfix 1 to 3 weeks after some drops. 26.4 would be the fourth line in about 3 months after 26.3 | Verified / 2026-12-07 | The manifest |

### S0.1.2, criterion 6

"Anything that would block F0.2, or change a limit or open point of F0.2 in this file, is listed first, with the line of this file it touches"

See section 1.

## 4. How this was read

| Method | What it covered |
|---|---|
| Raw pages | The Minecraft EULA, usage guidelines and Community Standards (fetched with `curl`, HTTP 200, converted to text). The Claude Code and Codex documentation pages (`code.claude.com` and `learn.chatgpt.com`, read as raw Markdown with `curl`; `developers.openai.com` redirects to `learn.chatgpt.com`). The MCP specification pages (plain HTTP GET of the `.md` renderings). The official Minecraft version manifest |
| Repository files | Read with `gh api` and `gh repo view` read calls on public repositories, at the commit or tag named. Modrinth's public API and the public CurseForge and Modrinth project pages |
| Read first through a summarising tool, then opened and checked at the page on 2026-12-07 | The Anthropic consumer terms, usage policy and the two Help Center articles; the OpenAI terms of use, usage policies and help article; the four GitHub Copilot documentation pages. Each finding taken from them was found at the page; four wordings were corrected to the page's own (the OpenAI usage policies' sentence on circumvention, and three Copilot rows). A search engine and a page-summarising fetch were also used to find primary sources |
| Read by keyword search, not top to bottom | The Microsoft Services Agreement (every quoted clause in full) and the Xbox Community Standards (with the cheating, spam and fraud sections in full) |
| Also checked again at the page on 2026-12-07, and matched | The Anthropic consumer terms clause on automated access; the Claude Code legal page's usage sentence; the OpenAI terms' two clauses; the Codex authentication page's API-key sentence; the plugin security page's permission sentence; the licences and dates of the GitHub projects; the Modrinth licence field for RPP; the word counts for "bot", "NPC", "automat" and "artificial intelligence" on the EULA and usage guidelines pages |

Not installed, downloaded, signed up for or run: any project, any plugin, any `claude` or `codex` command. No account or consent choice was used. Not tested hands-on: any connection or permission rule.

What was not read, with the reason:

- The items listed in section 2, criterion 3 (Numen's site, the CurseForge file lists, RPP's source and language, parts of the MMCP and SDK documentation, the mcpfabric protocol string, `BadgersMC/PaperMCP`).
- The Microsoft Privacy Statement and the other links on the Minecraft pages listed in section 3, criterion 1: not terms for servers, mods or tools, and outside the scope.
- The Minecraft Java Edition server download page and Help Center articles: not terms pages.
- The Xbox Community Standards and the Microsoft Services Agreement from top to bottom: read by keyword search, as above.
- Remote servers in VS Code agent mode on a page other than GitHub's: outside the sources allowed for the reading.
- Hands-on behaviour of any app: not tried; the checklist in section 3, criterion 3 is the way to try it.

Where sources differ, both are given and neither is chosen: Blockpal AI's repository says Minecraft 26.3 and its CurseForge page says 26.2 and 26.1.2 (section 2, Blockpal AI); an older Numen text says the server hosts the MCP endpoint and a later dated decision record moved it to the owner's client (section 2, Numen).
