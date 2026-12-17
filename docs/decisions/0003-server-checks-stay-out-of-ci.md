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

## Amended 2026-12-08: the rule is to be enforced, not only stated

- **Decided by the owner, 2026-12-08:** "a", to the row "Enforce ADR 3's gate in the redeploy script. It refuses unless `main`'s head, or a commit differing only in documents, has a recorded AS EXPECTED full run (the verified-versions record from #95), and reports the refusal in one line. It replaces 'redeploy after every merge' when there's no record."
- **Why:** the rule under "Consequences" above ("no build is deployed for testing unless that command said AS EXPECTED on its commit") was a sentence. Nothing refused a deploy when the run had been skipped, and the risk this record names ("the command is skipped") was visible only to someone who read the run log.
- **Enforced since** the change that adds `spikes/body-paper/redeploy.sh` and `spikes/deploy_gate.py`, with their test `spikes/test_deploy_gate.py` in CI: the script installs a build into a test server only when the rule answers "deploy", that is, when a full run of the Paper spike's headless checks was recorded AS EXPECTED on that commit or on one that differs from it only in documents, or the declaration names such a run; every other case is refused in one line and nothing is built. The test holds each row of the rule. What the rule counts as a document, and what it reads, is set out in the Paper spike's README ("Deploying a build for testing"). The record the judge keeps of each run turns a forgotten run into a refusal; it is a file in the clone, so it is no proof against a line written there by hand. Whether a run recorded on this machine counts, or only the committed declaration, is not yet decided; the rule holds that choice in one place.
- **What exists today:** [`verified-versions.json`](../../verified-versions.json), the record the owner's row names, declares one commit of the Paper spike whose five full runs were as expected, and `spikes/verified_versions.py` checks that declaration in CI. It is a declaration that changes with a merged change, not a record of each commit's runs.
- **As built (design detail, not the owner's words):** the script does the redeploy's install step and refuses, in one line, when the rule is not met; the runs that count are full runs of the Paper spike's headless checks, recorded by the judge, from the build's own stamp, in a file of the clone's git folder that is never committed, beside the committed declaration; a merge into `main` with no such record is followed by a run of the checks on `main`'s head before any redeploy; a document is a file under `docs/`, a file ending `.md` that is not under `ai/` or under a folder named `src`, or the declaration at the repository's root.
- **Added 2026-12-10, the owner's answer:** the issue forms, the files under `.github/ISSUE_TEMPLATE/`, count like documents, because nothing in the build or the checks reads them. Asked whether that one folder may be treated so, the owner, 2026-12-10: "Yes, that folder only (Recommended)". Every other file under `.github/`, a workflow file among them, and every file the rule does not name still needs the checks' run.
