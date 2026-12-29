# The normal start of the Paper plugin

Status: **Proposed**, 2026-12-29. First piece of a Paper prerelease; NeoForge is not touched.

**Problem.** The plugin does nothing without `-Dhallonia.spike.mode=demo`, the demo changes the server to suit a
tester, and the one JAR also holds the checks, whose mode builds arenas in the first world and stops the server.

**Decision.** `CompanionPlugin` (`src/main`) starts the same companions in one of two modes (`StartMode`, core). The
checks' `SpikePlugin` (`src/headless`) extends it and adds the mode `checks`. With no flag: the normal start, which
sets no difficulty and gives no rights; at its start it only cleans up after Hallonia itself (the table). With
`demo`: the demo, as before. `checks` in the owner's JAR, or any other value (`off`, a slip): nothing starts, one line.

**JARs, both from `./gradlew check`.** `hallonia.jar` (main, core) is the owner's; `installPlugin` and
`redeploy.sh` use it, so testers play what an owner installs. `hallonia-checks.jar` (all three layers) is
for `headlessRun`, `demo_start_check.py` and `stop_kill_check.py`; it is installed under the owner's file name, so no
folder holds two plugins of one name, and says at its start that it is the checks' build. The check totals stay.

| Side effect of the demo | Normal start |
|---|---|
| Every world peaceful; joining players made operators, with a warning about `server-ip` | Gone |
| Rights that a killed demo left are taken back | Kept: only ids in the demo's own file |
| `kit`, `fresh`, `mob` | Operators only, as before |
| `swing`, `pose`, `hunger <food>`, `hunger give` (free food): open to all | Operators only |
| A companion for each player who joins | Kept |
| That companion's iron kit and 8 bread | Gone: empty hands and pack, no bread (2026-12-29, relayed); `kit` stays |
| Hostile mobs hunt companions too | Kept: it is how they fight |
| `/summon` of a tagged body refused; saved tagged bodies and own bed marks cleaned up | Kept: Hallonia's own only |
| Jobs change blocks, by an event a protection plugin can cancel; the pack is in the player's file | Kept |
| The decision log, 30 days | Kept |
| The AI's port, 127.0.0.1:25580, with no token | Off until `ai-loop.enabled: true` (owner decision of 2026-12-29, relayed) |

**With monsters.** Food runs down; companions are hunted, fight, die and come back; a creeper hunting one can break
blocks near its owner. Limits that then matter: hoglins, breezes, creakings, piglins and wardens don't hunt a
companion; LIM-1 (effects are lost with a body); LIM-15 (a blast or arrow meant for someone else is not seen).

**Settings.** `config.yml` is read if it is there; without it, safe defaults: `ai-loop` (on or off, port, whose
companion, times, log days) and `companion` (two waits). In a normal start `ai-loop.enabled` is false when it is missing
or wrong, and the log says how to switch it on; the demo and the checks start with it true. The address (127.0.0.1) and
the folder (the plugin's own) are fixed. Only system properties: `hallonia.spike.mode`, and the checks' own; an owner
needs none.

| Element | Standard | Disposition, reason |
|---|---|---|
| Descriptor | [`plugin.yml`][yml] | Adopt. `paper-plugin.yml` is experimental |
| Settings | [`getConfig`, `saveDefaultConfig`][config] | Adapt: read only |
| Mode | JVM system property | Adapt: for the project's own servers |
| Operator commands | Bukkit permission nodes | Deviate for now: `isOp`, as the demo; nodes come next |

[yml]: https://docs.papermc.io/paper/dev/plugin-yml/
[config]: https://docs.papermc.io/paper/dev/plugin-configurations/

**Open points for the project's owner**

1. Settled by the owner on 2026-12-29 (relayed): off by default; one line in the settings file switches it on.
2. Settled by the owner on 2026-12-29 (relayed): nothing is free in a normal start.
3. The new texts, listed in [the manual cases](../manualTest_normalStart.md).
4. Settled by the owner on 2026-12-29 (relayed): everything shown says Hallonia: the plugin's name and so its folder,
   the JAR (`hallonia.jar`), the log prefix `HALLONIA|`, the saved keys. What an earlier test build saved is read
   still: the body's tag, the pack's filler marker and the bed marks under the old key, and the old data folder is
   moved to the new one at the start; the plugin does not run beside the earlier one. The system property `hallonia.spike.mode` is not renamed (open).
5. Next piece, not built: a commented default `config.yml`.
