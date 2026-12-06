# 4. A companion copies a player's game rules only where a player would notice; a plain mob is the body fallback

- **Status:** accepted, both parts. Part 2 on 2026-12-05 ("yes to both"); part 1 confirmed by the owner the same day ("confirmed, mark it accepted").
- **Date:** 2026-12-05. Proposed by Claude.
- **Owner's words, 2026-12-05:** "yes to both". This answered two things:
  - whether a decision record should set how closely companions copy the player's rules;
  - whether option 4 of the requirements, section 6, is an acceptable fallback.
- **Owner's principle, 2026-11-30:** bots must act and look right, and they may not need the fidelity of the manual (player) path.
- **Standard:** AI level of detail (LOD), measured by what the player notices. Verified 2026-12-05 in Ben Sunshine-Hill, "Phenomenal AI Level-of-Detail Control with the LOD Trader", *Game AI Pro*, chapter 14, 2013 (http://www.gameaipro.com/GameAIPro/GameAIPro_Chapter14_Phenomenal_AI_Level-of-Detail_Control_with_the_LOD_Trader.pdf). It picks each AI feature's detail level "to minimize the probability that the player will notice an issue", and calls a noticed issue a Break in Realism. LOD for AI as a named practice is also in Mahdi et al., "Level of Detail based AI Adaptation for Agents in Video Games", ICAART 2013 (https://scitepress.org/Papers/2013/42615), which grades detail by an agent's role to hold the frame rate. Hallonia adapts it: the trade-off is the cost of re-checking copied rules each release, not CPU time, and fairness is an extra reason to keep full detail.
- **Disposition:** Adapt.

## Context

A companion's body is a vanilla mannequin. The game runs a player's rules (hunger, block-break time, reach) only for players, so each rule a companion follows has one of three sources.

| Source | What it means | Cost each Minecraft release |
|---|---|---|
| **G, game-supplied** | Read from the server through the public API | None, beyond the API |
| **P, player rule copied** | The game's arithmetic for a player, copied into `core` and named for its source | Re-read the source and check every constant |
| **E, equivalent effect** | A simpler rule of Hallonia's own that a watching player cannot tell from P over a session | Only when the visible behaviour changes |

What the Paper spike uses today, on `main`:

| Behaviour | Source | Where |
|---|---|---|
| Mob hostility toward a companion | G: vanilla's target goal through `MobGoals` | `HuntCompanionGoal` |
| Recipes and furnace results | G: `Bukkit.recipeIterator()` | `RecipeBook` |
| Tool speed against a block | G: `Block#getDestroySpeed` | `Toolbelt` |
| Break time from that speed | P: `BlockBehaviour.getDestroyProgress` | `core/BreakTime` |
| Reach | P: `Player.isWithinBlockInteractionRange` | `core/Reach` |
| Walking speed and friction | P: the acceleration of `travel()`, applied as velocity, the only public route | `Walker` |
| Hunger | P: 18 constants from `FoodData` and `FoodConstants`, plus three rules marked as Hallonia's own | `core/HungerRules`, `core/Hunger*` |
| Route finding | Neither, because the game's pathfinder needs a `Mob`. A* behind a `Navigator` is planned. | `FollowSteering` (pull request 16) |

The P rules were read from the 26.1.2 source and confirmed against the 26.3 jar. Each needs that check again on every release we move to.

## Decision

### Part 1: fidelity (accepted)

1. Mechanics follow this order:
   - Use **G** where the API supplies it.
   - Otherwise use **E**.
   - Use **P** only when one of these holds:
     - **Visible:** a player watching a session would notice the difference (how long a job takes, how far the companion reaches, how fast it walks).
     - **Fair:** E would let a companion do something a player cannot (reach through a wall, mine faster, never go hungry while working).
2. **Behaviour judgement is not covered by this record.** It stays as close to a player as the player heuristics can make it: what to take, what to leave, when to stop. "Act and look right" is the bar for behaviour. This record is about the arithmetic underneath.
3. **Auto is out of scope.** An Auto character is a real player, so the game runs every rule for it (A-01).
4. **What is already built stays.**
   - Break time, reach and walking are Visible and stay P.
   - Hunger stays P while its constants keep matching. It falls back to E if a release changes them and no player-visible reason exists to re-copy them.
   - Nothing is removed to satisfy this record.
5. **New behaviours start at E,** and justify any P rule in their manual test plan, naming Visible or Fair.
6. **Per mode:**
   - Minion and Cohort use the same mechanics.
   - Cohort's extra capability (C-01) is more AI attention, not more exact arithmetic.

### Part 2: the body fallback (accepted)

Option 4 of the requirements, section 6, is an acceptable fallback: an ordinary mob with a name tag in place of a player-shaped body.

- It is used only if the mannequin fails the proof on either platform.
- It gives up B-02 (player-shaped, default skins) for the versions it is used in.
- The mannequin route stays the plan: the spikes pass 134 of 138 checks on Paper and 31 of 35 on NeoForge, with four known gaps on each (spike READMEs, 2026-12-05).
- The likeliest failure left is route finding.

## Consequences

**Good**
- Fewer copied constants to re-check per release.
- New behaviours are cheaper to build.
- The reason for every P rule is written down where it is used.

**Bad**
- An E rule can drift from what players expect. The manual test plans are where that shows: a "why did it do that" finding traced to an E rule moves it to P.

**Measure**
- **P constants in `core`, and the time to re-check them per release.** The data is the constant names, each named for its source. Today: 18 in `HungerRules` plus the formulas in `BreakTime` and `Reach`.
- **Manual-test findings traced to a fidelity choice.** The data is the result column of the manual test plans.

**Revisit**
- When a Minecraft release changes a P constant.
- When the first E rule ships.
- If the owner sets a different bar per mode.

## Alternatives

| Alternative | Why not |
|---|---|
| Copy every player rule (P everywhere) | Most code and the highest cost per release, for detail a watcher often cannot see. B-07 exists to avoid rebuilds per release. |
| No player rules at all (E everywhere) | Reach and break time are visible within minutes, and an unfair companion breaks the experience. |
| A different bar for Minion and Cohort | Two sets of mechanics to test, for a difference the requirements put in AI attention, not in the body |
