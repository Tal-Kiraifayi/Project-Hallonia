# Project Hallonia: Refined Requirements

**Date:** 2 December 2026

**Note (2026-12-05):** owner decisions 14 to 21 of 2026-12-03 are in the [V1 proposal](v1-companion-proposal.md), section 2. They change G-03, O-10, X-04, C-01 and P-04, and add the V3 player whitelist. The proposal is still a draft for the owner's review, and its section 11 applies only if the proposal is accepted. Until that acceptance is recorded, this document stays authoritative; section 11 shows the intended changes.

**Note (2027-01-01):** the owner's answers of that day are in the rows they settle: O-03, B-05, P-03, P-08, P-09, PT-01, PT-03, PT-05, PT-06, H-04, X-03, Q-06, section 10 and section 12. Each is quoted once; other places link to it.

**Open conflicts** (stated, not resolved; for the owner):

- P-03 (2027-01-01) against P-02, P-04, epic 6 and proposal decision 18. Asked whether profiles are text files in the owner's folder, the owner answered with the Book of Life, a book in the companion's pack that a file stands behind. The same day epic 6, which loads profile files from the owner's folder or repository, was confirmed as listed, and the owner's pages in the book were said to do nothing yet. So how a profile is written and loaded in V1 is open.
- The Book of Life's second page: the owner asked for all logins; one page holds 13, and the design proposes to count a second login within 120 seconds as the same visit ([design](book-of-life-design.md), section 8, question 1). Open.
- Closed 2026-12-06. AI-09 and section 7.1 say "whether a plugin can pre-approve its own tools was not verified"; the proposal, section 5.1, says a plugin cannot approve its own tools. The research of Epic 0 settled it ([prior art and outside rules](epic-0-prior-art-and-outside-rules.md), finding 1, Verified): a plugin cannot; one allow rule in the owner's own or the project's settings approves the tools once. The proposal's section 5.1 stands, and AI-09 holds through that rule. The owner closed the conflict on that basis.
- "V2" means the mode roadmap here (section 9). In the proposal it means the behaviour version: crafting, gathering and hunger (decision 8, section 4.1). Open.
- Closed 2026-12-08. G-09 ("minion and cohort will be server side, but auto requires client side") against G-03, against proposal decisions 15 to 18 and 20, and against the roadmap's "Later" row: the owner answered the questions it raised the same day (section 12, items 13 to 17; the Epic 0 design, decisions 40 to 45).

**Purpose of this file:** a self-contained handover of everything decided, proposed, verified and still open for Hallonia, so a fresh session can build the project management structure (epics, features, user stories, work items) from it.

## How to read this file

Every requirement carries a status:

| Status | Meaning |
|---|---|
| **Confirmed** | The owner decided this in the planning session. |
| **Proposed** | Claude's recommendation. The owner has not confirmed it yet. |
| **Verified** | Checked against outside sources. Section 7 gives the evidence and its limits. |
| **Open** | Undecided or untested. |

The owner accepted the new direction ("rescope Hallonia along this"). The details of the rescope were still awaiting confirmation when this file was written. Section 12 lists the decisions that are open. Section 13 lists everything that changed or was dropped, with the reason.

---

## 1. Summary

Hallonia lets a player bring AI-directed companion bots into Minecraft: Java Edition, using the AI subscription they already pay for.

It has two parts:

1. **Game side:** a Paper plugin and a NeoForge mod, built on one shared Java core. They run the bots inside the server, carry out orders, enforce limits, and expose a set of tools.
2. **AI app side:** a plugin for the AI apps the owner already uses (Claude Code first, then Codex, then Copilot). The owner drives their bots from inside that app. The AI calls the game's tools.

The game handles movement and combat every tick. The AI is asked only for decisions. Hallonia never touches the owner's AI subscription credentials.

## 2. Background and goals

- Hallonia replaces an earlier project, Geldar, which the owner scrapped. Geldar ran each bot as a separate network client in its own container (1 CPU and 2 GB each) with about 24,000 lines of TypeScript. None of that code carries over.
- **Original premise (Confirmed):** "the AI du jour" connects through a standard connector in the core plugin (Paper) or mod (NeoForge). The connector optimises actual AI use while driving bots in Minion, Cohort or Auto mode.
- **No paid API credits (Confirmed):** owners use their AI subscriptions. Subscription users are the people most likely to use a game-based service.
- **Do not reinvent (Confirmed as the reason for the rescope):** use what the AI apps already provide, such as sign-in, chat, sessions, settings and sub-agents.

## 3. Core outcomes: the three experiences

The modes are modelled on Guild Wars.

| Mode | Guild Wars equivalent | AI sessions to bots | Character | Side (G-09) | Status |
|---|---|---|---|---|---|
| **Minion** | Henchmen | 1 session drives 1 to 5 bots toward a shared goal | In-server NPC | Server side | Confirmed, V1 |
| **Cohort** | Heroes | 1 session drives 1 bot, with more capability | In-server NPC | Server side | Confirmed, V1 after Minion |
| **Auto** | None (an independent player) | 1 dedicated session, 1 character | A real player on its own Minecraft account | Requires the client side | Confirmed, V2 backend, V3 testing |

- **Minion** bots share one AI's attention, so each gets less AI thought and the game's own behaviour carries more.
- **Cohort** bots each get a full session. This is the "hero, not henchman" difference.
- **Auto** uses up the AI's whole attention. The owner described it as encouraging "a lot more meta thought and dialogue and rumination" so the AI thinks independently while it plays.

## 4. How Hallonia works (rescoped)

1. The owner joins a Hallonia server with their normal Minecraft account. The server verifies them with Mojang as it does every player.
2. The owner runs an in-game command and gets a link code.
3. In their AI app, the owner installs the Hallonia plugin and enters the link code. The plugin now reaches that server's tools as that owner.
4. The owner asks the AI app to start bots from their bot profiles. The game checks points first.
5. Each AI session is a sub-agent inside the owner's AI app:
   - Minion: one sub-agent drives a squad of 1 to 5 bots.
   - Cohort: one sub-agent per bot, with that bot's profile as its instructions.
   - Auto (later): one dedicated long-running conversation.
6. The sub-agent calls a "wait for the next event" tool. The game answers when something needs a decision. The AI decides, sends an order, and waits again.
7. Between decisions the bots act on their current orders using game-side behaviour.
8. When the owner leaves the server, their bots leave too.

## 5. Requirements

### 5.1 Game and platforms

