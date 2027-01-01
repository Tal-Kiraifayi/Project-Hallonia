# 1. A core module now; plain types in the ports when a second adapter exists

- **Status:** accepted, 2026-12-04
- **Standard:** Clean Architecture dependency rule; Ports and Adapters (Cockburn)
- **Disposition:** Adopt for the core module. Adapt, staged, for the port types (a dispensation with a revisit trigger).

## Context

A review of the Paper spike found that the "shared core" existed by comment only. Every class sat in one package and one source tree, 16% of production lines had no platform import, and nothing stopped a rule class from importing a game class. The interfaces meant as ports (`Owner`, `Worker`, `Errand`) carry Paper types: `Owner.location()` returns a Bukkit `Location`, `Worker` holds a `Mannequin`.

Measured on 2026-12-04: of the 18 files with no platform import, 16 compile with nothing on the classpath. `Errand` and `Report` do not, because they name `Worker`.

## Decision

1. **Core module, enforced by the build.** The 16 classes moved to a Gradle project of their own, `spikes/body-paper/core`, package `dev.hallonia.spike.core`. It is compiled with no dependency at all, so a game class in it fails the build. Its tests are plain unit tests.
   Where it is now: since story S0.4.4 the core's folder is `core/` at the repository's top level, a build of its own that both platform builds include ([the shared core story](../shared-core-story.md), sections 3 and 7).
2. **Three layers, each compiled against the ones before it:** core, then the Paper adapter and demo (`src/main`, against `paper-api` only), then the check harness and the plugin entry point (`src/headless`). Production code cannot reach the checks.
3. **The port types stay Paper types for now.** `Owner`, `Worker` and `Errand` stay in the adapter layer and keep `Location`, `Mob` and `Mannequin`.

## Why the port types are not changed now

- **Fit failure:** a port in plain types needs plain stand-ins for position, body, steering, pack, blocks and items. Today one adapter exists for the V2 behaviours (Paper). Every such type would be designed from one example, and every use in the adapter would convert to and from it for no gain.
- **Rule of three:** the foundation asks for an abstraction when the variation is seen (G3, encapsulate what varies), not guessed. The second example is the NeoForge adapter for the V2 behaviours.
- **What replaces it meanwhile:** the build boundary. Anything that can be a pure rule goes into core; the adapter keeps what touches the game.

## Consequences

- A rule that is moved into core is proven without a server, in milliseconds.
- `Errand`, `Report`, `Owner` and `Worker` cannot move into core until they stop naming Paper types. The errands' decision logic stays tested only in a live server.
- **Risk:** the adapter layer keeps growing rules that could have been core. Watched by the share of production lines in core: 976 of 6,949 (14%) on 2026-12-05.
- **Revisit when:** the first V2 behaviour is built on NeoForge. That work starts by lifting the port it needs into core with plain types, shaped by both adapters.
