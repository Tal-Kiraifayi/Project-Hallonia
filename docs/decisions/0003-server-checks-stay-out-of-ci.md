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

## Amended 2026-12-08: the rule is enforced, not only stated

- **Decided by the owner, 2026-12-08:** "a", to the row "Enforce ADR 3's gate in the redeploy script. It refuses unless `main`'s head, or a commit differing only in documents, has a recorded AS EXPECTED full run (the verified-versions record from #95), and reports the refusal in one line. It replaces 'redeploy after every merge' when there's no record."
- **Why:** the rule under "Consequences" above ("no build is deployed for testing unless that command said AS EXPECTED on its commit") was a sentence. Nothing refused a deploy when the run had been skipped, and the risk this record names ("the command is skipped") was visible only to someone who read the run log.
- **What changes:** the test server is redeployed by one script, and the script refuses unless a full run of the Paper spike's headless checks that ended "AS EXPECTED" is recorded for the commit it is asked to deploy, or for a commit from which that one differs only in documents. A refusal is one line that names the commit and what is missing. A merge into `main` is no longer followed by a redeploy when there is no such record: the checks are run on `main`'s head and recorded first.
- **Status of the enforcement:** Open until the script and its test are on `main`. Until then the same check is made by hand before every redeploy, and the report of the redeploy names the commit whose run was relied on.
- **Proposed, design detail, not the owner's words:** "documents" are files under `docs/` and files ending `.md`; where a run is recorded and in what form is settled with the script.