| ID | Requirement | Status |
|---|---|---|
| G-01 | Minecraft: Java Edition only. Bedrock is out of scope. | Confirmed |
| G-02 | Paper and NeoForge are two ways to run the same game. Hallonia ships a Paper plugin and a NeoForge mod on one shared Java core, each with a thin adapter. No other platform is supported. | Confirmed. Changed 2026-12-29 ([decision record 13](decisions/0013-v1-comes-out-for-paper-first.md)): the release order is Paper in V1, NeoForge in the next release; the scope stays the two platforms. Owner, 2026-12-06: "We can simply define scope as ONLY Paper and NeoForge are supported here. Vanilla is depreciated too long to be worth the effort." For unmodded clients see G-03 |
| G-03 | Server-only. Players with unmodded clients are not blocked from joining, but their experience is not guaranteed: Hallonia does not own that domain. (Until 2026-12-06 this read "Players with unmodded clients must be able to join.") Client-side features are a separate project, started after Hallonia has a stable long-term release. | Confirmed. Owner, 2026-12-06: "if they aren't using the mod, the support is not guaranteed. Not a block just not owning that domain". Since 2026-12-08 this row is read with the owner's answers of that day (the Epic 0 design, decisions 41 to 44): asked whether "not guaranteed" still holds for Minion and Cohort, the owner chose "No, they're supported (Recommended)", so they are supported for a player with an unmodded game (as a reading, "not guaranteed" then covers only what requires the client side, G-09); asked when Auto's client side is built, the owner chose "Build with Auto (Recommended)", which supersedes this row's last sentence, and the roadmap's "Later" row, for Auto (A-10). The row's own text is left as it was written |
| G-04 | Players without the mod in their game may join a NeoForge server that runs Hallonia and have what is server side (G-09), as on Paper. The means: the NeoForge mod adds no new entity types and no required network messages, so unmodded clients can still join. | Confirmed for the first sentence: owner, 2026-12-08, to that question, chose the answer put as "Yes, let them join (Recommended)". The means is Proposed (constraint Verified). Not yet Tested for Hallonia: no unmodded game has joined its NeoForge server (the Epic 0 design, S0.4.1, criterion 1) |
| G-05 | Pin one Minecraft version that both platforms support and move both adapters together. Both had stable builds for 26.3 at the time of writing. | Proposed (versions Verified) |
| G-06 | The server runs in normal online mode. | Proposed |
| G-07 | Folia (a Paper variant) is not supported in V1. | Proposed |
| G-08 | World and entity changes run on the main server thread. AI and network work runs off it and hands results back. | Proposed (rule Verified) |
| G-09 | Two sides. Minion and Cohort are server side; Auto requires the client side. A side is where the software runs. Owning a Minion or Cohort companion works with an unmodded game, on Paper and on NeoForge; only Auto needs the mod. | Confirmed. Owner, 2026-12-08, asked what "if you are using the mod" covered in the ruling on where a companion appears at login (the Epic 0 design, decisions 38 and 39): "The original context here was because in doggo we allow players without the mod to interact but not have the owner features because it required advanced fx on client side too which paper didn't support", then "So like doggo, minion and cohort will be server side, but auto requires client side". (Author's note: Doggo is another Minecraft mod; nothing here changes it.) Asked which meaning "side" has in those words, where the software runs or whose side something is on (the meaning the owner gave on 2026-12-03, proposal decision 16), the owner chose "Where software runs (Recommended)"; as the answer was put, the 2026-12-03 meaning stays for settings and operations (design decision 45). Whether a player who runs Minion or Cohort companions needs software in their game (design decision 42): asked first with the recommendation alone, the owner chose "No game software (Recommended)"; asked again with the other reading set out (in Doggo, players without the mod do not have the owner features), chose "Yes, like Doggo owners"; shown what that would mean here (Paper has no client mod, so nobody on Paper could own a companion, and everything the Epic 0 demo shows is an owner's feature), chose "No, Paper owners stay unmodded", which was put as: "Owning works unmodded on Paper and NeoForge; only Auto needs the mod." The last answer governs. Proposed, each a reading: server side is then the Paper plugin or the NeoForge mod on the server, and client side is software in the player's Minecraft game; every epic, feature and story names its side (Q-07); the plugin in the owner's AI app is needed for every mode as before and is on neither side in this sense. The two are called sides here, not tiers: "tier" is already in use for a mode (proposal decision 18, the owner: "the minion tier"). With A-09, as a reading: the sessions an Auto player starts are Minion or Cohort sessions, so server side. See also G-03, G-04, A-10 and section 12, items 13 to 17 |

### 5.2 Owner, identity and link

| ID | Requirement | Status |
|---|---|---|
| O-01 | The owner is a real person. Their Minecraft account is the primary key, stored by its permanent ID, not its name. | Confirmed |
| O-02 | Every bot belongs to an owner. Limits are counted against that owner's AI connection. | Confirmed |
| O-03 | The owner proves their account by joining the server and running an in-game command, which gives a link code. They type it on a page in the browser, not in the AI app. | Confirmed for where the code is typed (owner, 2027-01-01, [decision record 15](decisions/0015-the-link-code-is-typed-on-a-browser-page.md)); the rest Proposed. To be tried with two AI apps first |
| O-04 | No offline mode. Hallonia needs internet for the owner's AI provider and for the server's Mojang verification. | Confirmed |
| O-05 | Bots start only after their owner's verified join. | Confirmed |
| O-06 | When the owner logs out, all their bots leave. Their sessions finish, and points are released after the finish is validated. | Confirmed |
| O-07 | Hallonia never collects, stores or routes AI provider credentials. | Proposed (provider rule Verified) |
| O-08 | An owner may have more than one AI connection, for example Claude, Codex and Copilot. Each has its own budget. | Confirmed |
| O-09 | The number of connections per owner is left undefined until testing or integration requires a limit. | Confirmed |
| O-10 | Each server operator can set a cap per owner. Hallonia can't see AI accounts, so the per-connection budget alone can't limit an owner. | Proposed |

### 5.3 Bots: bodies

| ID | Requirement | Status |
|---|---|---|
| B-01 | Minion and Cohort bots are NPCs that live inside the server. They are not Minecraft accounts and not network clients. | Confirmed |
| B-02 | Bots are player-shaped and use Minecraft's built-in default skins in V1 to V3. Custom skins come in V4. | Confirmed. Nine built-in skins (`Skins.BUILT_IN`) are built. The default skin, "sunny", was seen in a client on 2026-12-03 (manual case APP-01). Changing skin (APP-02) is not run yet. |
| B-03 | Bots follow the rules of ordinary NPCs, with adjustments suited to their role. | Confirmed |
| B-04 | Bots carry custom items suited to their role. | Confirmed |
| B-05 | Bots walk, follow, hold a position, guard and fight hostile mobs without an AI call. They keep working when the AI is slow or the owner's allowance has run out. | Proposed. Guard is Confirmed for V1: owner, 2027-01-01, on a button: "Yes, guard one place (Recommended)": "It fights hostile mobs near the spot, then walks back to it. Patrols come later." Not built |
| B-06 | Bots are visible to unmodded players on both platforms. | Proposed |
| B-07 | Prefer public platform tools. Avoid game internals in V1, because they must be rebuilt for every Minecraft release. | Proposed |
| B-08 | A bot cannot take the name or ID of a real player. | Proposed |

### 5.4 Bots: profiles and lifecycle

The owner's model is "Cylons": there are bot types, like model numbers, and many copies of each.

| ID | Requirement | Status |
|---|---|---|
| P-01 | A **bot profile** is a bot type. A **bot** is one running instance of a profile. One profile can have many bots. | Confirmed |
| P-02 | Owners write their own profile files and keep them where they choose, for example a GitHub repository. | Confirmed |
| P-03 | The process for bringing profiles into use is to be decided. | Answered in part, 2027-01-01: what a companion is and what happens to it is kept in its [Book of Life](book-of-life-design.md) (P-08). How a profile is loaded stays open: see Open conflicts, at the top |
| P-04 | Profiles are instruction files the AI app reads (skills or sub-agent definitions), kept in the owner's folder or repository. | Proposed |
| P-05 | Points are checked before any bot starts from a profile. | Confirmed |
| P-06 | Several bots from the same profile can run at once. | Confirmed |
| P-07 | The server caches what it needs about the bots an owner has started ("bot owner profile cache"). What is cached, and how it relates to live points and session state, needs a spike. | Confirmed as a spike |
| P-08 | Each companion has a Book of Life: a real book in its pack, drawn from one log that keeps everything. Name and first day, logins, facts, six pages for its owner, then a diary of jobs, deaths and errors. Copies are free and can't be sold. | Confirmed (owner, 2027-01-01; the words and the design: [Book of Life](book-of-life-design.md)); the diary shows places and the owner's words, with a switch (the same page, A10). Built and, by its server checks, Tested on Paper in server run 199 at a0906d39, 2027-01-01, not seen in a client: the log that is always on and `/companion book`, which tells the newest entries in chat, and the book in the pack, its copies and its owner's pages. Not built on the mod |
| P-09 | After a death the companion goes on by itself with the job it had, every time, until its owner gives another order. The cause of death and the job are written in its Book of Life. | Confirmed (owner, 2027-01-01; [design](book-of-life-design.md), section 4). Built on Paper, Tested there in server run 199 at a0906d39, 2027-01-01; the mod has no jobs. Proposed: the jobs that waited are kept too; a log-out or a server stop before the return still ends them ([LIM-5](known-issues.md)) |

