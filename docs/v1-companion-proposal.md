# Hallonia V1 Companion: Proposed Solution

Date: 2026-12-02, test statuses updated 2026-12-04. Status: draft for the owner's review. The server-side mechanics have been run on headless servers on both platforms (section 9). The owner has looked at a companion in a client on Paper (section 9): how it looks passed, how smoothly it moves is still unjudged.

This file proposes how companions work in V1, from the AI app plugin to the character in the world, starting from a single companion and growing to the confirmed limits. It builds on [the refined requirements](hallonia-refined-requirements.md) and uses the same requirement IDs (for example B-03, AI-05).

## How to read this file

Each claim carries one of these labels:

| Label | Meaning |
|---|---|
| Confirmed | The owner said it. |
| Verified | Read directly from source code or vendor documentation on 2026-12-02. |
| Proposed | A recommendation the owner has not confirmed. |
| Tested | Passed in an automated run on a headless server (section 9): Paper 26.3, NeoForge 26.3. Not yet seen in a client. |
| Hypothesis | Expected from reading the code, but not yet seen working in a game. |
| Open | Needs a decision or a spike. |

Terms used here:

- **Companion:** one bot that plays beside its owner. "Bot" in the requirements means the same thing.
- **Mannequin:** Minecraft's built-in player-shaped entity (added in 1.21.9). Unmodded clients already know how to draw it.
- **Core:** the shared Java code that both the Paper plugin and the NeoForge mod use (G-02).
- **Adapter:** the thin platform-specific layer around the core, one for Paper and one for NeoForge.
- **Bridge:** the small local program inside the AI app plugin that connects the app to the game server (T-03).

## 1. Summary

