# 3. CI builds and runs the unit tests; the server checks run on a workstation

- **Status:** accepted, 2026-12-04. Proposed by Claude, for the owner to confirm or change.
- **Standard:** continuous integration (every change built and tested by a machine); DORA
- **Disposition:** Adapt

## Context

The repository had no CI, and a headless run of the checks ended with exit status 0 whatever its results. Two kinds of test exist:

| Kind | Needs | Time |
|---|---|---|
| Unit tests of the core, tests of the Python scripts, a compile of all three layers against the Paper API | Java and Python | Seconds |
| The headless checks: 119 on Paper, 35 on NeoForge | A real Minecraft server | About 30 seconds on Paper |

## Decision

- **In CI (GitHub Actions, on every pull request and every push to `main`):** build the Paper spike's three layers, run the core's unit tests, run the Python tests, and run `platform_notes.py`, which fails on a malformed or one-sided platform tag.
- **On a workstation, one command:** `gradlew headlessChecks` in each spike. It runs every check in a real server and fails unless the results match that spike's `expected-results.tsv`.

## Why the server checks are not in CI

- **Fit failure:** a server run means downloading Mojang's server and accepting the Minecraft EULA on a machine the owner does not sit at, on every push of a public repository. That is the owner's decision to make, not a build script's.
- The NeoForge build also decompiles the game on first use, which takes minutes and a lot of memory.

## Consequences

- A change that breaks a rule in the core, a script, or the build is caught by CI.
- A change that breaks behaviour in the server is caught only if someone runs `gradlew headlessChecks`. The rule that goes with this: no build is deployed for testing unless that command said "AS EXPECTED" on its commit.
- **Risk:** the command is skipped. Visible, because the README's run log names the commit of some runs.
- **Revisit when:** the owner decides whether a CI machine may accept the EULA. If yes, the Paper checks move into CI with one more job.