### 5.5 Modes

**Minion**

| ID | Requirement | Status |
|---|---|---|
| M-01 | One AI session drives 1 to 5 bots toward one shared goal. | Confirmed |
| M-02 | Up to 5 Minion sessions per connection, so up to 25 bots. | Confirmed. In V1 the budget allows 5 bots in all, not 25 (PT-01) |
| M-03 | How bots are grouped into sessions is a backend detail that Hallonia manages. | Confirmed |
| M-04 | Build order: 1 bot, then 2, 3, 4 and 5. Each step is stable on both platforms before the next. | Confirmed. Changed 2026-12-29 ([decision record 13](decisions/0013-v1-comes-out-for-paper-first.md)): for V1, stable on Paper before the next |
| M-05 | A connection can pursue at most 5 different goals at once, one per session. | Follows from M-01 and M-02 |

**Cohort**

| ID | Requirement | Status |
|---|---|---|
| C-01 | One AI session drives exactly 1 bot, which has more capability than a Minion bot. | Confirmed |
| C-02 | Up to 5 Cohort sessions per connection. | Confirmed. In V1 the budget allows one (PT-01, PT-03) |
| C-03 | Build order: 1 session, then 2, 3, 4 and 5, after Minion is stable at 5. | Confirmed. Changed 2027-01-01: V1 stops at 1 session, alone and beside one or two Minions (PT-03); 2 to 5 come after V1 |
| C-04 | A Cohort bot keeps continuity within a session: it knows what it was told earlier. The sub-agent's own conversation provides this. | Proposed |
| C-05 | A Cohort bot can say a short line in chat with its order. | Proposed |

**Auto**

| ID | Requirement | Status |
|---|---|---|
| A-01 | Auto is an independent player with full player parity. | Confirmed |
| A-02 | Auto officially requires its own separate Minecraft account that logs in like a player. Creating a character on the server instead was ruled out because of terms-of-service risk. | Confirmed |
| A-03 | Auto always plays under its account's real name. Hallonia never renames, aliases or disguises it. Name changes happen on the Minecraft account itself. | Confirmed |
| A-04 | Auto takes a connection's whole budget: one session, one character. | Confirmed |
| A-05 | V2 adds Auto to the backend but not as a usable feature. Testing starts in V3. Details are deliberately left until then. | Confirmed |
| A-06 | More advanced logic and heuristic thought chains, similar to Geldar, come in V2 or V3. | Confirmed |
| A-07 | Auto uses a different AI pattern from Minion and Cohort: a sustained reasoning conversation, not single orders. | Proposed |
| A-08 | Auto could start from an existing open-source project that lets an AI drive a Minecraft player. | Open (projects not evaluated). To weigh when they are, as a reading of A-10 (the owner was offered "Auto is the client itself" and kept "Both"): a project in which Auto's account does not play through a Minecraft game client that can carry the mod would not meet A-10 as it stands |
| A-09 | Long-term: an Auto player can also start Minion or Cohort sessions on a different AI connection. Example: Auto on Claude, bots on Codex. | Confirmed, after V3. As a reading of G-09: the sessions it starts are server side; Auto itself requires the client side |
| A-10 | Auto requires the client side (G-09): the mod is in the game client that Auto's account plays through and in the owner's own game. It is built in Hallonia as part of Auto, not in a separate later project. | Confirmed. Owner, 2026-12-08: asked whether the mod Auto requires goes in the game Auto's account plays through, in the owner's own game, or both, chose "Both" (the recommendation had been the first; no reason was given, and none is recorded). Asked again the same day, with two further answers offered, "Auto is the client itself" and "Decide in V3", the owner chose "Both games (your earlier answer)". Asked when it is built, the owner chose "Build with Auto (Recommended)". Proposed, beyond that: "with Auto" means in V2 and V3, where A-05 puts Auto. The rest of Auto's detail stays left until V3 (A-05) |

### 5.6 Orders, events and snapshots

| ID | Requirement | Status |
|---|---|---|
| E-01 | The AI returns orders from a fixed list the game knows how to carry out. | Proposed |
| E-02 | Orders include goals, not only stances. "Follow" and "hold" are stances. "Gather wood until we have a stack" and "escort me to the village" are goals. | Proposed |
| E-03 | The game asks for a decision on events, not only on the owner's requests. Examples: path blocked, bot badly hurt, goal finished, a set time passed. | Proposed |
| E-04 | Each decision is based on a snapshot of the situation that the game provides. | Proposed |
| E-05 | A reply that arrives after a newer order was given is discarded. | Proposed |
| E-06 | Which events trigger a decision, and the order list for each mode, need spikes. Answered by the [E-06 spike](spike-e06-decision-events.md): each event placed at tier 0, tier 1 or escalation; the first tier 1 table; the order list is the typed command words, the same for Minion and Cohort. Owner, 2026-12-06: "Accept all as proposed". | Confirmed. Changed 2027-01-01: its line "Bot dies" no longer stands for the job in hand (P-09) |

### 5.7 AI app plugin

| ID | Requirement | Status |
|---|---|---|
| AI-01 | The owner drives bots from their own AI app, signed in with their own subscription. | Confirmed direction |
| AI-02 | Provider order: Claude Code first, then Codex, then Copilot. | Confirmed (Claude default, Codex fallback, both others in the bug bash) |
| AI-03 | The plugin uses two open standards that the apps share: MCP for the game's tools, and skills for instructions. | Proposed (support Verified for Claude Code and Codex) |
| AI-04 | Each AI session is a sub-agent in the owner's app. | Proposed (Verified: about 20 at once in Claude Code, 6 in Codex, by default) |
| AI-05 | The AI's attention is obtained with a "wait for the next event" tool. Neither app can be pushed an event in normal use. | Proposed (Verified) |
| AI-06 | V1 supports interactive sessions only. The game does not call the AI app unattended. | Proposed (reasons Verified) |
| AI-07 | V1 supports the command-line and desktop coding apps. Web chat apps wait, because they need the server on a public HTTPS address. | Proposed |
| AI-08 | The plugin sets tool wait times explicitly, because defaults differ between apps and versions. | Proposed (Verified) |
| AI-09 | The owner pre-approves Hallonia's tools once, so bots don't stop for approval on every action. | Proposed (Verified) |
| AI-10 | Providers share modular components. In use it looks like switching between providers. | Confirmed |
| AI-11 | The product name must not include "Claude Code". | Verified |

### 5.8 Tool endpoint and bridge

| ID | Requirement | Status |
|---|---|---|
| T-01 | The game side exposes a standard set of tools, for example: start bots, give an order, get status, wait for the next event, stop. | Proposed |
| T-02 | Every tool call is tied to an owner through the link code. | Proposed |
| T-03 | The AI app plugin includes a small bridge that the app launches itself. It stays connected to the server and serves the wait tool locally. | Proposed |
| T-04 | For owners on a shared server, the server needs a port their bridge can reach. | Proposed (some rented hosts limit ports) |

### 5.9 Points and admission

