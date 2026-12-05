# 2. The check harness stays copied in the two spikes

- **Status:** accepted, 2026-12-04
- **Standard:** no duplication (Beck's four rules of simple design; "don't repeat yourself")
- **Disposition:** Deviate

## Context

The Paper spike and the NeoForge spike each have their own `Check`, `SpikeRun` and `Arena`: about 240 lines that are the same in idea. `Check.java` is identical in both. A review listed this as duplication.

## Decision

Leave the two copies. Share only what is the same without any game type: the verdict on a run. That is one script, `spikes/check_results.py`, which both spikes call from their `headlessChecks` task, and one file format, `expected-results.tsv`.

## Why the standard does not fit here

- **Fit failure:** the two spikes are separate Gradle builds with different toolchains (ModDevGradle and the plain Java plugin), against two different sets of game types (Mojang's own names on NeoForge, the Bukkit API on Paper). `SpikeRun` and `Arena` are written against each platform's own world and scheduler types. A shared module would need a third build, a generic `Check<Arena>` and an adapter on each side, to save about 240 lines of throwaway code.
- **Both are spikes.** They answer "can it be done on this platform" and are not the product. The product gets one harness, written once against the ports.

## Consequences

- A change to how a check is run has to be made twice. It has been made twice once so far (the results file).
- **Risk:** the two harnesses drift, and a result on one platform stops being comparable with the other. Kept in check by the shared verdict script and by check ids that are the same on both platforms where the claim is the same.
- **Revisit when:** a third copy is about to be written, or the product's own test harness is started. Either one ends this deviation.
