# 11. Tier 0 stays Hallonia's own code; the game's brain is not used for it

- **Status:** Proposed. It needs the owner's word.
- **Standard:** the game's own behaviour system for its mobs: a brain with activities, behaviours, sensors and memories.
- **Disposition:** Deviate. The parts of it that move a body, turn it and let it fight accept only a `Mob`, and a companion's body, a mannequin, is not one.
- **Issue:** [#24](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/24), from the [AI decision design](../ai-decision-design.md), section 2, "Tier 0 option: the vanilla Brain".

Labels: **Verified** is read in the game's decompiled 26.3 source, the Paper API 26.3 or this repository on `main` at `6edfaf8a`. **Tested** is seen in a server check. **Hypothesis** is neither.

## Context

Tier 0 is what a companion does on every tick with no model asked: follow, go round, fight, eat, sleep, work. Today it is the project's own code. The design calls that a Deviate from the game's brain, and gives one reason: the check `vanilla_brain_on_mannequin` passed only after the brain took the place of a protected field by reflection. Whether that cost is acceptable was left open.

What that check shows (Tested): the game's sensor for nearby entities fills its memory for a mannequin. It has the sensor for who hurt the body too, and reports what that remembered, but passes without it. The brain in it has no behaviours, and the check ticks it by hand (`spikes/body-neoforge/src/main/java/dev/hallonia/spike/Checks.java:922-963`). So it says nothing about whether the game's behaviours, or its scheduling of them, work on this body.

## What was counted

| Question | Answer (Verified) |
|---|---|
| What is the body? | `Mannequin` extends `Avatar`, which extends `LivingEntity`. It is not a `Mob` |
| How many stock behaviours are there? | 90 classes in the folder `net.minecraft.world.entity.ai.behavior`; how they were counted is below the table |
| How many accept any `LivingEntity`? | 33 |
| How many demand a `Mob` or something narrower, such as a villager? | 57 |
| Which demand a `Mob`, of those tier 0 would need? | Walking to a target (`MoveToTargetSink`), turning to look (`LookAtTargetSink`), choosing whom to fight (`StartAttacking`), closing in (`SetWalkTargetFromAttackTargetIfTargetOutOfReach`), striking (`MeleeAttack`), dropping a target (`StopAttackingIfTargetInvalid`), swimming (`Swim`) |
| What do the other 33 do? | Most set or clear a memory, such as a walk target. The class that walks to it is `MoveToTargetSink`, so on a mannequin the target is set and nobody goes. A few act on any body: sleeping in a bed, waking, mounting, opening doors |
| Who ticks a brain? | 20 entity classes, each a `Mob`. Nothing ticks a mannequin's |
| What does Paper's public API offer? | Reading and writing some memories (`MemoryKey`). No brain, sensor, activity or behaviour. Its goals (`MobGoals`) are for a `Mob` |

How the behaviours were counted: for each class, the type its `Behavior<…>` names, or the bound of the type its public factory methods return. If a class has several, the widest type counts. Left out: 13 helper classes (the base types and utilities, such as `Behavior`, `GateBehavior` and `TriggerGate`), and the subfolders, one of which holds the warden's own behaviours. Counted with the subfolders, or with fewer helpers left out, the share stays near a third (33 of 90; 36 of 99 with the warden's). A type that accepts any `LivingEntity` says only that the behaviour can be given to this body, not that it works on it.

## What each route costs

| | The game's brain | Own code (today) |
|---|---|---|
| Stock parts reused for following and fighting | Perhaps the scheduler, and the sensors for who is near and who hurt it (only the first is shown to work here). Every step that moves, turns or strikes is still written here | None |
| NeoForge | One access transformer for the `brain` field, and a tick of our own | Nothing |
| Paper | Server internals: there is no public way in. The loop contract counts those with a target of 0 ([epic-0-loop-contract.md](../epic-0-loop-contract.md), "Paper internals used"), and requirement B-07 (Proposed) prefers public tools | Nothing: public API only |
| One shared core with thin adapters (requirement G-02) | The order of behaviours would sit in the game's brain on NeoForge, and somewhere else on Paper | Possible, and the target. Not so today: the rules are partly in the core, the order of a tick is in Paper's `DemoCompanion`, and the mod does not walk, follow or fight yet |
| Tests without a server | A brain needs a server level to tick | The core's unit tests |
| At a new Minecraft version | The brain's classes and the protected field are read again | The copied player rules are read again ([decision 4](0004-mechanics-fidelity-by-what-a-player-sees.md)) |

## The strongest case for the brain

The brain is more than its behaviours. Its memories and one of its sensors are shown to work on this body, and nothing found says that its scheduler would not. The behaviours that need a `Mob` could be written here, on top of the game's scheduler. Tier 0 needs a scheduler in any case, and the game's is tested and known.

What stands against it:

- **Paper has no public way in.** The scheduler would run on NeoForge only, or the target of no Paper internals goes. With it on one platform, the order in which a companion does things would be written twice, and the two can drift apart. G-02 does not forbid that in so many words. It asks for one shared core with thin adapters, and that order is a rule, not an adapter's work.
- **What is saved is small.** Today's order is two short methods (`DemoCompanion#tickParts` and `restOrFollow`), and today's fight needs neither sensor: it asks the world for the mobs nearby and takes the nearest that targets the companion or their owner (`Fight#nearestAttacker`).
- **What is written here anyway is the large part:** walking, going round, fighting, eating and every errand.

## What the issue asks for and this record does not have

Issue #24 asks for the cost of both routes "measured on both platforms, not estimated". The counts above are measured. **Server time is not, so that point is not met.** On Paper it cannot be measured without breaking the rule on internals. On NeoForge it can: the project's own walking and striking, once inside the game's scheduler and once without it. That alone would still not be "both platforms". This record holds that the result would not change the decision, since Paper decides it. That is a judgement, and the owner may want the number all the same.

The smallest run for it: "turn on the nearest attacker and strike it" (`spikes/body-paper/src/main/java/dev/hallonia/spike/paper/Fight.java`, written again for NeoForge), with 1, 5 and 20 bodies.

## Decision (Proposed)

**Tier 0 stays the project's own code, with its rules in the core.** The game's brain is not used for a companion. The order of a tick moves to the core with the behaviours, so that both platforms share one.

The owner has two answers:

- **Accept,** and with it that no server time was measured.
- **Keep issue #24 open** until there is evidence. The record then stays Proposed.

What stays open to use, case by case:

- **A single rule of the game** where one fits, taken over as a rule in the core and named for its source. The way villagers open and close doors is an example ([#45](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/45)).
- **The brains of the mobs** that hunt a companion. Those are `Mob`s, and the special-mob checks use their memories already.

## Consequences

Good:

- Both platforms can share one set of rules and one order, tested without a server.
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

- **The brain on NeoForge, own code on Paper.** Two schedulers for one companion: every change to what outranks what is made and tested twice.
- **The game's scheduler and sensors, with behaviours of our own.** The strongest case, above.
- **A hidden `Mob` that does the walking, with the mannequin on top.** It would make the stock behaviours usable. The [V1 proposal](../v1-companion-proposal.md) rejected it as a body already: "Two entities to keep in step, two hitboxes, and villager side effects to switch off."