| ID | Requirement | Status |
|---|---|---|
| PT-01 | Each AI connection has a budget of 5 points in V1 (25 until 2027-01-01). | Confirmed. Owner, 2027-01-01, typed: "Let's scale down the point system to 5 points to limit the scope of what we're testing during this phase in V1. We don't need to have scaled capacity dialed in this close because we're probably going to be making other fixes and things that will just undo it. So let's focus on the 1 to 5 point scenario where we have one of each type tested and some combinations as well." The budget after V1 is open |
| PT-02 | A Minion bot costs 1 point. | Confirmed |
| PT-03 | A Cohort session costs 3 points in V1 (5 until 2027-01-01). | Confirmed. Owner, 2027-01-01, on a button: "3 points, mixing allowed (Recommended)": "Tests: 1 to 5 Minions, one Cohort, one Cohort with one or two Minions. Replaces the one-kind rule." |
| PT-04 | Auto costs the whole connection. | Confirmed |
| PT-05 | Up to 5 sessions per connection. | Confirmed. In V1 that is reached only with five Minions in a session each (PT-01) |
| PT-06 | One connection may mix Minions and a Cohort, from V1 on. (Until 2027-01-01: V1 locks each connection to one mode, V2 mixes.) | Confirmed (owner, 2027-01-01, the answer in PT-03) |
| PT-07 | Every request to start a session first refreshes from the latest data, in case a recent shutdown has not reached the cache, and then checks points. | Confirmed |
| PT-08 | If points are available, the session starts. If not, the owner gets a clear, planned "AI connector limit reached" error. | Confirmed |
| PT-09 | Points are released only when a shutdown finishes and is validated, not when it is requested. | Confirmed |
| PT-10 | Releasing points after a crash is tuned closer to the V1 release, as real constraints appear. | Confirmed |
| PT-11 | Costs live in settings, not code. The numbers are "napkin math" and may change. | Confirmed |
| PT-12 | Live points and session state are kept on the game server. Where exactly needs a spike. | Proposed |
| PT-13 | Points are enforced on the game server, not in the AI app. | Proposed |

Points now measure AI attention. A Minion squad shares one sub-agent. Each Cohort bot has its own.

**What each play test of V1 uses** (PT-01 to PT-03; the sums are arithmetic, the refusals follow from PT-08):

| Companions on one connection | Points of 5 |
|---|---|
| 1, 2, 3, 4 or 5 Minions | 1, 2, 3, 4 or 5 |
| One Cohort | 3 |
| One Cohort and one Minion | 4 |
| One Cohort and two Minions | 5 |
| Refused: a sixth Minion, a second Cohort, a Cohort and three Minions | 6 |

### 5.10 Hosting and scope callouts

| ID | Requirement | Status |
|---|---|---|
| H-01 | V1 server hosting needs only the Hallonia plugin (Paper) or mod (NeoForge). | Proposed |
| H-02 | The owner's AI app runs on the owner's own machine and must stay open while they play. | Proposed |
| H-03 | No Hallonia dashboard, desktop app, Docker or Velocity in V1. | Proposed |
| H-04 | V1 is for the owner's own server first. The AI's port is not opened to the internet. | Confirmed. Owner, 2027-01-01, on a button: "Your own server first (Recommended)": "No open port to the internet. Version 1 comes earlier; friends can still play on it." So T-04 waits for a version for shared servers (Proposed reading) |

### 5.11 Errors and messages

| ID | Requirement | Status |
|---|---|---|
| X-01 | A dedicated epic covers user acceptance of error handling for the committed V1 features. | Confirmed |
| X-02 | Optional features warn and let work continue. Only required features raise errors. | Confirmed |
| X-03 | Each error tells both the player in the game and the AI through the tools, and is written in the companion's Book of Life (P-08). A known error has a code that names its cause. | Confirmed. Owner, 2027-01-01, chose "You and the AI (Recommended)" and typed: "Let's do number 1, but also this would be an example of something that could be logged in their book of life. That way, if we see a pattern of repeated issues of it not getting started, and we should be writing good errors, so that way we can trace the stack without having to actually walk the stack for known errors." Built so far: the codes, for errors that keep a companion away, in the log and to the AI, Tested on Paper in server run 193 at 2f4ab26c (GitHub run 53217059412), 2027-01-01; not built: the book. Errors in the log and in `/companion book`: written, not run. Refused orders of the AI: owner, 2027-01-01, "Only when it gives up (Recommended)": "The AI usually corrects itself at once. You get one chat line if the order you asked for is not being done. Every refusal is in the log." The log's part is there (`order_received`); the chat line is not built, its moment and words are Proposed ([design](book-of-life-design.md), section 7) |
| X-04 | Error cases to accept (updated for the rescope): points limit reached; ~~mode lock refused~~ (gone since 2027-01-01: modes mix, PT-06); link code invalid or expired; owner not on the server; AI app closed or disconnected; AI allowance used up (bots keep their last order); tool call not approved; server unreachable or port blocked; no internet; unsupported game version. For the AI app closed mid-play only: superseded for the product by the owner's ruling of 2026-12-25 (spike E-06, section 4.4); this line stands for the proof; the other cases here, including the allowance used up, keep their rule. | Proposed |

### 5.12 Testing and acceptance

| ID | Requirement | Status |
|---|---|---|
| Q-01 | A feature is done when it works with Claude connected, on both Paper and NeoForge. A failure on either is filed as a bug against that platform. | Confirmed. Changed 2026-12-29 ([decision record 13](decisions/0013-v1-comes-out-for-paper-first.md); owner: "Paper first (Recommended)"): for V1, done means it works with Claude connected on Paper; NeoForge is done in the next release. A failure on either is still filed against that platform |
| Q-02 | Each feature is built and accepted with Claude. Codex is the fallback if Claude's tokens run out. | Confirmed |
| Q-03 | When every feature in an epic is accepted, the epic gets integration testing and a bug bash with Codex and Copilot before the next epic starts. | Confirmed |
| Q-04 | The owner writes a standard test suite (automated tests and manual scripts) before V1 testing. | Confirmed |
| Q-05 | Tests are written against the shared core so the same test runs on both platforms. | Proposed |
| Q-06 | Which bugs block a release. Each fault is rated by four factors: importance, urgency, risk, consequences. High consequences block V1: lost or doubled items, a crash, a security hole, a companion out of control. All others go on the known-issues page. The owner sees both lists before the release and can move any fault. | Confirmed. Owner, 2027-01-01, on a button: "Yes, use the four factors (Recommended)": "One way of rating for everything. You see the list of both groups before the release and can move any fault." It replaces the line proposed before (a failure on either platform, a way round the points check, an error with no clear message, or a bot acting outside its rules). The lists: [known issues, What blocks V1](known-issues.md#what-blocks-v1). The four limits accepted before, LIM-17, LIM-18, LIM-19 and LIM-21: owner, 2027-01-01, "Yes, they stay (Recommended)": "Any other loss or doubling still blocks version 1." |
| Q-07 | Every epic, feature and story names its side (G-09): server, client, or none where it builds no game software (research, a measurement, a review, the plugin in the AI app). A server-side feature with behaviour a player sees has at least one manual case played with an unmodded game on each platform it ships on. A client-side feature has at least one manual case played with the mod in the game. | Proposed in its detail. The owner directed on 2026-12-08 that the two sides be carried into the requirements, the plan and everything below them; how, as written here, is the author's. Every manual plan so far says it is played with an unmodded game (the `docs/manualTest_*.md` files; for Epic 0 also the design's section 5, rule 1, and decision 18) |

## 6. The bot body problem

This is the largest open technical risk.

An earlier assumption was that in-server bots get movement and combat from the game for free. That is true only for ordinary mobs. It is not true for player-shaped bots.

**What was found (Verified):**
- Minecraft has a built-in player-shaped entity, the mannequin, added around version 1.21.9. It shows skins, holds and wears items, takes damage, and unmodded clients can see it.
- The mannequin has no behaviour. In Paper it is a living entity but not a mob.
- Paper's pathfinding and goal tools work only on mobs.
- Existing NPC plugins such as Citizens use game internals, with a separate build for each Minecraft version (26.1, 26.2, 26.3). Paper's docs warn that internals may break on each release and are unsupported.
- NeoForge's built-in "fake player" is not a visible character in the world.

**Options:**

