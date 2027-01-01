# 8. One case, APP-05, may be played on a new world on a server someone else hosts

- **Status:** Confirmed. The owner, asked on 2026-12-10 whether a run of this case on a new, empty world on a server someone else hosts counts, answered: "Yes, for this test only (Recommended)". Everything below that goes beyond those words is this record's own wording.
- **Standard:** this project's own Proof rule ([CLAUDE.md](../../CLAUDE.md), "Proof"; the same text in [AGENTS.md](../../AGENTS.md)): "Behaviour a player sees has manual cases in `docs/manualTest_<name>.md`, run on a test server in a copy of a played world."
- **Disposition:** **Deviate**, for the case APP-05 of the [body test plan](../manualTest_companionBody.md) alone, and only when it is played on a server someone else hosts. Every other case keeps the rule, and so does APP-05 on a test server of this project's own.

## Context

APP-05 asks what a second player sees of the owner's companion, Ranger: their skin and name, what they hold and wear, how they move, and whether they stay when told to. It needs a second person with a game client of their own, on a server both can reach. While this project's test server listens on its own machine only, a second player on another machine cannot reach it. So the case is to be played on a throwaway server that someone else hosts.

## Why the rule does not fit here

The rule asks for a copy of a played world. Such a copy is the owner's own world, and it is handed to nobody. On a server someone else hosts there is therefore no copy to play on, and the case as the rule wants it could not be played there at all.

## Decision

APP-05 may be played on a new, empty world when someone else hosts the server, and a run played so counts as the case. The result's note says that it was a new world. It covers the two-player test the owner's answer was given for, played once to a result. Playing the case on a new world again after that is a new decision.

## What the case still shows, and what it does not

What APP-05 judges is how Ranger looks to another player's client. It does not judge how Ranger copes with a lived-in world: buildings, doors, farms, animals and mobs already there. The cases that judge that are played on a copy of a played world, as before.

## The risk accepted

Something in a lived-in world could change what a second player sees, such as many other things to draw nearby, or a server that is busier. A run on a new world would not show it. The run must not be read as proof for a played world.

## Revisit when

A second player can reach a test server that runs on a copy of a played world. Then APP-05 is played there, and this exception ends.

## Consequences

- APP-05's set-up names both worlds, and its note points here.
- No other case may use this record. Another case that cannot be played on a copy of a played world is a new decision.
