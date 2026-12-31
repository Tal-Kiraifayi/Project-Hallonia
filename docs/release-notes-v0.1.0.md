# Hallonia v0.1.0, prerelease for Paper (draft)

This is a prerelease: make a backup of the world first. Paper 26.3 only, Java 25. How to install:
[install page](https://github.com/Tal-Kiraifayi/Project-Hallonia/blob/main/docs/install.md).

## What it is

Each player who joins gets one companion. It follows, fights, eats, sleeps, crafts, smelts and gathers. Players order it with `/companion`. An AI app on the same computer can order it too, once you switch the AI
port on. The plugin sets no difficulty and makes nobody an operator.

Two files to download: `hallonia.jar` and `hallonia.jar.sha256`. GitHub also holds a build attestation for the jar; the install page says how to check it.

## Not yet proven

- No person has played it. An AI agent went through the 12 [manual cases](https://github.com/Tal-Kiraifayi/Project-Hallonia/blob/main/docs/manualTest_normalStart.md) in a copy of a played world on 2026-12-30, on the owner's word, with a 0.1.0 jar: 11 went as expected and one was inconclusive (the full movement test for hunger). An earlier run in a new world, with a 0.0.1 jar, does not count.
- Protected land ran beside one real protection plugin, GriefPrevention, in one play by an AI agent: 12 of 23 cases passed (one of them, PP-09, only on its second try), one was inconclusive, 10 were not run (the beds among them). A companion opens wooden doors and fence gates on its way to its owner and closes them again, if its owner may open them; iron and copper doors and trapdoors stay shut. That has not been played. The server's spawn protection and the owner's game mode hold for a companion as for its owner; that part has not been played ([HAL-DEF-32](https://github.com/Tal-Kiraifayi/Project-Hallonia/blob/main/docs/known-issues.md)).
- Not seen in that play: a pack kept over a plain log-out (a server stop did keep it). The full movement test for hunger was inconclusive.
- Not tried: other Paper builds than 273.

## Not in this release

NeoForge, groups of companions, and the link code: a player would run a command in the game, get a short code,
and enter it in their AI app to tie it to their account. Today the AI app is set up by hand, on the server's own machine.

Known limits: [known-issues.md](https://github.com/Tal-Kiraifayi/Project-Hallonia/blob/main/docs/known-issues.md).