| # | Option | For | Against |
|---|---|---|---|
| 1 | Mannequin, with Hallonia's own movement and combat logic in the shared core | Public tools only. Same logic on both platforms. | The most new code. Tested headless on both platforms: hostile mobs target it (14 goal-based mob types) and it fights back. Legs seen moving in a client; smoothness not yet judged. |
| 2 | A hidden ordinary mob does the walking and fighting, with the mannequin kept on top of it | Reuses the game's pathfinding. | A workaround. Untested. |
| 3 | Game internals, as Citizens does | Proven on Paper. | A rebuild for every Minecraft release on both platforms. No NeoForge equivalent found. |
| 4 | Not player-shaped in V1: an ordinary mob with a name tag | Movement and combat work immediately on both platforms. | Changes the confirmed default-skins requirement (B-02). |

**Recommendation (Proposed):** option 1, now built and tested in the proof epic. Option 2 was rejected (proposal section 6.2, option D) and is not planned. Keep option 4 as the fallback, and avoid option 3 for V1.

## 7. Verified constraints and evidence

### 7.1 Claude Code

Read directly from the official documentation on 2 December 2026. Some long pages were read through a summarising fetch, so quotes should be spot-checked.

| Topic | Finding |
|---|---|
| Own subscription, third-party plugin | Supported. The legal page says each end user must authenticate with their own credentials, and that nothing prevents "an end user from signing in to the unmodified Claude Code binary with their own Claude subscription". |
| What is prohibited | "Anthropic does not permit third-party developers to offer Claude.ai login into their own applications, or to route requests through Free, Pro, Max, or Ultra plan credentials on behalf of their users." Developers "may not collect, store, or intermediate Claude.ai credentials or session tokens". The binary must not be modified. |
| Custom game tools (MCP) | Supported for local and remote servers with a token. Plain `http://` to a remote server could not be verified. All examples use `https`. |
| Plugins | One plugin can bundle tools, skills, sub-agents, hooks and channels. Installed from a marketplace (a GitHub repository). Third-party marketplaces have auto-update off by default. |
| Sub-agents | About 20 at once by default. They inherit the session's game tools. Background runs are supported. Plugin sub-agents can't add their own tool servers or permission modes. |
| Channels (push events) | Research preview. Custom channels are not on the approved list and need `--dangerously-load-development-channels`. That flag is ignored in headless mode. Channels run as a local subprocess. |
| Wait times | Tool calls default to a very long limit, but each request to a network server times out after 60 seconds unless a setting is raised. Idle calls are cut after 5 minutes on network servers and 30 minutes on local ones unless progress messages arrive. |
| Approvals | Tools can be pre-allowed with a rule such as `mcp__plugin_<plugin>_<server>__*`. Whether a plugin can pre-approve its own tools was not verified. |
| Headless use | `claude -p` and the Agent SDK draw on the subscription's limits when signed in with a plan. A separate monthly credit announced for June 2026 was paused, according to the support article. |
| Usage | Sub-agent requests count toward the same limits. "Advertised usage limits for Pro, Max, and Ultra plans assume ordinary, individual usage." |
| Naming | The Claude Code name cannot be part of a product name. |

### 7.2 Codex

The official OpenAI doc sites were blocked from the planning session. Findings come from search summaries of those pages and from reading the `openai/codex` source code.

| Topic | Finding |
|---|---|
| Sign-in | "Sign in with ChatGPT" is the default and counts against the ChatGPT plan with no API key. |
| Non-interactive mode | `codex exec` exists with `--output-schema` for a fixed-format answer, and `codex exec resume` continues an earlier session. |
| Custom game tools (MCP) | Supported, local and remote. The token must come from an environment variable. An inline token in settings is rejected. |
| Wait times | Conflicting. Docs say 60 seconds for a tool call. Current source says 300 seconds. No maximum found. Set `tool_timeout_sec` explicitly. |
| Skills | Supported. Repository location `.agents/skills`. The user-level location is given two ways (`~/.agents/skills` and `~/.codex/skills`). |
| Plugins | Supported, with a manifest and marketplace install. Whether a plugin can prompt for a per-user token was not verified. |
| Sub-agents | Supported. 6 at once by default, 1 level deep. |
| Push events | Not supported in the command-line app. There are open requests for it. |
| Approvals | Tool calls can be pre-approved per server or per tool in settings. Tools marked destructive always need approval. In `codex exec`, unapproved calls are refused. |
| Policy on automation | Nothing found that prohibits a local program calling the owner's own Codex, and nothing that clearly permits it. The docs say to "use API key authentication for programmatic Codex CLI workflows" and "Don't expose Codex execution in untrusted or public environments". |
| Usage | A five-hour window shared by local and cloud use. Weekly limits may also apply. |
| `learn.chatgpt.com` | An official OpenAI docs domain. |

### 7.3 Copilot

Not vetted in the final pass. From earlier searches only:
- The Copilot command-line app and VS Code agent mode support custom MCP tools, local and remote.
- On Business and Enterprise accounts, an administrator must enable the MCP policy.
- Copilot's billing model changed after 2025. The current model was not found.

### 7.4 Minecraft, Paper and NeoForge

The official Paper, NeoForge and Minecraft sites were blocked from the planning session. Findings come from the projects' source repositories and from search excerpts.

| Topic | Finding |
|---|---|
| Versions | Minecraft 26.3 is current (released 15 September 2026). Paper and NeoForge both have stable 26.3 builds. Each took about four weeks to reach stable. 26.4 is in snapshots. |
| Mannequin | See section 6. |
| Paper pathfinding | Mob-only. "The pathfinder is only available for entities that implement Mob". |
| NeoForge and unmodded clients | They can join when the mod registers no required network messages. Mods that add new registry entries can get unmodded clients disconnected (open issue 3481). |
| Threading | Most of the Paper API is unsafe off the main thread. Folia needs separate support. |
| Extra port | Nothing prevents a plugin from opening one. Rented hosts may limit or charge for extra ports. |
| Online mode | The server checks all connecting players against Minecraft's account database. |
| Minecraft EULA and usage guidelines | Excerpts allow plugins, mods and hosting servers. Nothing found about NPCs, AI or bots. The full pages were not read. |

### 7.5 Earlier findings that drove changes

| Topic | Finding |
|---|---|
| Microsoft sign-in for Minecraft | New Microsoft app registrations must apply for approval before they can call Minecraft's account service. Unapproved apps get a 403. |
| Xbox sign-in steps | One library says they must run server-side, not in a browser. No official source found. |
| Velocity | A separate program under the GPLv3 licence. Paper supports its forwarding natively. NeoForge needs a third-party mod. |
| Offline-mode servers | Open to impersonation unless hidden behind a proxy and firewall. Player IDs are built from usernames. |
| Agent Skills | An open standard published by Anthropic and adopted by many tools, including Codex and Copilot. |
| Existing projects | Open-source projects exist that let an AI drive a Minecraft player through MCP, for example `yuniko-software/minecraft-mcp-server`. Not evaluated. |

## 8. Unverified items and risks

- ~~Whether the mannequin animates walking, and whether hostile mobs attack it.~~ Resolved: see section 6.
- The full Minecraft EULA and usage guidelines.
- Copilot's current capabilities and billing.
- Plain `http://` connections to a remote tool server in either app.
- Whether a plugin can pre-approve its own tools in Claude Code.
- OpenAI's position on a third-party program calling the owner's Codex.
- Long play sessions against "ordinary, individual usage" limits. The rule that bots leave when the owner logs out reduces this risk.
- Decisions take seconds. They suit orders, not reactions.
- Minecraft ships several releases a year, so both adapters need regular updates.
- ~~No requirement has been tested in a running game yet.~~ Resolved: see section 6.

## 9. Version roadmap