- **What it delivers:** companions in Minion or Cohort mode, driven from the owner's own AI app on the owner's own subscription. The build starts with one companion and grows to the confirmed limits: up to 5 minions per session and 5 sessions at once, or 5 Cohort sessions of one companion each. Changed 2027-01-01: V1 stops at 5 points a connection, so up to 5 minions, or one Cohort with up to two minions ([requirements](hallonia-refined-requirements.md), section 5.9); the larger limits come after V1.
- **Look and operation (Confirmed direction):** a companion has the inventory and functions of a player, operates like a villager, and reuses existing game systems where possible (section 6.9).
- **Body (Proposed, mechanics Tested):** an unmodified vanilla mannequin. The core steers it and the game's own physics move it.
- **Behaviour (Confirmed direction, 2026-12-02):** the companion is modelled on the vanilla villager's behaviour design, not built on a villager entity. Minion and Cohort share one base, and Cohort adds extensions.
- **Who decides what (Confirmed for pose and movement, 2026-12-03; the rest Proposed):** the game runs the companion every tick, and works out its pose and movement from what it is doing. The AI app only changes which order is active.
- **Mobs (Confirmed requirement, mechanism Proposed):** mobs must target and attack companions as they would a player or villager. Vanilla mobs ignore a mannequin, so Hallonia gives each hunting mob one extra target rule (section 6.4).
- **Main risks (Open):**
  - Whether a companion moves smoothly in a client is unjudged, and that decides the Paper walking route. Looks passed: skin, name, gear, the pack and trade screens, two poses and walking legs look right in screenshots from the owner's client (Paper, 2026-12-03).
  - The extra target rule cannot make the breeze or the creaking attack on either platform, or the hoglin on Paper. Phantom, slime, magma cube, ghast and ender dragon are unchecked.
  - ~~The NeoForge run was on 26.1.2, not 26.3.~~ Done 2026-12-04: repeated on 26.3, same results.
  - The server cost of the extra target rule with 200 mobs is recorded on both platforms, with no threshold ([results](epic-0-server-cost-and-mobs-results.md#result)).
  - AI usage per hour of play is unmeasured.

## 2. Decisions so far

| # | Decision | Status | Source |
|---|---|---|---|
| 1 | The first thing built is a single companion in Minion or Cohort mode, driven through an AI app plugin. | Confirmed as the starting point. Consistent with the build order in M-04 and C-03. | Owner, 2026-12-02: "v1 - single bot character using minion (henchmen) or cohort (heroes) mode driven via new AI App integrated Plugin" |
| 1a | Limits: Minion is up to 5 companions per attached AI session, with at most 5 sessions at once. Cohort is 1 session per companion, with at most 5 sessions at once. | Confirmed. Restates M-01, M-02, C-01 and C-02. Since 2027-01-01 V1 has 5 points a connection: up to 5 minions, or one Cohort with up to two minions ([requirements](hallonia-refined-requirements.md), PT-01 and PT-03). | Owner, 2026-12-02 |
| 1b | A companion has inventory and functionality that looks like a player's, operates more like a villager, and reuses existing game systems where possible. | Confirmed direction. How far reuse can go is in section 6.9. | Owner, 2026-12-02 |
| 2 | Both tiers are an enhanced villager-style NPC base with character skins, and Cohort extends it. | Confirmed | Owner, 2026-12-02 |
| 3 | "Villager base" means the behaviour model on a mannequin body, not a real villager entity. | Confirmed | Owner, 2026-12-02: "Behaviour model" |
| 4 | Companions in all tiers are targeted and attacked the same as if mobs saw a player or villager. | Confirmed. This makes B-03 specific. | Owner, 2026-12-02 |
| 5 | The staging in section 4. | Proposed | Not yet answered |
| 6 | The AI app calls the game (AI-05, AI-06), not the game calling the AI. | Proposed | See section 5.2 |
| 7 | A companion's pose and moment-to-moment movement are worked out by the game from context (in a fight, owner sneaking, resting). Neither a person nor the AI sets them. | Confirmed | Owner, 2026-12-03, after seeing a hand-set pose stick in the visual demo: "agree, let game guide them" |
| 8 | Behaviours by version: V1 has follow, fight, sleep and eat. Crafting, and gathering, farming and tasks, start in V2. Detail in section 4.1. | Confirmed | Owner, 2026-12-03: "So far we have follow, fight, sleep (needs polished), and eat, craft, and gather/farm/task should be starting in v2." |
| 9 | Following is automatic: a companion follows its owner without being told to. | Confirmed | Owner, 2026-12-03: "Following, should be automatically and poses should be driven by game ai." |
| 10 | Sleep: a companion sleeps in a nearby empty bed, or on the floor next to its owner's bed while that bed is in use. | Confirmed | Owner, 2026-12-03: "Sleep should be in nearby empty bed or on floor next to player bed in use." |
| 11 | Eating: in V1 the item is shown being used and is then consumed from the inventory. In V2 companions have hunger that runs down with movement and actions as a player's does, and can consume items that give benefits. | Confirmed | Owner, 2026-12-03 (section 4.1) |
| 12 | Crafting (V2): a companion uses a crafting table to make requested or needed items, asked for through a repurposed trade screen. Smelting uses the furnace screen. It always uses the cheapest fuel first. | Confirmed direction. Built on Paper as a demo on 2026-12-04 (section 4.1); the choices that need the owner are in section 4.3. | Owner, 2026-12-03 (section 4.1) |
| 13 | Version names: V1 and V2 are internal and face nobody outside the project. Versions the public can test are called long-term support (LTS), with the usual pre-release stages in their usual order (alpha, beta, gamma, delta) until the proper release. | Confirmed. How the internal versions map onto the public ones is Open. | Owner, 2026-12-03: "anything is not going to be any front-end facing to somebody, and we will refer to test-facing public versions as long-term support, or LTS, and then either alpha, beta, delta, gamma, until we actually get to proper release." On the order: "it's the convention of pre-release using that." |
| 14 | Tiers are configuration, not kinds of companion. A tier's configuration profile says which features, capabilities and roles a companion can use on that tier. A companion is not tied to a tier: the same companion can run as a Cohort in one session and as a Minion in another, and its capabilities lock or unlock by the type of session it is in. Which abilities each tier gets is decided later. Detail in section 6.5. | Confirmed direction. The contents of each tier's profile are deferred by the owner. | Owner, 2026-12-03: "I think that I will differentiate the role abilities later on, because what we can do is create configuration profiles saying what features or capabilities or roles are able to be accessed on that tier of character. And that'll also allow a person to take a specific companion, and they may start running them as a cohort but find that they're a better minion, or vice versa. That way it locks or unlocks based on the type of session that particular companion is doing." |
| 15 | Who sets a tier's profile: both sides, split by what the setting affects. Which tiers and abilities are enabled (Cohort against Minion) is set on the server, so the server's operator sets the standard and can limit or cap involvement. Customisation of the more advanced Cohort roles, and of Auto roles, is likely needed on the client side. Detail in section 6.5. | Confirmed for the server side. The client side is "likely". Decision 16 says what each side means. | Owner, 2026-12-03: "I suspect it'll have to be both if there are defaults that are client impacting versus server-side impacting. Now, to be specific to the prior item we were discussing, which is cohort versus minion enablement, that would be server-side set, so that way the standard is set by the server's operator. Because this will be open source, we want server operators to be able to limit or cap involvement as needed, but at the same time, we will likely need to do customization on the client side for some of the more customizable and more advanced cohort and even auto roles." |
| 16 | Terms: "client side" means the end user, the player, and their side of the equation. "Server side" means the server operator and their side of management and operations. This is the traditional client and server model, and the words name whose side something is on, not a piece of software. | Confirmed | Owner, 2026-12-03: "In accordance with the traditional client and server model, when I'm saying client side, I am talking about the end user player and their side of the equation. When I'm talking server side, I'm talking about the server operator and their side of the management and operations." |
| 17 | Client-side customisation by tier: Minion needs none. Cohort does: as a player selects more advanced features they program in their preferences, in the way of old World of Warcraft macros. Auto has a configuration template, which is the instruction set the AI follows when it plays as a full player companion. Detail in section 6.5. | Confirmed. The format of the preferences and of the template is Open. | Owner, 2026-12-03: "as you get more selections to more advanced features, you're going to need to program in your preferences, similar to old school World of Warcraft macros. And that's why there will be client-side customization at that point. Minion should have no customization needs, but cohort will, and auto will most definitely have a configuration template of some variety, because of the fact that we'll want that in place so that there's an instruction set for the AI to follow when it's trying to be a full-on player companion in that mode." |
| 18 | Setup by tier. Minion is a completely standardised set of heuristics and programmability: it needs a properly installed plugin and a thin client on the client side for the bare functionality, and no other configuration. Cohort needs a configuration file that is proper and valid and matches what the player's account is enabled for on the server. Detail in section 6.5. | Confirmed. Decision 20 says what the thin client consists of. Since 2026-12-08 read with requirement G-09 and the Epic 0 design, decisions 41 to 45: for Minion and Cohort the thin client is the AI app's plugin only. | Owner, 2026-12-03: "the minion tier would be completely a standardized set of heuristics, programmability, and would be completely manageable just as a properly installed plugin and a corresponding thin client on the client side for the bare functionality that's required, but no additional configuration. When it comes to using the cohort level, they would have to have a configuration file that actually has a proper and valid configuration that matches what their account is enabled for on the server." |
| 19 | Access. Hallonia is an open and free implementation where everybody brings their own AI to power it. A server can allow anyone to use Minion, Cohort or Auto, or turn that use on or off with a player whitelist. The whitelist can be a V3 implementation and must be on the roadmap. A community-funded portion may come later. Detail in sections 4.2 and 6.5. | Confirmed: open and free, bring your own AI, and the whitelist on the roadmap for V3. The community-funded portion is "may" and "eventually", and is Open. | Owner, 2026-12-03: "we will offer an option to either allow anyone to use the service of the minion cohort or auto, a open and free implementation where everybody brings their own AI to power it, but there may be a community funded portion that we eventually release that would involve community contributions to be getting a small amount of resources on the gaming colo to empower them to be able to have their own running and such arrangements. And so we want the ability to turn on or off the ability to use this by having a player whitelist if necessary. And that can be a V3 implementation, but it needs to be on the roadmap." |
| 20 | The thin client on the client side is both: the Hallonia plugin in the player's AI app, and software in the player's Minecraft game. This changes G-03, which kept Hallonia server-only and put client-side features in a separate, later project. Detail in section 6.5. | Confirmed that it is both. What the game-side part does is Open (open decision 12). Whether a player needs it, and when it is built, were answered on 2026-12-08 (the Epic 0 design, decisions 42 to 44): it is for Auto, built with Auto. | Owner, 2026-12-03. Asked whether the thin client is the plugin in the player's AI app, or includes software in the player's Minecraft game: "both" |
| 21 | A player who does not run companions can still join with an unmodded game. The game-side part of the thin client is not required for everyone. | Confirmed. This keeps G-04 and B-06 as they are. | Owner, 2026-12-03. Asked whether a player who does not run companions can still join with an unmodded game: "Yes, unmodded joins" |

## 3. Vision against research

| Declared vision | What research says | Verdict |
|---|---|---|
| Use the owner's subscription, no API credits | Allowed only when the owner's own unmodified app does all the AI work and calls the game. Hallonia cannot sign in, host or route. (Verified) | Holds, on one condition: the AI app is open on the owner's PC while they play (H-02). |
| The AI drives the bots | A decision takes seconds. The AI can choose orders but cannot react. | Changes. The game drives the body every tick. The AI supplies intent, plans and voice. |
| Any AI through one standard connector | Tools (MCP) and skills are shared standards. Install, approval and timeouts differ per app. (Verified) | Holds as one bridge and tool list plus three thin packages. Copilot is the least verified. |
| Minion: one session, 1 to 5 bots | One sub-agent per squad, whatever its size. | Holds. Extra bots cost the game, not the AI (estimate). |
| Cohort: up to 5 heroes at once | Claude Code allows about 20 sub-agents, Codex 4 to 6, Copilot Pro 4. Five heroes use about five times the allowance. | Uncertain. A guess is 1 or 2 on an ordinary plan. Unmeasured. |
| Auto: an independent player on its own account | Needs a different body: a network client that logs in. It uses a whole allowance. | Possible as an experiment. Least certain. |
| Player-shaped bots, default skins | The mannequin runs the game's normal movement code. Walking, knockback, damage and armour passed on both platforms (Tested, section 9). The client code animates it (Verified from source, section 6.1). | Works server side, and looks right in a client on Paper. Smoothness of movement is unjudged. |
| Paper and NeoForge, unmodded clients | No blocker found. | Holds, with a standing cost of several Minecraft releases a year. |
| Memory across sessions | The AI apps already keep memory files. (Verified for Claude Code) | Holds, and cheaper than planned. |

**Not deliverable on a subscription:** companions while the owner's app is closed, AI hosted on the server, or an operator offering AI to players. Those need API credits.

**Restated vision (Proposed):** Hallonia gives your AI app a body in your Minecraft world. The game runs the companion's reflexes, and your AI app supplies intent, personality and plans while it is open.

### 3.1 What the provider rules allow

| Allowed | Not allowed |
|---|---|
| The owner runs their own unmodified AI app, signed in to their own plan, and that app calls Hallonia's tools. | Hallonia signing in for the owner, or routing requests through the owner's plan credentials. |
| The owner runs several sub-agents in that app. | Hallonia hosting the AI, or an operator offering AI to other players on a subscription. |

What limits scale is usage, not the rules. Sub-agents draw on the same plan allowance, and each decision resends that sub-agent's conversation. No usage figure has been measured yet (Open).

## 4. Stages (Proposed)

| Stage | The owner gets | Example |
|---|---|---|
| **Proof of concept** | One companion on their own server, Claude Code on the same PC, four orders. | `/hero ask watch the entrance while I mine`. A few seconds later the companion guards and fights back. `/hero follow` works instantly with no AI. Close Claude Code and it keeps guarding. |
| **V1** | Minion and Cohort on Paper (changed 2026-12-29, [decision record 13](decisions/0013-v1-comes-out-for-paper-first.md): NeoForge is the next release; was: both platforms), with a link code, profiles and clear errors. Built in the confirmed order: 1 minion, then 2 to 5; then one Cohort, alone and with one or two minions (changed 2027-01-01, [requirements](hallonia-refined-requirements.md), PT-01 and PT-03; was: then 5 sessions; then Cohort from 1 to 5 sessions). Claude first, then Codex. Each step up is gated on measured AI usage (section 8.1). | "Start my Ranger profile as a Cohort companion." It has the profile's personality, remembers what you said ten minutes ago, and speaks a line with each order. Later in V1: three minions guard the camp on one session. |
| **Long-term stable release** | Goal orders, all three AI apps, shared servers with operator caps, memory, and the limits proven on ordinary plans. | Three minions gather wood while your hero scouts and reports in chat. Next day the hero remembers where the base is. |
| **Full vision** | Mixed modes on one connection, several AI apps at once, Auto. | Auto on Claude plays its own character and asks a Codex-driven squad to guard its build. |

### 4.1 Behaviours by version (Confirmed, 2026-12-03)

What a companion can do, as the owner set it out on 2026-12-03. V1 and V2 are internal versions that nobody outside the project sees (decision 13). The table above was written before that decision and still calls a later stage the "long-term stable release"; how its stages map onto the public LTS versions is Open.

| Behaviour | V1 | V2 | State today |
|---|---|---|---|
| Follow | Automatic. No command is needed. | | Built in the Paper demo and seen in a client. Smoothness is unjudged. |
| Pose | Worked out by the game (decision 7). | | Built in the Paper demo. |
| Fight | Fights what attacks it or its owner. | | Built in the Paper demo. Three fixes and the shield await a look in a client. |
| Sleep | In a nearby empty bed, or on the floor next to the owner's bed while it is in use. | | Built in the Paper demo on 2026-12-03. Where it lies and the bed's state are Tested headless. How it looks is not yet seen in a client. |
| Eat | The item is shown being used, then is consumed from the inventory. | Hunger that runs down with movement and actions, as a player's hunger bar does. Consumables give their benefits. | The V1 part is Tested headless on Paper, and not yet seen in a client. V2 hunger was built in the Paper demo on 2026-12-04 and Tested headless (24 checks: 23 hunger checks plus gather_costs_hunger); not yet seen in a client. |
| Craft | | At a crafting table, for requested or needed items. | Built in the Paper demo on 2026-12-04, with smelting. Tested headless in a real crafting grid and a real furnace (17 checks). The request screen's clicks are not yet run in a client. |
| Gather, farm, task | | Starts here. | Wood and crops are built in the Paper demo as errands (2026-12-04) and Tested headless (23 checks). Not yet seen in a client. "Task" is not started. The scope is Proposed (section 4.3). |

All four V1 behaviours are now built in the Paper demo. V1 as section 8 defines it needs more than these: the AI side has not been started, and NeoForge has a play start of the body only, with the companion following, fighting and keeping a pack (nobody has played it).

The three V2 behaviours were built on 2026-12-04 on the branch `feature/v2-behaviours`, on Paper only, and are waiting for the owner's review. They were merged into `main` the same day (pull request 1, build `64c1f4f`) before any case was run in a client. That was the owner's decision, in their words: "we shouldn't be testing anything that hasn't been committed. I'm okay with publicly declaring I had a bug on something I tested after we pushed it to main branch." What was built where the owner had not said is listed in section 4.3. Results are in the [Paper spike's README](../spikes/body-paper/README.md#results).

Hold and guard (B-05) are not in the list as the owner gave it. Hold is built in the demo. Guard of one place belongs in V1 (owner, 2027-01-01: [requirements](hallonia-refined-requirements.md), B-05); not built.

**V2 eating, what to test (Confirmed):** ordinary food; zombie flesh with its debuff; a golden apple for its buff and its healing.

What the game code already does for a mannequin (Tested on Paper, 2026-12-04):

- Status effects from food are applied to any living entity, and a golden apple's regeneration and absorption work unchanged: a mannequin got Regeneration II and Absorption I with no plugin help, and rotten flesh gave it the Hunger effect.
- The Hunger effect that zombie flesh gives only acts on players. On a companion it shows and does nothing by itself. Hallonia's hunger reads it off the body and drains at a player's 0.005 a tick.
- Food level, saturation and exhaustion exist on players only. Companion hunger is Hallonia's, and is built with a player's numbers in classes with no Minecraft imports, ready for the core.

**V2 crafting, the owner's design (Confirmed direction):**

- A companion uses a crafting table to make items that are requested or that it needs.
- The trade screen is repurposed to ask for them. Its list is filled from what the companion can craft, and from what it has room to take from its owner.
- The owner's example: "they have 45 spruce logs, I open trade and say make charcoal. It would pop the interface for the furnace and I would drag and drop the fuel and material to be cooked from inventories open between myself the player or their inventory."
- With no fuel to start from, the owner can ask the companion to farm fuel by gathering from local trees, leaves and excess saplings.
- Fuel rule: "Always use least expensive/efficient fuel sources." Charcoal first, then saplings or leaf litter, then logs until the first charcoal is made.

Fuel values, for that rule (Verified from the 26.1.2 source):

| Fuel | Items smelted per piece |
|---|---|
| Charcoal | 8 |
| Log | 1.5 |
| Plank | 1.5 |
| Sapling, leaf litter, stick | 0.5 |

One log crafted into four planks smelts 6 items, against 1.5 burned as a log. Once a companion can craft, planks could come before logs in the rule (Proposed). Built both ways on 2026-12-04: planks before logs is what the demo uses, and the order as the owner gave it is built and checked as well (choice C1 in section 4.3).

Limits of the vanilla screens that this design has to work within (Open, for a V2 spike):

- A trade offer shows at most two kinds of ingredient (Verified from the Paper API). Recipes with more would have to be listed as a menu to pick from, with the companion doing the crafting from its pack.
- An unmodded client shows one container and the player's own inventory at a time. A furnace screen cannot also show the companion's pack. Two ways round it: a pack screen with marked fuel, input and output slots, as the worn row is done today; or two screens in turn.
- A furnace screen opened without a furnace block does not smelt by itself. Either the companion uses a real furnace in the world, or Hallonia runs the smelting.

How the Paper demo works within them (built 2026-12-04, Tested headless, not seen in a client):

| Limit | What was built |
|---|---|
| Two kinds of ingredient in a trade offer | A line shows the two largest kinds and the result's tooltip lists all of them. The owner can hand over at most two kinds on the screen; a recipe that needs more from the owner is not offered, and those items go in through the pack screen. |
| One container on screen at a time | Screens in turn, all vanilla: the pack screen, the request screen, and after a smelt request the furnace's own screen. No pack screen with marked slots was needed. |
| A furnace screen without a furnace does not smelt | A real furnace block already in the world. The game cooks; the companion moves items in and out. |

A choice on the trade screen is detected through two public Paper events (finding 18 in the Paper spike's README). No click on the screen has been run in a client yet.

The limits are Hallonia's maximum. An AI app may allow fewer sessions at once than 5 (section 7).

`/hero` is a placeholder command name. The product name is still open (decision 11 in the requirements).

### 4.2 Access on the roadmap (decision 19)

| Item | What it is | When | Status |
|---|---|---|---|
| Open and free, bring your own AI | Anyone on a server may use Minion, Cohort or Auto, each powered by their own AI app and plan. This is the default. | From V1 | Confirmed |
| Player whitelist | The operator can turn the use of Hallonia on or off per player | V3 | Confirmed for the roadmap |
| Community-funded portion | Community contributions pay for a small amount of resources on the gaming colo | "Eventually" | Open |

- **Whitelist, how (Proposed):** build it on each platform's own permission system, so an operator manages it with the permission tools they already run, and add a list of Hallonia's own only if that falls short. Off by default, which keeps the open option. It should be able to name a tier, so a player can be allowed Minion and not Cohort. Not checked on NeoForge.
- **Until V3:** an operator's controls are the server-wide tier switch (decision 15) and the cap per owner (O-10).
- **Community-funded portion, a reading and a risk:** the owner's words are in decision 19. One reading (hypothesis): contributions pay for a share of computing on the colo so that players can run companions there. If that computing is the AI itself, the provider rules in section 3.1 apply: an operator may not offer AI to other players on a subscription, and Hallonia never handles AI credentials (O-07). Routes that could fit are a model hosted on the colo, or a provider's pay-per-use service under its commercial terms. Neither has been checked. No design work is planned until the owner takes this up.

### 4.3 V2 as built: choices for the owner to confirm

Everything in this section is Proposed. The three V2 behaviours were built overnight on 2026-12-04 on `feature/v2-behaviours`. Where the owner's words did not settle something, the simplest thing that works was built, and what vanilla does for a player was preferred. Each choice has a number so it can be confirmed or changed by number.

**Hunger**

| # | Choice |
|---|---|
| H1 | Unhurt, it eats when none of the food would be wasted (bread at a food level of 15). Hurt, it eats as soon as its food level is below 20, because healing needs 18. |
| H2 | A golden apple is medicine: kept until the companion is at half health or less, then eaten before other food and even when full, and not again while its effects are running. |
| H3 | Pack order decides between foods. It eats the first food that passes H1, harmful or not, which is how it comes to eat rotten flesh. |
| H4 | A meal gives no health. The V1 placeholder is gone (open decision 8); healing comes only from being well fed, at a player's pace. |
| H5 | The owner sees hunger three ways: the last slot of the pack's bottom row is a gauge, `/companion hunger`, and one chat line when it becomes too hungry to sprint. |
| H6 | "Sprinting" means the steering walks it at a sprinting player's speed, which it does when more than 8 blocks behind. That distance costs 0.1 a block. |
| H7 | Any movement in water costs a player's 0.01 a block. |
| H8 | It returns after death as a respawned player: food 20, saturation 5, full health. |
| H9 | Hunger runs while it sleeps or holds, as a sleeping player's does. It does not eat while asleep. |
| H10 | On peaceful its food level never drops and it gets 1 health back a second, as a player does. The demo starts on peaceful. |

**Crafting and smelting**

| # | Choice |
|---|---|
| C1 | Planks before logs is on: a log is crafted into 4 planks and one plank is burnt. The owner's exact order is built too and is one word to switch to. |
| C2 | Fuel goes in one piece at a time, so "until the first charcoal" is true to the tick. The cost: the companion stands at the furnace for the whole smelt. |
| C3 | Only charcoal, saplings and leaf litter, planks and logs are ever burnt. With only coal it refuses. Sticks are left alone as an ingredient. |
| C4 | Charcoal is burnt first even for a small job, as the owner's rule says, although one piece smelts 8 items. |
| C5 | A single log with no other fuel is refused: it cannot be both fuel and charcoal. |
| C6 | Fuel the owner puts in the furnace is used before the companion adds any. |
| C7 | It uses a crafting table or furnace within 8 blocks, the distance of the bed search. It does not place, carry or craft its own. |
| C8 | What it makes stays in its pack. The owner is told in chat and takes it from the pack screen. |
| C9 | `craft` makes at least the count asked for (default 1). `smelt` with no count smelts everything. On the screen, a craft line is one craft and a smelt line is everything. |
| C10 | The screen lists only what can be made as things stand, each item once. The commands also craft what is missing on the way. |
| C11 | Handing items over is two steps: choose the line, then click the result. Smelt lines never ask for the owner's items; the furnace screen is for that. |
| C12 | Every request closes the screen. |
| C13 | After a smelt request from the screen, the furnace's own screen opens for the owner. |
| C14 | While it works it does not follow, and there is no leash on crafting or smelting yet: it stays at the furnace if the owner walks off. |
| C15 | Missing items are crafted first, two levels deep (logs to planks to sticks to a tool). |
| C16 | Items are named by game id (`oak_planks`) in chat and in the log. |
| C17 | An arm swing is the only visible sign of crafting, loading and taking. |

**Gathering**

| # | Choice |
|---|---|
| G1 | Scope: wood and crops. Both are errands of one shape, so a later task is another errand. "Task" itself is not built. |
| G2 | The words are `/companion gather wood [count]` and `/companion gather crops [count]`. |
| G3 | For wood the count is a minimum: it finishes the tree it started, so no half-cut trunk is left. For crops the count is exact. |
| G4 | It works on trees and crops within 12 blocks of the owner, nearest first, and stops when the owner is more than 16 blocks away, the distance at which it also drops a fight. |
| G5 | A tree is logs of one kind touching each other, the lowest on soil, with leaves the game grew near the top. Leaves a player placed, stripped logs, posts and walls are never a tree. |
| G6 | Lowest log first, from the ground only, at a player's reach of 4.5 blocks. Logs above that stay. |
| G7 | Only the right kind of tool comes out of the pack (an axe for logs, a hoe for leaves). With none it uses an empty hand, never the sword. |
| G8 | Tools wear as a player's do, 1 per log. The game wears a tool for players only, so this is Hallonia's rule. |
| G9 | It picks up anything within a player's pickup range while working, and walks to drops near the trunk, logs first. A drop on a leaf within reach is brought down by breaking the leaf. A drop it makes no headway towards for 4 seconds is left, and the owner is told how many logs were left lying. |
| G10 | It replants one sapling of the tree's own kind where the trunk stood. With none in the pack it breaks leaves only until one drops. Spare saplings, sticks and apples stay in the pack as fuel. |
| G11 | Leaves in its way are broken, as a player breaks them. |
| G12 | Other plugins are asked before a block changes, in the owner's name, with the events of a player's own breaking and placing (changed 2026-12-29, [decision record 14](decisions/0014-other-plugins-are-asked-in-the-owners-name.md); was: in the mannequin's name, through the event the server raises for a villager's harvest). |
| G13 | When the owner goes too far it stops at once and leaves any drop on the ground. A unit half done (a tree, a plot) is set aside and finished later (heuristics X4 and X5). |
| G14 | The pack is full for wood when there is no room for the next log, and for crops when there is no empty slot. |
| G15 | Crops are what a farmer villager harvests: a fully grown plant on farmland. Stems are left. |
| G16 | A block it breaks drops no experience. |

## 5. How it works end to end

### 5.1 The owner's journey

| # | The owner does | What happens | Status |
|---|---|---|---|
| 1 | Installs the Hallonia plugin in Claude Code from a marketplace (a GitHub repository). Approves Hallonia's tools once. | The plugin adds a local bridge the app launches, skills for each mode, and a sub-agent definition. Claude Code prompts for the server address at install. | Verified as supported. A plugin cannot approve its own tools, so the owner adds one allow rule (AI-09). |
| 2 | Joins the server with their normal Minecraft account and runs a link command. Gets a short-lived code. | The server already verified them with Mojang. The code is tied to their permanent account ID (O-01, O-03). | Proposed |
| 3 | Starts the link in Claude Code and types the code on the page that opens in the browser. (Until 2027-01-01: says the code in Claude Code.) | The AI never sees the code. The app gets a Hallonia token for that owner. This is one AI connection. No AI credentials are involved (O-07). | Confirmed for where the code is typed ([decision record 15](decisions/0015-the-link-code-is-typed-on-a-browser-page.md)); the rest Proposed. Where the token is stored is a spike. |
| 4 | Says "start a Cohort companion from my Ranger profile" (or a Minion). | The AI calls the start tool. The server checks the owner is online, checks points, then spawns the companion beside the owner. | Proposed |
| 5 | Plays, and talks to the companion in game with `/hero ask ...`. | A background sub-agent calls "wait for the next event". The bridge returns when the game has something to decide, with a snapshot. The sub-agent sends one order and waits again. | Hypothesis. Epic 0 proof 1. |
| 6 | Between decisions, nothing. | The companion follows, holds, guards and fights back on game-side behaviour with no AI call (B-05). | Hypothesis. Epic 0 proof 2. |
| 7 | Says stop, or logs out. | The server removes the companion, the wait call returns "session ended", the sub-agent finishes, and points are released once the finish is validated (O-06, PT-09). | Confirmed as a requirement |

### 5.2 Which side calls which

The owner's original example had the game call the AI: `/hero ask` made the plugin run `codex exec` in the background and read back one order. The rescoped requirements have the AI app call the game and wait (AI-05, AI-06).

**Proposed:** keep the example's player experience and use the rescope's plumbing.

| Kept from the original example | Changed |
|---|---|
| `/hero ask <plain English>` as the in-game way to talk to the companion | The request is delivered to the AI app as an event through the wait tool. The game does not launch an AI program. |
| A fixed order list: `FOLLOW`, `HOLD`, `GUARD_HERE`, `NO_CHANGE` (E-01) | |
| Game-side behaviour that runs without the AI (B-05) | |
| A reply that arrives after a newer order is discarded (E-05) | |
| First milestone: `/hero hold` and `/hero ask stay here while I look around` end in the same Java method | |

Reason: a game that launches the AI unattended sits close to the provider rules in section 3.1, and both vendors steer that use toward API keys.

### 5.3 The decision loop

1. The game notices something worth a decision (E-03): an owner request, path blocked, companion badly hurt, goal finished, or a set time passed.
2. The bridge returns that event and a snapshot to the waiting sub-agent (E-04).
3. The sub-agent replies with one order from the fixed list.
4. The server checks the order is not stale, then makes it the active order on the main server thread (G-08).
5. The sub-agent calls the wait tool again.

Design rules for the loop (Proposed, constraints Verified):

- The wait tool returns "nothing yet" on a short timer, about 30 to 60 seconds, and is called again. Long silent waits are cut off differently in each app.
- Each app's tool timeout is set explicitly above that timer (AI-08).
- The companion sub-agent is pinned to a cheaper model to save allowance.

### 5.4 Sessions and limits

| Mode | Companions per AI session | Sessions at once | Points | Status |
|---|---|---|---|---|
| Minion | 1 to 5, working toward one shared goal | Up to 5 | 1 per companion | Confirmed (M-01, M-02, PT-02) |
| Cohort | Exactly 1 | Up to 5; one in V1 | 3 per session in V1 | Confirmed (C-01, C-02, PT-03) |

V1 has a budget of 5 points, and one connection may mix the modes (changed 2027-01-01: [requirements](hallonia-refined-requirements.md), section 5.9, with what each play test uses; until then 25 points, 5 per Cohort session and one mode per connection). Each session is one sub-agent in the owner's app (AI-04). In a Minion session the event snapshot covers the whole squad, and an order names one companion or the squad (Proposed).

## 6. The companion design

### 6.1 Body: what the game code does

Read from the decompiled Minecraft 26.1.2 source and checked against the 26.3 jar, plus the Paper 26.3 and NeoForge 26.3.x sources. All rows are Verified unless marked.

| Need | How vanilla does it | Paper adapter (public API only) | NeoForge adapter |
|---|---|---|---|
| Walk | `LivingEntity.aiStep()` passes the movement input (`xxa`, `yya`, `zza`) and `getSpeed()` to `travel()` every tick. A mannequin runs this unless it is flagged immovable. | Paper has getters for the input but no setters. Add to velocity each tick with `setVelocity`, turn with `setRotation`. (Matched the NeoForge route exactly in the spike, server side) | Write `zza` and `xxa` (public fields), `setSpeed`, `setYRot`. |
| Jump | A `jumping` flag triggers `jumpFromGround()`. | `setJumping(true)` | `setJumping(true)` |
| Gravity, stepping up blocks, knockback, water | Inside `travel()` and `move()`. | Free | Free |
| Leg animation | The client computes it from position change. | Free | Free |
| Arm swing | `swing()` sends an animate packet. The client handler accepts any living entity. | `swingMainHand()` | `swing(...)` |
| Deal damage | The base `doHurtTarget()` only records the target and returns false, so `attack()` does no damage on a mannequin. | `target.damage(amount, DamageSource)` naming the mannequin as the cause | `target.hurtServer(...)` with a mob-attack source |
| Mobs fight back | `HurtByTargetGoal` accepts any living attacker. | Free | Free |
| Mobs start fights | Mobs that hunt look for `Player.class` or villagers only, so they ignore a mannequin. Once a target is set, the attack code accepts any living entity. | Add a target goal through the public goals API (section 6.4) | Add vanilla's own target goal (section 6.4) |
| Route-finding | `PathNavigation`, `NodeEvaluator` and `PathfindingContext` all require a `Mob`. A mannequin is not one. | Not available | Not available |

This meets B-06 (visible to unmodded players), B-07 (public tools on Paper) and G-04 (no new entity types or required network messages).

### 6.2 Body options considered

| Option | Paper internals | Same design on both platforms | Verdict |
|---|---|---|---|
| A. Vanilla mannequin, driven by a controller in the core | 0 | Yes | Recommended |
| B. Subclass `Mannequin` and override its AI hook | Required | No | Rejected. The subclass is lost on save and reload, because the entity type is still `minecraft:mannequin`. |
| C. Fake player | Required | Yes | Rejected for V1. Adding a player needs a network connection object, and `ServerPlayer` refers to it 61 times. It also shows in the tab list and player count. It is the only option where every mob treats the companion exactly as a player with no extra work, so it is the fallback if section 6.4 fails. |
| D. Hidden mob (or villager) doing the walking, with the mannequin kept on top | 0 | Yes | Rejected. Two entities to keep in step, two hitboxes, and villager side effects to switch off. A hidden villager would draw only the 7 mob classes that hunt villagers, not creepers, skeletons or spiders. |
| E. Real villager, re-skinned | Required (packet rewriting) | Yes | Rejected. An unmodded client draws a villager as a villager. |

Option A is option 1 in section 6 of the requirements. Option D is option 2 there.

### 6.3 Behaviour: the villager model

A vanilla villager is organised as sensors, memories and activities (work, rest, meet, idle, panic and five more). Trading is a separate `Merchant` interface that is not tied to the villager entity (Verified). The companion copies that structure in the core. It does not use the villager class.

| Part | Villager example | Companion equivalent (Proposed) |
|---|---|---|
| Role | Profession (farmer, librarian) | Role from the bot profile (guard, porter, scout), with role items (B-04) |
| Sensors | Nearest bed, nearest hostile | Owner distance, hostile nearby, hurt, path blocked, goal finished, timer |
| Memories | Home, job site | Owner, guard post, current target, ID of the latest order |
| Activities | Work, rest, panic | Follow, hold, guard, rest |
| Trading screen | `Merchant` | An exchange screen for handing items over (optional, later) |

Each activity is one small class with a `tick()` that the game calls 20 times a second. An order from the fixed list switches the active activity. A typed command and an AI order go through the same method.

### 6.4 Mob targeting

**Requirement (Confirmed):** a mob that would target a player or a villager targets a companion the same way, in every tier.

**Why it does not happen by itself (Verified):** a hunting mob carries a target rule that searches for one class, usually `Player.class`. A mannequin is neither a player nor a villager, so the search never finds it. Everything after the search works on any living entity: the mob keeps the target while it can see it and is in range, and its attack code uses whatever the target is.

**Mechanism (Proposed):** when a hunting mob enters the world, give it one extra target rule that searches for companions, with the same range and line-of-sight rules as its player rule.

| Mob group | Examples | NeoForge | Paper | Status |
|---|---|---|---|---|
| Goal-based hunters, about 17 hostile classes plus their subclasses | Zombie, skeleton, creeper, spider, witch, pillager, vindicator, evoker, ravager, drowned, blaze, ghast, slime, vex | Add vanilla's own `NearestAttackableTargetGoal` to the mob's `targetSelector`. NeoForge makes that field public. | Add a Hallonia goal through the public `MobGoals` API, which calls `setTarget`. | Tested for 14 types. On both platforms 12 passed every run; the blaze and the vex targeted every run but did not always land a hit inside the arena (on Paper the blaze landed a hit in 10 of 12 runs and the vex in 11 of 12; both are marked EITHER in `expected-results.tsv`). Slimes target a companion but cannot damage it: their contact damage applies only to players and iron golems, so Hallonia has to deal it. The Paper spike does (Tested for a slime, 2026-12-03; magma cube unchecked). Ghast is unchecked. |
| Brain-based hunters that accept a set target | Piglin, piglin brute, hoglin | Set the mob's anger or attack-target memory, which is public vanilla code. Passed in the spike for piglin and hoglin. | The public anger memory works for the piglin (passed in the spike). The hoglin has no public route: `setTarget` is cleared (failed in the spike). | Hoglin is a gap on Paper |
| Brain-based hunters hard-coded to players | Breeze, creaking | Not possible without changing game classes (spike result). | Same | Gap |
| Warden | | Raise its anger and set its target with its own public methods. Passed in the spike. | `Warden#setAnger`. Passed in the spike. | Passed on both |
| Mobs with their own player search | Enderman, phantom, ender dragon | Case by case | Case by case | Open |

Neutral mobs that only attack when provoked (wolf, iron golem, polar bear, zombified piglin) already work through the fight-back path in section 6.1.

What "the same as a player" does not cover with this mechanism: anything the game ties to the player class other than targeting, such as mob spawning near players and sleep. Those are not part of this requirement as stated.

### 6.5 Tiers

| Capability | Minion | Cohort | Requirement |
|---|---|---|---|
| Character skin and name | Yes | Yes | B-02, B-08 |
| Role and role items | Yes | Yes | B-04 |
| Player-style inventory, armour and item use | Yes | Yes | B-04, section 6.9 |
| Fixed order list and activities | Yes | Yes | E-01, B-05 |
| Targeted and attacked like a player or villager, and fights back | Yes | Yes | B-03 |
| Personality from the profile | No | Yes | P-04 |
| Remembers earlier requests in the session | No | Yes | C-04 |
| Says a line in chat with its order | No | Yes | C-05 |
| Voice, exchange screen, daily routine | No | Optional, later | Open |

Each extension is a capability attached to the same companion object, and the mode decides which are switched on. With one companion, this capability set is what separates Cohort from Minion (C-01). Mob targeting is part of the base, so it is the same in both tiers.

**Tier configuration profiles (decision 14, Confirmed direction):**

- **What the owner decided:** the table above becomes data. Each tier has a configuration profile listing the features, capabilities and roles open on that tier. A companion is not a Minion or a Cohort in itself. The type of session it is running in picks the tier profile, and that locks or unlocks its capabilities. An owner can run the same companion as a Cohort, find it is a better Minion, and switch, or the other way round.
- **What is deferred:** which abilities each tier gets. Until the owner decides, the table above is the working assumption and every body behaviour built so far (follow, fight, sleep, eat, shield) is open to both tiers.
- **What it means for the code (Proposed):** one companion class and no subclass per tier. Each capability is a small class of its own, as `Meal`, `Sleep` and `ShieldArm` are in the spike, and the tier profile decides which are attached when a session starts. The Strategy pattern, driven by configuration.
- **Two kinds of profile:** the bot profile (P-01, P-04) says who a companion is, and the owner writes it. The tier configuration profile says what a tier may do.
- **Who sets the tier profile (decision 15):**

  | Layer | Set by | What it holds | Status |
  |---|---|---|---|
  | Defaults | Hallonia, shipped with the plugin and mod | A working tier profile for each tier, so a server runs with no setup | Proposed |
  | Server standard | The server's operator | Which tiers are enabled and which abilities each tier may use on that server. The operator can limit or cap involvement. This is the ceiling. | Confirmed |
  | Client-side customisation | The owner | Customisation for the more advanced Cohort roles and for Auto roles | Confirmed (decision 17). Format Open. |

  **Client-side customisation by tier (decision 17, Confirmed):**

  | Tier | What the player sets up | Why |
  |---|---|---|
  | Minion | Nothing | A minion runs on the server's standard and Hallonia's defaults. |
  | Cohort | Their preferences, programmed in as the advanced features are selected, in the way of old World of Warcraft macros | The more a Cohort can do, the more the player has to say how they want it done. |
  | Auto | A configuration template | It is the instruction set the AI follows when it plays as a full player companion. |

  - **Open, where a Cohort preference runs:** a World of Warcraft macro is a fixed list of steps the game runs with no judgement. If Cohort preferences work that way, the game can run them with no AI call, which costs none of the owner's AI allowance (B-05). If they are instructions the AI reads, each use costs a decision. The first is recommended where a preference is a fixed rule ("eat below 8 health", "never use the golden apple"), and the second where it needs judgement. Undecided.
  - **Fit with the requirements:** the Auto template fits A-07, which gives Auto a sustained reasoning conversation in place of single orders, and its detail waits for V3 with the rest of Auto (A-05). A Cohort's preferences would sit in or beside its bot profile (P-04).

**Setup and access by tier (decisions 18 and 19):**

| Tier | Server side | Client side | Status |
|---|---|---|---|
| Minion | The plugin, properly installed. A standard set of heuristics, the same for everyone. | A thin client for the bare functionality. No configuration. | Confirmed |
| Cohort | The player's account is enabled for Cohort and for a set of abilities | The thin client, plus a configuration file that is valid and matches what the account is enabled for | Confirmed |
| Auto | The player's account is enabled for Auto | The thin client, plus the configuration template (decision 17) | Template Confirmed. The rest is Proposed, by the same rule as Cohort. |

- **The two sides (requirement G-09; owner, 2026-12-08):** "So like doggo, minion and cohort will be server side, but auto requires client side". The table above stands as decisions 18 and 19 gave it on 2026-12-03 and is not rewritten here; it is read with the owner's answers of 2026-12-08 (the Epic 0 design, decisions 41 to 45). Asked whether a player who runs Minion or Cohort companions needs any software in their Minecraft game, the owner's last answer was "No, Paper owners stay unmodded" (decision 42 has the three answers in order): the "thin client" in the Minion and Cohort rows is the plugin in the AI app only, and the game-side part of decision 20 is for Auto, built with Auto ("Build with Auto (Recommended)"), in the game Auto's account plays through and in the owner's own game ("Both"). Asked whether "side" in the 2026-12-08 words has decision 16's meaning, whose side, or means where the software runs, the owner chose "Where software runs (Recommended)"; decision 16's meaning stays for settings and operations. Proposed reading: decisions 15 and 17, which speak of customising Cohort and Auto on the client side in that earlier meaning, then stand as they are. In this file a tier is a mode (decision 18: "the minion tier"); server side and client side are called sides.

- **What the thin client is (decision 20, Confirmed):** two parts on the player's side.

  | Part | What it is | State |
  |---|---|---|
  | In the AI app | The Hallonia plugin with its local bridge, installed once (section 5.1, step 1) | In the design already |
  | In the Minecraft game | A small client mod | New. Not designed. It changes G-03. |

  - **What the spikes show so far (fact):** everything built to date works on an unmodded game client: the body, skin, walking, fighting, the pack screen and the trade screen. So nothing built so far needs the game-side part.
  - **Unmodded players still join (decision 21, Confirmed):** a player who does not run companions joins with an unmodded game and sees them (B-06, G-04). The server must never require the mod to connect: no new entity types and no required network messages, as G-04 already says.
  - **Proposed until 2026-12-08:** the game-side part is needed only by a player who runs companions, and only for what an unmodded game cannot show or do. Since then (the Epic 0 design, decision 42): a player who runs Minion or Cohort companions does not need it; only Auto does.
  - **Cost (estimate):** a client mod is a new deliverable with its own releases for each game version, and one build per mod loader the players use. On Paper it talks to the server over plugin messages; an unmodded client ignores those.
  - **Open:** what the "bare functionality" in the game is, whether Minion can run without the game-side part, which mod loaders, and which version it is built in. V1 as scoped needs none of it. Answered on 2026-12-08 for two of these (the Epic 0 design, decisions 42 to 44): Minion runs without the game-side part, and that part is built with Auto.
- **Three layers, each only narrowing the one above (Proposed):** the server's standard (decision 15), then what the account is enabled for, then the player's configuration file.
- **Checking a Cohort's configuration (Proposed):** the server checks the file when a session starts. A file that is malformed, or that asks for an ability the account is not enabled for, is refused with a message naming the problem. Refusing is recommended over quietly dropping the ability, because a companion that does less than its file says is harder to diagnose than one that does not start. This adds an error case to X-04.
- **Enablement per account before the whitelist exists (Proposed):** until V3, every account on a server is enabled for whatever that server's standard allows. The check above is then against the server's standard. Per-player enablement arrives with the whitelist.
- **Player whitelist (Confirmed for the roadmap, V3):** see section 4.2.
- **Community-funded portion (Open):** see section 4.2.

  - **Order of authority (Proposed):** the server's standard is a ceiling. Anything set on the client side can narrow or shape what a companion does within it, and cannot unlock what the operator switched off. The server enforces it, because the server is the only side an operator controls.
  - **Fit with the requirements:** this sits beside the operator's cap per owner (O-10) and belongs in the same settings.
  - **What "client side" means (decision 16, Confirmed):** the player's side as a whole, not one piece of software. It is whatever the end user controls, and "server side" is whatever the operator controls.
  - **Where client-side customisation can live today (Proposed):** in the owner's AI app and profile files, which the owner already writes and the AI app reads (P-02, P-04). This needs nothing new on the player's machine. Customisation that needs a change to the player's Minecraft game would go in the game-side part of the thin client (decision 20), which G-03 had kept in a separate project after the stable release.
- **Fit with the requirements:** one connection may mix modes since 2027-01-01 (PT-06). Proposed, as before: a companion changes tier by being started in a session of the other type, not in the middle of a session. Points follow the session type as they do now (PT-02, PT-03).
- **Open, from this decision:** what a companion keeps when it changes tier. Its name, skin and inventory should carry over (Proposed). What happens to a Cohort's memory of earlier requests (C-04) when it runs as a Minion, and whether it is there again on return, is undecided.

### 6.6 Code shape

```
AI app (owner's subscription)  --order-->  Core: active order, ticked 20x/s
                                              |  walk / jump / swing / strike
                                           Body interface
                                          /              \
                                Paper adapter        NeoForge adapter
                                          \              /
                                     vanilla mannequin + game physics
```

- **Core:** no Minecraft imports. It holds the orders, activities, sensors and memories, and talks to two interfaces: a body (walk, jump, swing, strike, remove) and a world view (blocks and nearby entities). This is the ports-and-adapters pattern, with orders as commands and activities as states.
- **Adapters:** one class per platform implements the body. NeoForge sets the input in its entity tick event. Paper uses a per-tick task.
- **Tests:** core behaviour runs against a fake body with no server (Q-05).
- **Later bodies:** a different body type would be another adapter, with no change to the core.

### 6.7 Route-finding in steps

1. **Proof of concept:** steer straight at the owner and jump when blocked. There is no catch-up teleport: the owner ruled it out (heuristics M8, 2026-12-05: "Ranger should not be teleporting to me"). Vanilla tamed pets teleport at 12 blocks; the companion does not.
2. **Later:** add A* path search behind a `Navigator` interface in the core. The Pathetic library (MIT, pure Java) is a candidate. Whether it runs on both platforms is unverified.

### 6.8 Cleanup

Tag each companion entity, remove it when the session ends, and sweep tagged entities when chunks load, so a crash leaves no statues behind (Proposed).

### 6.9 Reuse of existing game systems

The owner's direction is that a companion looks like a player, operates like a villager, and reuses existing systems where possible. This table shows how far each existing system can be reused with a mannequin body. Verified from source unless marked.

| Existing system | Reusable? | NeoForge | Paper (public API) |
|---|---|---|---|
| Movement physics and animation | Yes | Section 6.1 | Section 6.1 |
| Armour and hand slots, shown on the body | Yes. Every living entity has them. | Vanilla equipment | `getEquipment()` |
| Armour reducing damage | Yes (Tested on both: a 10-damage hit took 6.0 in full iron). A mannequin has the armour attributes. | Free | Free |
| Backpack inventory | Yes | Vanilla `SimpleContainer`, the class villagers use | `Bukkit.createInventory` |
| Inventory screen for the owner | Yes, as a vanilla chest screen laid out like a player's 41 slots (36, 4 armour, off hand). The real player inventory screen belongs to players only. (Proposed) | Vanilla chest menu | Same inventory object |
| Using items: eat, raise a shield, draw a bow | Partly. `startUsingItem` is on every living entity and starts both (Tested on Paper, 2026-12-03). Eating: the game runs the meal and uses the food up but feeds only players, so Hallonia runs hunger. A meal gives food and saturation, and the game applies the food's own effects (a golden apple's regeneration and absorption, rotten flesh's Hunger effect, section 4.1). Apart from those effects (a golden apple's regeneration does heal), healing comes from being well fed, not from the meal's food points (H4). Shield: the game blocks for any living entity, but wears a shield down and lets an axe knock it aside for players only. Bow: unchecked. | Vanilla method. Untested. | Active-item API. Paper's damage event drops a shield block for anything that is not a player, so the Paper adapter applies the block itself from the shield's own data ([finding 7](../spikes/body-paper/README.md#findings)). |
| Weapon damage from the held item | Yes, once the attribute is added. A mannequin has no attack-damage attribute by default. Tested on both: 2.0 bare-handed, 7.0 with an iron sword. | Add the attribute with `EntityAttributeModificationEvent` | `registerAttribute` |
| Trade or exchange screen | Yes. `Merchant` is separate from the villager entity. | Implement vanilla `Merchant` | `Bukkit.createMerchant` |
| Mobs targeting | Yes | Section 6.4 | Section 6.4 |
| Sleeping in a bed | Yes. The sleeping pose is valid for a mannequin and `startSleeping` is on every living entity. Paper has no public sleep call for a mannequin, so its adapter places the body as the game places a sleeping player and marks the bed occupied (Tested headless on Paper, 2026-12-03; not seen in a client). | Vanilla method | `setPose` |
| Villager brain: sensors, memories, activities, schedule | Only by replacing the mannequin's own brain. Vanilla sensors write to the entity's own protected `brain` field, so a brain held beside the entity stays empty (spike result). See below. | Needs an access transformer to replace the field | Needs internals |
| Villager behaviours | About half. Of the 71 builder-style behaviours, 38 accept any living entity, 26 need a mob and 7 need a villager. Walking to a target and melee are among those that need a mob. | As above | Not in the public API |
| Villager sensors | 10 of 17 accept any living entity. | As above | Not in the public API |
| Pathfinding | No. It requires a mob. | Section 6.7 | Section 6.7 |
| Item pickup helper | No. It requires a mob. Hallonia picks up items itself and plays the vanilla pickup animation. | Not built | Built with `playPickupItemAnimation` (Tested headless, 2026-12-04; the animation is not seen in a client) |
| Hunger and block-breaking progress | No (read from the game code, 2026-12-04). Both belong to players. Hallonia runs its own copy of each rule with a player's numbers, in classes with no Minecraft imports. | Not built | Tested headless |
| Experience, advancements | No (estimate, not read). These belong to players. | | |

**The one real choice is the villager brain.**

| Route | What it reuses | Cost |
|---|---|---|
| 1. Hallonia's core copies the villager brain's design in its own code (section 6.3) | The design, not the classes | No internals on Paper. Hallonia writes its own sensors and activities. |
| 2. Hallonia replaces the mannequin's own brain with a real vanilla brain on both platforms | Vanilla sensors, memories, schedule and about half the behaviours | An access transformer on NeoForge and internals on Paper, against B-07. The core then depends on Minecraft classes and is recompiled for each release. Walking and melee are still Hallonia's code. |

**Recommendation (Proposed):** route 1 for V1, with Hallonia's parts named after the vanilla ones (sensor, memory, activity, schedule) so a later move to route 2 stays contained. Run spike 12 on NeoForge to measure what route 2 would save.

**Inventory at logout (Open):** companions leave when the owner logs out (O-06), so their items need a home. Options: save them on the server against the owner and profile and restore them at the next start, or return them to the owner. Saving is recommended, because items lost on a disconnect is the worse failure. This belongs with the cache spike in P-07.

## 7. AI app plugin

One bridge and one tool list, with a thin package per app (AI-10). Verified from vendor documentation on 2026-12-02 unless marked.

| Topic | Claude Code | Codex | Copilot CLI |
|---|---|---|---|
| Package | Plugin with bridge, skills and sub-agent definition | Plugin with skills and tools. Sub-agent files are separate. | Plugin with agents, skills and tools |
| Server address and token at install | Prompted, secrets kept in the OS secure store | No prompt. The bridge reads its own settings. | No prompt. The bridge reads its own settings. |
| Tool approval | One allow rule by the owner | Approval mode set per tool in config | `--allow-tool` |
| Tool timeout | Long by default. Silent calls are cut at 30 minutes. | Documented as 60 seconds, source says 300. Set it explicitly. | 30 seconds by default. Set it explicitly. |
| Sub-agents at once | About 20 | 4 to 6 | 4 (Pro), 8 (Max) |
| Billing | Plan allowance | Plan allowance, five-hour and weekly limits | Token-based credits |

Against the confirmed limit of 5 sessions at once: Claude Code has room, Codex is at its default ceiling, and Copilot Pro allows 4. Where the app allows fewer, the app's limit applies.

Estimate for Copilot: a loop of 60 to 120 decisions an hour costs about 4 credits an hour on a cheap model and 50 to 60 on a top model.

Tools (T-01, Proposed): link, start companion, give order, get status, wait for next event, stop. The exact list is a spike (E-06).

## 8. Draft definition of done for V1

Each line must pass with Claude connected, on Paper for V1, on NeoForge in the next release (Q-01, [decision record 13](decisions/0013-v1-comes-out-for-paper-first.md)).

1. **Install:** the plugin installs from the marketplace, the server side installs on each platform, and an unmodded client can join.
2. **Link:** a valid code links, an invalid or expired code is refused with a clear message, and the link survives an app restart and a Minecraft name change.
3. **Start:** one companion from a profile appears beside the owner, visible to a second unmodded player, and the start is refused if the owner is offline.
4. **Play:** the companion follows, holds, guards and fights back with no AI call, an owner request produces a new order, and a stale reply is discarded.
5. **Mobs:** a mob that would attack a player or villager attacks the companion without being hit first, in both modes. The list of mob types covered is agreed after spikes 4 and 5.
6. **Modes:** Minion and Cohort each work with one companion, and together on one connection (PT-03), and the Cohort capabilities in section 6.5 are demonstrated.
7. **Scale:** each step in the build order passes before the next: 2 to 5 minions on one session, then one Cohort, alone and with one and two minions. What goes over 5 points is refused with a clear message (changed 2027-01-01: [requirements](hallonia-refined-requirements.md), section 5.9).
8. **Inventory:** the owner can open the companion's inventory, armour shows on the body and reduces damage, and no item is lost or duplicated across a logout.
9. **End:** logout removes the companion and releases points, and the app-closed case behaves as the owner decides. For the Epic 0 proof the owner ruled that it keeps its last order ([Epic 0 design](epic-0-proof-of-direction.md), decision 4, 2026-12-06); for V1 itself the owner ruled on 2026-12-25 (section 10, item 5): "1, for up to 200sec then 2". Reading: keep it for up to 200 seconds, then leave; the count starts at the app's last contact (owner, 2026-12-26).
10. **Errors:** each X-04 case gives a clear message, to the player and to the AI (X-03).
11. **Cross-AI:** the Codex and Copilot bug bash has passed (Q-03).
12. **Faults:** no open fault with high consequences is left, by Q-06 ([the lists](known-issues.md#what-blocks-v1)).
13. **Second player:** a friend has played APP-05. V1 waits for it, the gate of Epic 0 does not ([requirements](hallonia-refined-requirements.md), section 12, item 1).

Proposed, 2027-01-01: the [Book of Life](book-of-life-design.md) (P-08, P-09) becomes a line here once its last delivery is described.

### 8.1 Measures

All from a server-side log of event and order timestamps. Thresholds are set from the Epic 0 baseline.

| Measure | Why |
|---|---|
| Time from event to order applied | Whether the companion feels responsive |
| AI decisions per hour of play | Usage, and how many companions a plan can carry |
| Longest unbroken session | Whether one sub-agent can keep the loop going |
| Paper internals used (target 0) | Cost of each Minecraft release |
| Hours to move to the next Minecraft release | Durability |

## 9. Spikes for Epic 0

Each is a Task marked "Spike:" under the project rules.

**Update, 2026-12-02:** two automated runs covered the server-side parts of spikes 1, 2, 4, 5, 6, 11 and 12: NeoForge 26.1.2 ([results](../spikes/body-neoforge/README.md)) and Paper 26.3 through the public API only ([results](../spikes/body-paper/README.md)). In short: movement, damage, armour and targeting by 14 goal-based mob types passed on both; Paper's velocity route matched NeoForge's input route exactly; the breeze and the creaking cannot be made to attack a mannequin on either platform; the hoglin cannot on Paper; and a real vanilla brain only works if it replaces the entity's own protected brain field. Nothing visual has been tested yet.

**Update, 2026-12-03:** the Paper spike now has a [visual demo](../spikes/body-paper/README.md#visual-demo) for the parts a person has to see. Its code passed two more headless checks (following over a wall, and spawning with a skin, a kit and no save). The owner joined it once from a client: the companion appeared in front of them, and three baby zombies killed the owner and then the companion before anything else could be looked at. The demo now starts on peaceful difficulty. On a second join the owner worked through the look-at list, which has since become the [manual test plan](manualTest_companionBody.md); results and open issues are kept there.

Where each spike stands:

| Spikes | Status |
|---|---|
| 1, 2, 6 | Passed server side on both platforms. Walking speed, ice, water and knockback were identical between the two movement routes. Not seen in a client. |
| 3, 7 | Seen in the owner's client on Paper, in screenshots: skin, name, gear, the pack and trade screens, two poses and walking legs. Open: smoothness of movement, jumping, catch-up, fighting back and being punched. The demo is Paper only. |
| 4 | Passed for 14 goal-based mob types. Tick time with 200 mobs is recorded on both platforms, with no threshold ([results](epic-0-server-cost-and-mobs-results.md#result)). |
| 5 | Recorded. Gaps: breeze and creaking on both platforms, hoglin on Paper. Phantom is unchecked. |
| 11 | Armour and the attack-damage attribute passed on both platforms. On Paper, eating and a raised shield passed headless (2026-12-03); the shield needs a plugin-side rule there (section 6.9). The pack and trade screens were seen in the owner's client. Eating and the shield are not yet seen in a client, and are unchecked on NeoForge. |
| 12 | Recorded: a vanilla brain works only if it replaces the entity's own protected brain field. |
| 8, 9, 10, 13 | Not started. |

The NeoForge run used Minecraft 26.1.2, because that build was already on the machine. ~~It has to be repeated on 26.3.~~ Repeated on 26.3 on 2026-12-04, same results ([NeoForge spike README](../spikes/body-neoforge/README.md)).

| # | Spike | Passes when |
|---|---|---|
| 1 | Paper walking by adding velocity | The mannequin walks at a normal pace, slows in water, slides on ice and is knocked back when hit, as seen on an unmodded 26.3 client |
| 2 | NeoForge walking by movement input | Same checks |
| 3 | Animation | Legs and arm swing are visible on an unmodded client on both platforms |
| 4 | Extra target rule on goal-based mobs | A zombie, a skeleton and a creeper each attack an untouched mannequin from the same distance at which they attack a player, on both platforms. Server tick time with 200 mobs carrying the rule is recorded (done, [results](epic-0-server-cost-and-mobs-results.md#result)). |
| 5 | Brain-based and special mobs | For piglin, piglin brute, hoglin, breeze, creaking, warden, enderman and phantom: a working route on each platform, or a recorded gap |
| 6 | Damage | The companion's strike hurts a mob and the mob fights back |
| 7 | Default skin | A chosen built-in skin shows on the mannequin |
| 8 | Wait loop | A Claude Code sub-agent keeps the wait, decide, order loop going for an hour, with decisions per hour and allowance used recorded |
| 9 | Same loop in Codex | As spike 8 |
| 10 | Prior art | Numen and Blockpal AI (AI-driven companions over MCP) and RPP (mannequin NPCs on Paper) are reviewed, with licences checked, before the proof of concept is designed |
| 11 | Inventory and items | The owner opens the companion's inventory in a chest screen on an unmodded client; worn armour shows and reduces damage; the attack-damage attribute can be added without breaking an unmodded client; the companion eats and raises a shield |
| 12 | Vanilla brain on a mannequin (NeoForge only) | A real vanilla `Brain` is attached and ticked, and the number of sensors and behaviours that work unchanged is recorded |
| 13 | Usage at scale | Allowance used per hour is recorded for 1, 3 and 5 minions on one session, and for one Cohort session, alone and with one and two minions (changed 2027-01-01 ([requirements](hallonia-refined-requirements.md), section 5.9); was: for 1 and 2 Cohort sessions) |

If spike 4 fails, the mannequin body cannot meet the mob requirement and option C (fake player) has to be reconsidered, with its cost.

## 10. Open decisions for the owner

1. **Staging:** does section 4 match what Hallonia should be?
2. **Reuse against internals:** route 1 or route 2 for the villager brain (section 6.9)? Route 2 reuses more and breaks B-07 on Paper.
3. **Inventory at logout:** saved on the server, or returned to the owner (section 6.9)?
4. **Which side calls which:** accept section 5.2?
5. **AI app closed mid-play:** answered by the owner on 2026-12-25: "1, for up to 200sec then 2". Reading: option 1 was "Keep the last order", option 2 "Leave"; the companion keeps their last order for up to 200 seconds, then leaves. On when the 200 seconds start, the owner answered on 2026-12-26, "At the last contact (Recommended)" (card: "The count starts when the app was last heard from, so they leave after 200 seconds in all. The game's "gone" line comes at 120 seconds, 80 seconds before they go."). Reading: they leave 200 seconds after the last contact; the "gone" line is counted from the last wait_for_event arrival with no wait open, or comes at once on a stop, and 120 is a setting, so the 80 seconds hold only at the default, if that wait was the last contact and there was no stop. Not built. (Earlier text: keep the last order until logout, recommended; the owner's ruling for the Epic 0 proof, 2026-12-06, is unchanged and is for the proof.)
6. **Mob coverage for V1:** must every mob type in section 6.4 be covered before V1, or can the brain-based and special mobs follow in a later version if spike 5 finds gaps on Paper? **Answered through Q-06, 2027-01-01:** hoglin, breeze and creaking, which do not attack a companion, have low consequences and are a known limit (LIM-32 in the [known issues](known-issues.md)). That is the rule applied, not the owner's own word on these mobs; the owner can move it.
7. **Epic 0:** does it gate the other epics (decision 1 in the requirements)? **Answered:** yes, and the proof on Paper opens V1 ([requirements](hallonia-refined-requirements.md), section 12, item 1).
8. **Built for V2 as H4 (section 4.3), awaiting the owner's confirmation; see section 10 item 14.** **Healing in V1:** decision 11 says V1 eating shows the item and consumes it, and hunger comes in V2. The game restores nothing when a companion eats. Does eating restore health in V1? The demo's placeholder is one health point per point of the food's nutrition. Recommended: keep it for V1 as it is, because without it a V1 companion has no way to recover, and replace it with hunger-driven healing in V2. The swap is about 5 lines of the eating code (estimate), and since V1 is internal (decision 13) nobody outside sees the healing pace change.
9. **Guard:** B-05 lists guard beside follow and hold, and it is not in the owner's V1 list (section 4.1). V1 or later? **Answered 2027-01-01:** V1, one place (B-05).
10. **Return after death:** where and when does a companion come back? The demo's placeholder, as the owner ruled it on 2026-12-07 (the build follows): at its owner's respawn point or the world's spawn, 5 seconds after dying or later, once no monster is within 10 blocks of that place and there is ground there to stand on. It no longer waits for its owner to be alive: the owner ruled that it may return while they are dead, as long as they are still on the server (the Epic 0 design, decision 31). The lines the owner hears around it are the owner's own (the same design, decision 30). Answered by the owner on 2026-12-25: "3, when adventuring for now, mechanics can evolve later". Reading: option 3 was "Beside you, once safe"; while adventuring the companion returns beside the player once safe, and otherwise the placeholder above stays (the owner's home, once safe). On what counts as adventuring, the owner answered on 2026-12-26, "Away from home (Recommended)" (card: "You're more than a set distance from your bed or respawn point, or in the Nether or the End. The game always knows this, so nobody has to announce anything."). Then, on how far: Owner, 2026-12-26, on a card. Asked: "How far from your bed or respawn point do you have to be to count as adventuring? If a companion dies while you're that far away, it comes back beside you; any closer, it comes back at home. The Nether and the End always count." Answer: "128 blocks (Recommended)". Reading: the subject is the player. A companion is adventuring when its owner is more than 128 blocks from the owner's own bed or respawn point, or is in the Nether or the End; the game knows this. Settled: the number is 128, no longer a proposal. Not built. The owner expects the mechanics to change later. Since 2027-01-01 the companion goes on with its job after every return ([design](book-of-life-design.md), section 4). Not built.
11. **Tier abilities (deferred by the owner, decision 14):** which features, capabilities and roles each tier's configuration profile opens, and what a companion keeps when it changes tier (section 6.5). Who sets the profiles is answered by decisions 15 and 16. Not needed until the first Cohort-only capability is built.
12. **Game-side thin client (decision 20):** the thin client is both the AI app plugin and software in the player's Minecraft game. A player who does not run companions still joins unmodded (decision 21). Still to decide: what the game-side part does, whether Minion works without it, which mod loaders, and which version it is built in (section 6.5). **Answered in part, 2026-12-08** (the Epic 0 design, decisions 42 to 44): Minion and Cohort work without it (the owner's last answer: "No, Paper owners stay unmodded"); it is for Auto, built with Auto ("Build with Auto (Recommended)"), in the game Auto's account plays through and in the owner's own game ("Both"). Still to decide: what it does, and which mod loaders.
13. **Community-funded portion (decision 19):** what the contributions pay for and who may use it (section 4.2). Not needed before the whitelist in V3.
14. **V2 as built (2026-12-04):** 43 choices were made where the owner had not said, to get the three V2 behaviours running. They are in section 4.3, numbered so each can be confirmed or changed. Decision 8's V2 half is built: a meal gives no health, and healing comes from being well fed.

Of the first 12 decisions in section 12 of the requirements, those answered since say so there, most of them on 2027-01-01; the others are still open. Items 13 to 17 there were added and answered on 2026-12-08 and touch decisions 15 to 18 and 20 here.

## 11. Effect on the requirements

Nothing in the requirements file was changed for this proposal (the requirements have since gained G-09, Q-07 and A-10 from the owner's words of 2026-12-08, which is not this proposal's doing). If this proposal is accepted, these would be updated:

| Item | Change |
|---|---|
| Section 6, the bot body problem | Option 1 becomes the recommendation, with the mechanics in section 6.1. The "untested whether it animates walking" note is replaced by the code reading and spike 3. |
| B-03 | Add the owner's rule: companions in all tiers are targeted and attacked the same as if mobs saw a player or villager. |
| C-01 | "More capability" is defined by the table in section 6.5. |
| E-01, E-06 | First order list is `FOLLOW`, `HOLD`, `GUARD_HERE`, `NO_CHANGE`. |
| B-04 | Add: a companion has a player-style inventory, armour and item use, and reuses existing game systems where possible. |
| O-06, P-07 | Add what happens to a companion's items at logout, once decided. |
| Section 9 and section 10 | The limits and build order in M-01 to M-04 and C-01 to C-03 stand. The roadmap's V3 row gains the player whitelist (decision 19). |
| O-10 | Add beside it: the operator sets which tiers and abilities are enabled (decision 15), and from V3 can turn use on or off per player with a whitelist (decision 19). |
| C-01, P-04 | Add: a Cohort needs a valid configuration file that matches what the player's account is enabled for (decision 18). A Minion needs none. |
| X-04 | Add the error case: Cohort configuration invalid, or asks for an ability the account is not enabled for. |
| G-03 | Change: Hallonia is no longer server-only. The player's side has a thin client in two parts, the AI app plugin and a small mod in the Minecraft game (decision 20). Players who do not run companions still join with an unmodded game (decision 21), so that sentence of G-03 stays, and G-04 and B-06 are unchanged. Since 2026-12-08 read with requirement G-09 and the Epic 0 design, decisions 41 to 45: the small mod in the game is for Auto only; Minion and Cohort need none. |

## 12. Sources

- Minecraft 26.1.2 decompiled source (local build cache) and the 26.3 game jar, read with `javap`: `LivingEntity`, `Avatar`, `Mannequin`, `Mob`, `Villager`, `AbstractVillager`, `Merchant`, `TargetGoal`, `HurtByTargetGoal`, `TargetingConditions`, `PathNavigation`, `PathfindingContext`, `PlayerList`, `ServerPlayer`, `ClientPacketListener`. Mojang's source is not redistributable and is not in this repository.
- Paper `main` branch (26.3): `org.bukkit.entity.Mannequin`, `LivingEntity`, `Mob`, `Entity`, `com.destroystokyo.paper.entity.Pathfinder`, `CraftMannequin`, `CraftLivingEntity`.
- NeoForge `26.3.x` branch: `EntityTickEvent`, `LivingChangeTargetEvent`, `FakePlayer`, `NetworkRegistry`, and the access transformer that makes `Mob.targetSelector` public.
- For mob targeting: vanilla `NearestAttackableTargetGoal`, `Mob`, and the mob AI classes; Paper `com.destroystokyo.paper.entity.ai.Goal`, `MobGoals` and `org.bukkit.entity.memory.MemoryKey`.
- Claude Code, Codex and Copilot CLI documentation, as listed in section 14 of the requirements.
- The owner's original `/hero ask` example, relayed from the Project Hallonia architecture session.
