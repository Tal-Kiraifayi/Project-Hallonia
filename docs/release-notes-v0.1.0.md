# Hallonia v0.1.0, prerelease for Paper (draft)

The version number is a proposal. This is a prerelease: make a backup of the world first. Paper 26.3 only, Java 25.
Install and remove it with [the install page](install.md).

## What it is

Each player who joins gets one companion. It follows, holds, fights, eats, sleeps, crafts, smelts, and gathers
wood and crops. Players order it with `/companion`. An AI app on the same computer can order it too, once you
switch the AI port on. Nothing else is switched on for you: the plugin sets no difficulty and makes nobody an operator.

## Files

`hallonia.jar` and `hallonia.jar.sha256`, with a build attestation.

## Not yet proven

- No person has played the normal start: 0 of 12 manual cases run.
- Protected land was never run beside a real protection plugin: 0 of 17 manual cases run. Beds, doors, spawn
  protection and game mode are not asked ([HAL-DEF-32](known-issues.md)).
- Hunger and eating: 0 of 42 manual cases run.
- Saving a pack over a log-out and a stop was not seen by a person ([HAL-DEF-21](known-issues.md)).
- The normal start's own start check has not been run.
- Not tried: other Paper builds than 273, many players.
- Missing: NeoForge, groups of companions, linking an AI app.

## Known limits

See [known-issues.md](known-issues.md), for example LIM-5 (jobs are not kept over a log-out) and LIM-19 (a killed
server can lose or double an item).