| Version | Contents | Status |
|---|---|---|
| **V1** | Minion (1 to 5 bots), then Cohort (1 to 5 sessions), on Paper and NeoForge. Mode locked per connection. Default skins. | Confirmed. Changed 2026-12-29 ([decision record 13](decisions/0013-v1-comes-out-for-paper-first.md)): V1 is Paper; NeoForge is the next release. Changed 2027-01-01: 5 points a connection, so 1 to 5 Minions or one Cohort, and the two can be mixed (PT-01, PT-03, PT-06) |
| **Next release after V1** | The NeoForge release: the V1 contents on NeoForge ([decision record 13](decisions/0013-v1-comes-out-for-paper-first.md), 2026-12-29). | Confirmed |
| **Before V1 release** | Crash recovery and point release after a crash. | Confirmed |
| **V2** | Auto in the backend, not usable. | Confirmed. Mixed modes moved to V1, 2027-01-01 (PT-06) |
| **V3** | Auto testing. Idea, V3 or later: a bookshelf that holds the owner's Books of Life (P-08). | Confirmed; the bookshelf is an idea of the owner |
| **After V3** | An Auto player starts Minion or Cohort sessions on a different AI connection. | Confirmed |
| **V4** | Custom skins. | Confirmed |
| **V5** | Memory across sessions. Idea: the owner's pages in the Book of Life as user instructions, with limits (P-08). | Confirmed; the pages are an idea of the owner |
| **Later** | Client-side features, as a separate project after a stable long-term release; not Auto's client side, which is built with Auto (A-10; owner, 2026-12-08: "Build with Auto (Recommended)"). Web chat apps. A dashboard, if wanted. | Proposed or Open |

## 10. V1 epics

Confirmed, epics 0 to 11: owner, 2027-01-01, on a button: "Yes, as listed (Recommended)": "Detailed planning starts. Each epic still comes to you with its own short description."

Changed by later answers of the same day: epics 7, 8 and 9 shrink to 5 points (PT-01, PT-03, PT-06); epic 4 gains the guard order (B-05). The Book of Life (P-08, P-09) was confirmed after the list and has no number of its own; proposed: it belongs to epics 6 and 11.

Changed 2026-12-29 ([decision record 13](decisions/0013-v1-comes-out-for-paper-first.md)): where an epic below
says "on both platforms" or "on each platform", V1 means Paper; the NeoForge part is the next release.

Side (G-09, Q-07): every epic here is Minion and Cohort work, so each is server side, but for Epic 5, the plugin in the owner's AI app, which is on neither side and serves every mode. An epic for Auto, when it is written, requires the client side.

| # | Epic | Contents | Side (G-09) |
|---|---|---|---|
| 0 | **Proof of direction** | Two proofs that gate the rest. (1) An AI app drives a bot through the wait-for-event loop, in Claude Code and in Codex. (2) A player-shaped bot walks, follows and fights on both Paper and NeoForge, visible to unmodded players. First spike: body option 1 from section 6, done on Paper (see the V1 proposal); option 2 was rejected. | Server |
| 1 | **Game-side core and platforms** | Shared Java core. Paper plugin. NeoForge server-only mod. Spike: pin the Minecraft version. Tests: server starts and core reports ready on each platform; an unmodded client can join; the same core test passes on both. | Server |
| 2 | **Tool endpoint** | The tool list. The wait-for-event tool. Each call tied to an owner. | Server |
| 3 | **Owner link** | In-game command and link code. Owner stored by permanent ID. Tests: the link survives a Minecraft name change; bots start only after the owner's verified join; bots leave on logout. | Server |
| 4 | **Bots** | Body (from Epic 0). Default skins. Orders as goals. Snapshots. Role items. NPC rules with role adjustments. Guard one place (B-05). Tests: the bot looks and acts the same on both platforms; it can't act outside its rules; it can't take a real player's name or ID. | Server |
| 5 | **AI app plugin** | Claude Code, then Codex, then Copilot. Tool setup, skills for each mode, the bridge, wait times, one-time tool approval, marketplace install. | None: in the owner's AI app; it serves the server-side modes |
| 6 | **Bot profiles** | Profile file format. Loading profiles from the owner's folder or repository. Tests: a valid file becomes a usable profile; an invalid file is refused with a clear message; several bots run from one profile. Spike: the server-side cache. | Server |
| 7 | **Points and admission** | Budget per connection, costs in settings, refresh then check, limit error, release after validated finish, operator cap per owner. Spike: where live points and session state are kept. Tests: a Minion bot costs 1 and a Cohort session costs 3, of 5; a session started right after a shutdown uses fresh data; points stay held until the finish is validated; a Cohort and two Minions start on one connection, and a third Minion is refused. | Server |
| 8 | **Minion mode** | 1 bot, then 2, 3, 4, 5, each passing on both platforms. Test: a sixth bot is refused. After V1: 5 sessions of 5 bots. | Server |
| 9 | **Cohort mode** | 1 session, then beside one and two Minions, each passing on both platforms. Continuity and voice. Test: a second Cohort is refused. After V1: 2 to 5 sessions. | Server |
| 10 | **Test standards and cross-AI acceptance** | Standard test format that runs on both platforms. Manual test scripts. The Codex and Copilot bug bash that closes each epic. | Server |
| 11 | **UAT: error handling** | The error cases in X-04. For polish, not catch-up. | Server |

## 11. Project management requirements

All Confirmed unless marked.

**Roles**
- During planning, Claude works strictly as a technical program manager. No deep technical design.
- Open technical questions become spikes. They are not resolved in planning.
- The owner's own items are kept word for word.

**Method**
- Scrum and agile hybrid.
- Hierarchy: Version > Epic > Feature > User Story > Work item.
- Work item types: Task, Test, Bug. A spike is a Task marked "Spike:".
- Planning is top-down. Decide what the version contains; each requirement is an epic. Define each epic's features. Define the user stories that make the features work. Define the tasks and tests for each story. Bugs are added as the work finds them.

**Planning sessions**
- One epic at a time. Move on only when the owner says so.
- Confirm an epic's feature list first, then go one feature at a time.
- The owner may reorder epics at any point.
- The owner gives deep examples for some items and leaves others shallow, to be expanded later.
- Iterate in documents, then manage the work in GitHub Projects.

**Level of detail**
- Every task is paired with the tests that prove it, written at the same time.
- Example: the task "Claude connector sign-in and establish a session" has the tests "sign-in works" and "a session can be established once signed in".
- Include failure tests as well as success tests.
- Tests a person must judge are marked "confirm via human in the loop".

**Quality**
- Quality is built in. Tests are written with each feature, like unit tests in pair programming.
- The UAT epic is for polish, not catching up.
- Bugs that don't block the release are pinned to a later version, or given their own epic. They do not go into the current version's UAT epic.

**Releases**
- Environments: dev > test > UAT > prod.
- A post-mortem process review at every major version release.

**Heuristics**
- A shared surface gets its own epic. Other epics get a "hookup" feature that plugs into it.
- Clean code and modular components. Shared parts don't get their own feature unless the owner asks.
- Build a multi-provider feature with Claude first.
- Grow in steps, each stable before the next.
- Leave limits undefined until testing or integration requires them, and record them as deferred.
- Early numbers go in settings.
- Out-of-scope items are listed with a target version. Items required before the long-term stable release are marked as such.
- Early testing may assume a working setup, so harder testing can wait.
- Optional features warn, they don't block.
- Proposed: don't rebuild what the AI app already provides.
- Proposed: prove a change of direction with a spike before restructuring the plan.
- Proposed: check outside rules, such as terms of service and platform limits, before committing to a feature.

**Dictation notes.** The owner often dictates. Known mishearings: "Neo4j" means NeoForge, "codecs" means Codex, "Kappa" means cap, "WIT" means work item type.

## 12. Open decisions for the owner

1. **Proof first:** does Epic 0 gate everything, so other epics are only detailed after it passes?
   - **Answered 2026-12-06** (the Epic 0 design, decision 1): yes. **Answered further 2027-01-01,** on buttons:
   - Does a passed Paper proof open the work on V1? "Yes, Paper opens version 1 (Recommended)": "Fits your rule that version 1 is for Paper first. NeoForge follows behind."
   - Who plays the hour with Claude Code? "An agent, then you for 10 minutes (Recommended)": "The log decides whether it passes. You only judge how it feels, whenever it suits you."
   - How is smooth walking judged? "Watch a recording (Recommended)": "I record one minute per platform; you watch it on your phone whenever it suits you."
   - Who is the second player? "A friend, after the gate (Recommended)": "Recorded as not run yet. The gate doesn't wait for it, version 1 does."
   - May the Codex package be built before Claude's hour? "Yes, build it now (Recommended)": "Saves waiting. It may need small rework after the hour."
