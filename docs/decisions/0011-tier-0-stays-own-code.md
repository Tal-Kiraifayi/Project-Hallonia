# 11. Tier 0 stays Hallonia's own code; the game's brain is not used for it

- **Status:** Proposed. It needs the owner's word.
- **Standard:** the game's own behaviour system for its mobs: a brain with activities, behaviours, sensors and memories.
- **Disposition:** Deviate. The parts of it that move a body, turn it and let it fight accept only a `Mob`, and a companion's body, a mannequin, is not one.
- **Issue:** [#24](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/24), from the [AI decision design](../ai-decision-design.md), section 2, "Tier 0 option: the vanilla Brain".

Labels: **Read** is read in the game's decompiled 26.3 source, the Paper API 26.3 or this repository on `main` at `6edfaf8a`. **Tested** is seen in a server check. **Estimate** is neither.

## Context

Tier 0 is what a companion does on every tick with no model asked: follow, go round, fight, eat, sleep, work. Today it is the project's own code. The design calls that a Deviate from the game's brain, and gives one reason: the check `vanilla_brain_on_mannequin` passed only after the brain took the place of a protected field by reflection. Whether that cost is acceptable was left open.

What that check shows (Tested): two of the game's sensors fill their memories for a mannequin. The brain in it has no behaviours, and the check ticks it by hand (`spikes/body-neoforge/src/main/java/dev/hallonia/spike/Checks.java:927-953`). So it says nothing about whether the game's behaviours work on this body.

## What was counted

| Question | Answer (Read) |
|---|---|
| What is the body? | `Mannequin` extends `Avatar`, which extends `LivingEntity`. It is not a `Mob` |
| How many stock behaviours are there? | 90 classes in `net.minecraft.world.entity.ai.behavior`, helpers left out |
| How many accept any `LivingEntity`? | 33 |
| How many demand a `Mob` or something narrower, such as a villager? | 57 |
| Which demand a `Mob`, of those tier 0 would need? | Walking to a target (`MoveToTargetSink`), turning to look (`LookAtTargetSink`), choosing whom to fight (`StartAttacking`), closing in (`SetWalkTargetFromAttackTargetIfTargetOutOfReach`), striking (`MeleeAttack`), dropping a target (`StopAttackingIfTargetInvalid`), swimming (`Swim`) |
| What do the other 33 do? | Most set or clear a memory, such as a walk target. The class that walks to it is `MoveToTargetSink`, so on a mannequin the target is set and nobody goes |
| Who ticks a brain? | 20 entity classes, each a `Mob`. Nothing ticks a mannequin's |
| What does Paper's public API offer? | Reading and writing some memories (`MemoryKey`). No brain, sensor, activity or behaviour. Its goals (`MobGoals`) are for a `Mob` |

How the behaviours were counted: for each class, the type its `Behavior<…>` names, or the bound of the type its public factory methods return. The smallest type a class accepts anywhere counts.

## What each route costs

| | The game's brain | Own code (today) |
|---|---|---|
| Stock parts reused for following and fighting | The scheduler, and the sensors for who is near and who hurt it. Every step that moves, turns or strikes is still written here | None |
| NeoForge | One access transformer for the `brain` field, and a tick of our own | Nothing |
| Paper | Server internals: there is no public way in. The loop contract counts those with a target of 0 ([epic-0-loop-contract.md](../epic-0-loop-contract.md), "Paper internals used") | Nothing: public API only |
| Both platforms the same (requirement G-02) | Only if Paper's rule is given up | Yes: the rules sit in the core |
| Tests without a server | A brain needs a server level to tick | The core's unit tests |
| At a new Minecraft version | The brain's classes and the protected field are read again | The copied player rules are read again ([decision 4](0004-mechanics-fidelity-by-what-a-player-sees.md)) |

## Why no server time was measured

The issue asks for a cost that is measured, not estimated. The counts above are measured. Server time is not, for one reason: the stock behaviours that a timing would compare cannot be put on this body. A run would time the project's own walking and striking inside the game's scheduler against the same code without it. That number would not change the decision, and it would cost a second build on each platform.

If the owner wants it all the same: the smallest slice is "turn on the nearest attacker and strike it" (`spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Fight.java`), with 1, 5 and 20 bodies, on both platforms.

## Decision (Proposed)

**Tier 0 stays the project's own code, with its rules in the core.** The game's brain is not used for a companion.

What stays open to use, case by case:

- **A single rule of the game** where one fits, taken over as a rule in the core and named for its source. The way villagers open and close doors is an example ([#45](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/45)).
- **The brains of the mobs** that hunt a companion. Those are `Mob`s, and the special-mob checks use their memories already.

## Consequences

Good:

- Both platforms share one set of rules, tested without a server.
- Paper stays on the public API.

Bad:

- Every behaviour is written here. Nothing the game adds to its brains arrives by itself.
- The scheduler (what outranks what in a tick) is the project's own too, and must stay readable as behaviours are added.

**Measure:** the count of Paper internals used stays 0.

**Revisit when** one of these is true:

- The game makes the mannequin a `Mob`, or gives it a brain that it ticks.
- Paper's public API lets a plugin give an entity behaviours.
- The order of tier 0's behaviours becomes hard to follow in the code. Then a scheduler is needed, and the game's is one candidate.

## Alternatives

- **The brain on NeoForge, own code on Paper.** Two sets of behaviour for one companion, against G-02.
- **A hidden `Mob` that does the walking, with the mannequin on top.** It would make the stock behaviours usable. The [V1 proposal](../v1-companion-proposal.md) rejected it as a body already: "Two entities to keep in step, two hitboxes, and villager side effects to switch off."
