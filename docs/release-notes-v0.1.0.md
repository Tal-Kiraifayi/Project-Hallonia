# Hallonia v0.1.0, prerelease for Paper (draft)

This is a prerelease: make a backup of the world first. Paper 26.3 only, Java 25. How to install:
[install page](https://github.com/Tal-Kiraifayi/Project-Hallonia/blob/main/docs/install.md).

## What it is

Each player who joins gets one companion. It follows, fights, eats, sleeps, crafts, smelts and gathers. Players order it with `/companion`. An AI app on the same computer can order it too, once you switch the AI
port on. The plugin sets no difficulty and makes nobody an operator.

Two files to download: `hallonia.jar` and `hallonia.jar.sha256`. GitHub also holds a build attestation for the jar; the install page says how to check it.

## Not yet proven

- No person has played it. None of the 12 [manual cases](https://github.com/Tal-Kiraifayi/Project-Hallonia/blob/main/docs/manualTest_normalStart.md) has run in a copy of a played world, as the plan asks.
- An AI agent went through them once in a new world on 2026-12-30, on the owner's word, with an earlier jar (0.0.1): 10 went as expected, one was inconclusive, one was not run.
- Protected land never ran beside a real protection plugin. Doors, spawn protection and game mode are not asked ([HAL-DEF-32](https://github.com/Tal-Kiraifayi/Project-Hallonia/blob/main/docs/known-issues.md)).
- Not seen in that play: a pack kept over a plain log-out (a server stop did keep it), and an attached AI app. The full movement test for hunger was inconclusive.
- Not tried: other Paper builds than 273.

## Not in this release

NeoForge, groups of companions, and the link code: a player would run a command in the game, get a short code,
and enter it in their AI app to tie it to their account. Today the AI app is set up by hand, on the server's own machine.

Known limits: [known-issues.md](https://github.com/Tal-Kiraifayi/Project-Hallonia/blob/main/docs/known-issues.md).