2. **Bot body:** which options to test, and whether option 4 (not player-shaped) is an acceptable fallback.
   - **Answered 2026-12-05:** option 4 is an acceptable fallback ("yes to both").
   - How closely companions copy a player's rules is set in [decision 4](decisions/0004-mechanics-fidelity-by-what-a-player-sees.md).
3. **The dashboard:** dropped entirely, or deferred to a later version?
4. **V1 reach:** only the owner's own server, or shared servers too?
   - **Answered 2027-01-01:** the owner's own server first (H-04).
5. **Which AI apps:** command-line and desktop coding apps only in V1?
6. **Points:** add an operator-set cap per owner? Is 25 points per connection still right now that a session is a sub-agent?
   - **Answered 2027-01-01** for the second question: 5 points in V1 (PT-01, PT-03, PT-06). The cap per owner is still open.
7. **Profiles:** are profiles skill or sub-agent files in the owner's repository?
   - **Answered in part 2027-01-01:** the Book of Life (P-03, P-08). See Open conflicts, at the top.
8. **Blocking bugs:** is the proposed line (Q-06) right?
   - **Answered 2027-01-01:** replaced by the four factors (Q-06).
9. **Errors:** does each error tell both the player and the AI?
   - **Answered 2027-01-01:** yes, and the Book of Life too (X-03).
10. **Geldar ideas:** which, if any, to keep as designs: switchable reflexes, behaviour programs, the threat policy?
11. **Product name:** it can't include "Claude Code".
12. **The epic list in section 10:** add, cut or rename.
   - **Answered 2027-01-01:** as listed (section 10).
13. **What the two sides mean (from G-09, 2026-12-08; the readings in items 14 to 17 rest on it):** on 2026-12-03 the owner defined the words (proposal decision 16): "In accordance with the traditional client and server model, when I'm saying client side, I am talking about the end user player and their side of the equation. When I'm talking server side, I'm talking about the server operator and their side of the management and operations." The words then named whose side something is on, not a piece of software. In "So like doggo, minion and cohort will be server side, but auto requires client side", do the sides mean where the software runs (Minion and Cohort need nothing installed in the player's Minecraft game; Auto needs the mod there), or whose side, as on 2026-12-03? Under the earlier meaning, "Cohort will be server side" would have to be read with proposal decisions 15 and 17, which have Cohort customised on the client side. Recommended: where the software runs, because the sentence before it is about software ("it required advanced fx on client side too which paper didn't support"), with the 2026-12-03 meaning kept for settings and customisation. G-09's readings, Q-07 and every side marked in this file and in the Epic 0 design assume that answer.
   - **Answered 2026-12-08:** the owner chose "Where software runs (Recommended)". The meaning of 2026-12-03 stays for settings and operations. The Epic 0 design, decision 45. (It was put to the owner after items 14 to 17, not first.)
14. **The two sides and G-03 (from G-09):** G-03 says a player without the mod is not blocked, but their experience "is not guaranteed". G-09 says Minion and Cohort are server side. Does G-03's sentence still hold for Minion and Cohort? Recommended: no; they are built for and tested in an unmodded game, as every case has been so far, and G-03's sentence then covers only what requires the client side.
   - **Answered 2026-12-08:** the owner chose "No, they're supported (Recommended)". Minion and Cohort are supported for a player with an unmodded game. As a reading, "not guaranteed" then covers only what requires the client side. The Epic 0 design, decision 41.
15. **The thin client and the two sides (from G-09):** proposal decision 18 has Minion needing "a corresponding thin client on the client side for the bare functionality", and decision 20 says the thin client is both the plugin in the AI app and software in the player's Minecraft game. Under G-09, does a player who runs Minion or Cohort companions need any software in their Minecraft game? Why it is open: the owner's first sentence says that in Doggo players without the mod "interact but not have the owner features", and a companion that appears for its owner, takes their orders and opens its pack to them is an owner feature; so "like doggo" can be read as: a player without the mod sees and meets companions, and running your own needs something in your game. Recommended: no; the AI app's plugin only, and the game-side part is for Auto, because the second sentence puts Minion and Cohort on the server side as wholes and everything built so far works in an unmodded game. This is the part of the proposal's open decision 12 that asks whether Minion works without the game-side part.
   - **Answered 2026-12-08:** asked first with the recommendation alone, the owner chose "No game software (Recommended)"; asked again with the other reading set out (in Doggo, players without the mod do not have the owner features), chose "Yes, like Doggo owners"; shown what that would mean here (Paper has no client mod, so nobody on Paper could own a companion, and everything the Epic 0 demo shows is an owner's feature), chose "No, Paper owners stay unmodded", which was put as: "Owning works unmodded on Paper and NeoForge; only Auto needs the mod." The last answer governs: a player who owns and runs Minion or Cohort companions needs no software in their Minecraft game, only the AI app's plugin; the game-side part is for Auto. The Epic 0 design, decision 42. This also answers the part of the proposal's open decision 12 that asks whether Minion works without the game-side part.
16. **Whose game (from G-09):** Auto plays on its own Minecraft account (A-02). Is the client side that Auto requires the mod in the game that account plays through, the mod in the owner's own game, both, or is Auto itself the client: a program that logs in as a player (A-02, A-08), with no mod in anyone's game? Recommended, as a reading: the game Auto's account plays through. Not needed until V2 or V3: Auto's details are deliberately left until then (A-05).
   - **Answered 2026-12-08:** the owner chose "Both": the mod is in the game client that Auto's account plays through and in the owner's own game. That was not the recommended answer, and no reason was given. Asked again the same day, with two further answers offered, "Auto is the client itself" and "Decide in V3", the owner chose "Both games (your earlier answer)". A-10; the Epic 0 design, decision 43.
17. **When the client side is built (from G-09):** G-03 and the roadmap's "Later" row put client-side features in a separate project after a stable long-term release. Proposal decision 20 (2026-12-03) already changes that: the player's side has a thin client with a part in the Minecraft game (the proposal's section 11, which applies when the proposal is accepted), and when that part is built is in the proposal's open decision 12. Auto is in the backend in V2 and tested in V3 (A-05). Is Auto's client side built in Hallonia with Auto, or does Auto wait for a separate project? Recommended: built with Auto, since Auto cannot be tested without it. Not needed until V2 or V3 (A-05).
   - **Answered 2026-12-08:** the owner chose "Build with Auto (Recommended)". Auto's client side is built in Hallonia as part of Auto (by A-05, in V2 and V3). This supersedes, for Auto, the last sentence of G-03 and the roadmap's "Later" row. A-10; the Epic 0 design, decision 44.

## 13. What changed or was moved away from

| # | Earlier position | Now | Reason |
|---|---|---|---|
| 1 | Continue the Geldar project | Start fresh as Hallonia | The owner's decision. Geldar's bodies were network clients costing 1 CPU and 2 GB each. |
| 2 | A flat cap of 5 sessions per connected AI | 25 points per connection, with a cost per mode | The owner refined the cap so modes can cost different amounts. |
| 3 | A Minion session costs 1 point whatever its size | 1 point per Minion bot | The owner's clarification. |
| 4 | A Cohort session costs 1 point | 5 points | The owner's clarification: a hero takes a full session's attention. |
| 5 | An "owner session" layer holding AI sessions | Owner > AI connections > sessions > bots | The owner's correction to the hierarchy. |
| 6 | Bots appear under a linked account's name and skin | Bots are NPCs with default skins | The owner decided Minion and Cohort are NPCs. |
| 7 | Auto could run under the player's name "or any number of options" | Auto always uses its account's real name | Renaming would mean the AI impersonating the owner. |
| 8 | Auto as a character created on the server | Auto needs its own real account | Terms-of-service risk. |
| 9 | One connection per AI account, checked through the provider's sign-in | Not checkable. Proposed: an operator-set cap per owner | Hallonia never sees which AI account is connected. |
| 10 | Hallonia signs in to each AI provider | The owner uses their own AI app | Anthropic prohibits third parties from offering Claude.ai login or routing subscription credentials. OpenAI and GitHub have similar boundaries. |
| 11 | A Hallonia dashboard: static site, Microsoft Edge on Windows, hosting, sign-in, shell, provider switcher, dark and light mode, messages and errors | Dropped from V1 (Proposed) | The AI app's own chat window does this job. |
| 12 | A Minecraft server list in the dashboard | "Add a server" means join it and run the link command | No dashboard. It still meets the rule that a server is added only after a successful connection. |
| 13 | Microsoft single sign-on to validate the Minecraft account | The owner proves their account in game | New Microsoft apps need approval to call Minecraft's account service. The Xbox steps appear to need a server. The game server already verifies every player. |
| 14 | An optional configuration file on OneDrive, with markdown download and saving through the AI | Dropped | The AI app keeps its own settings and plugin files. Hallonia also can't write to an owner's Claude artifacts. |
| 15 | Google Drive saving as a long-term release requirement | Dropped with the configuration file | Nothing left to save. |
| 16 | Separate dashboard sites or directories for dev, test, UAT and prod | Dropped with the dashboard | Environments still apply to the plugin, mod and AI app plugin. |
| 17 | A local bot login lane through Velocity, bundled in the plugin and mod, with the server in offline mode | Dropped (Proposed). Bots spawn inside the server on the owner's join | In-server bots never log in. Velocity is a separate GPLv3 program, NeoForge needs a third-party mod for it, and offline mode weakens identity. |
| 18 | Bots cached on the server and logged in when the owner joins | Bots are started from profiles after the owner's join | Follows from 17. |
| 19 | Server-side Docker as a V1 hosting requirement for AI session work | Dropped (Proposed) | With the AI in the owner's app and bots in the server, Docker has nothing to run. Many rented hosts don't allow it. |
| 20 | The AI runtime on the owner's machine as a V5+ option | The default from V1 | The AI app runs on the owner's machine. |
| 21 | The AI app connects to the server's tools over public HTTPS, including web chat apps | Command-line and desktop apps first, through a local bridge | Web apps call from the provider's cloud and need a public HTTPS address. |
| 22 | The game calls the AI app unattended, one order per call | Dropped for V1 | Both vendors point programmatic use toward API keys. Unapproved tool calls are refused in that mode. OpenAI warns against exposing Codex in public environments. |
| 23 | Claude Code channels to push events to the AI | A "wait for the next event" tool | Custom channels need a developer flag during the research preview. Codex has no equivalent. |
| 24 | The game's own mob behaviour moves and fights for the bots | Wrong for player-shaped bots. See section 6 | The built-in player-shaped entity has no behaviour, and Paper's pathfinding works only on mobs. |
| 25 | A possible separate monthly credit for headless Claude use | None | The support article says that change was paused. |
| 26 | "Auto never touches the bot lane" | Auto never logs itself in as a bot, but an Auto player may later run Minion or Cohort sessions on another connection | The owner's correction. |
| 27 | A general "Testing and acceptance" epic | "Test standards and cross-AI acceptance" | Tests live inside each story, so a separate testing epic would duplicate them. |
| 28 | The UI epic planned first | Epic 0, proof of direction, first | The direction changed, and the two riskiest assumptions need proving first. |
| 29 | A companion program on the owner's PC | The AI app and its plugin bridge fill that role | The owner already has the AI app. No separate Hallonia desktop app. |
| 30 | V1 and "done" need Paper and NeoForge together (G-02, Q-01, section 9) | V1 and "done" for V1 mean Paper; NeoForge is the next release | The owner, 2026-12-29: "Paper first (Recommended)" ([decision record 13](decisions/0013-v1-comes-out-for-paper-first.md)). |
| 31 | 25 points a connection, a Cohort at 5, one mode a connection (rows 2 and 4; PT-01, PT-03, PT-06) | In V1, 5 points, a Cohort at 3, modes mixed | The owner, 2027-01-01: less to test in V1 (PT-01). |

## 14. Sources

Claude Code:
- https://code.claude.com/docs/en/legal-and-compliance
- https://code.claude.com/docs/en/mcp.md
- https://code.claude.com/docs/en/channels.md
- https://code.claude.com/docs/en/channels-reference.md
- https://code.claude.com/docs/en/sub-agents.md
- https://code.claude.com/docs/en/plugins/components.md
- https://code.claude.com/docs/en/plugins/install.md
- https://code.claude.com/docs/en/env-vars.md
- https://code.claude.com/docs/en/permissions.md
- https://code.claude.com/docs/en/headless.md
- https://code.claude.com/docs/en/costs.md
- https://support.claude.com/en/articles/15036540-use-the-claude-agent-sdk-with-your-claude-plan
- https://www.theregister.com/2026/02/20/anthropic_clarifies_ban_third_party_claude_access

Codex:
- https://developers.openai.com/codex/auth
- https://developers.openai.com/codex/auth/ci-cd-auth
- https://developers.openai.com/codex/noninteractive
- https://developers.openai.com/codex/mcp
- https://developers.openai.com/codex/skills
- https://developers.openai.com/codex/plugins/build
- https://developers.openai.com/codex/subagents
- https://developers.openai.com/codex/pricing
- https://github.com/openai/codex/issues/15299
- https://github.com/openai/codex/issues/24135
- https://openai.com/policies/terms-of-use/

Copilot:
- https://docs.github.com/en/copilot/concepts/customizations/mcp

Minecraft, Paper and NeoForge:
- https://github.com/PaperMC/Paper/blob/main/gradle.properties
- https://github.com/PaperMC/Paper/blob/main/paper-api/src/main/java/org/bukkit/entity/Mannequin.java
- https://github.com/PaperMC/docs/blob/main/src/content/docs/paper/dev/api/entity-api/entity-pathfinder.md
- https://github.com/PaperMC/docs/blob/main/src/content/docs/paper/dev/misc/internal-code.md
- https://github.com/PaperMC/docs/blob/main/src/content/docs/paper/dev/api/scheduler.md
- https://github.com/CitizensDev/Citizens2/tree/master/v26_3_R1
- https://github.com/neoforged/NeoForge/issues/3481
- https://www.minecraft.net/en-us/usage-guidelines
- https://docs.papermc.io/velocity/player-information-forwarding
- https://github.com/PaperMC/Velocity

Identity and other:
- https://minecraft.wiki/w/Minecraft_Wiki:Projects/wiki.vg_merge/Microsoft_Authentication_Scheme
- https://minecraft-launcher-lib.readthedocs.io/en/latest/tutorial/microsoft_login.html
- https://www.github.com/XboxReplay/xboxlive-auth
- https://www.anthropic.com/news/donating-agent-skills-to-the-agentic-ai-foundation
- https://github.com/yuniko-software/minecraft-mcp-server

## 15. Existing documents

These were written before the rescope and still describe the earlier plan (dashboard, Microsoft sign-in, Velocity, Docker):

- Hallonia V1 Project Spine: https://claude.ai/artifact/TQn3BuuMBjupkakgxdJoBF
- Hallonia Project Management Notes: https://claude.ai/artifact/GSub8znmtZnAiceQFBY9ke
- Hallonia Planning Snapshot, Iteration 2 (2026-12-02): https://claude.ai/artifact/AhpbkxPgE389Bm22kkdTwE

The Project Management Notes are still accurate for process. The spine needs rewriting to the epics in section 10 once the open decisions are settled.
