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

## Amendment (proposed) 2026-12-25: a hand-started GitHub run of the server checks may count as the headless run

- **Status:** Proposed, awaiting the owner. Nothing below is decided; the text above stands as written until the owner accepts one option.
- **Standard:** continuous integration; DORA. **Disposition if accepted:** Adapt (the checks stay on the workstation as the reference; a second place may run them on request).

### Context

The server checks need a machine that can run a Minecraft server, and the workstation is not always free. The "Why the server checks are not in CI" fit failure was a machine accepting the EULA on every push of a public repository, unattended. A trial asked whether a run started by hand, by the owner's account only, removes that failure and still gives a result worth counting. The trial workflow is [`.github/workflows/server-checks.yml`](../../.github/workflows/server-checks.yml): `workflow_dispatch` only, so no push, pull request or schedule starts it, and a fork accepts nothing.

### Evidence (Tested, six runs, GitHub-hosted runners, trial branch `trial/github-server-checks`, final workflow commit `d28c1915`)

- **Paper on a fresh world stalls on the runner:** garbage collection while the world generates under the 2 GB heap, up to 100 Full GCs; the server's watchdog fires and the checks fail. Why the runner differs from the workstation is **unexplained**.
- **The workflow therefore runs Paper in two passes on a cache miss:** an uncounted first pass that only makes the world; a gate that fails unless a real overworld exists (a non-empty terrain region file and `level.dat`); then the counted pass. The world is saved to the Actions cache only after a successful counted pass. On a hit there is no first pass.
- **Results:** four clean Paper counted passes (three on a world made earlier in the same job, one on a world restored from the cache), each "346 checks: 342 passed, 4 failed; 4 known gaps, 0 accepted either way", no watchdog, 0 or 1 Full GC. Four clean NeoForge results, each "81 checks: 79 passed, 2 failed; 2 known gaps, 0 accepted either way". One NeoForge job failed once on HTTP 429 from Maven Central during the dependency download and passed on a rerun; the workflow now retries that download step up to 3 times (the checks are never retried).
- **Examples:** run 51874669442 and run 51875754909.
- **Times:** Paper about 7 minutes on a cache miss, about 3 on a hit; NeoForge about 3.
- **Review:** an independent reviewer read the workflow; its two medium findings (the gate, the cache key) were fixed before run 5.

### Proposed decision (one option recommended)

**Recommended.** A GitHub run of this workflow on a pull request's head commit counts as "the headless checks ran" for a change whose proof is exactly the standing headless checks. It does **not** replace a played session, a real redeploy on the workstation, anything that needs a client, or checks the workflow does not run. The run's id and its judge lines are quoted on the pull request. The workstation run stays the reference and is repeated before a release.

**Alternative A.** GitHub runs are advisory only: the workstation run stays required for every merge.

**Alternative B.** Keep this record as it is and delete the workflow.

### Consequences (of the recommended option)

- A change whose proof is the standing checks can be merged without waiting for the workstation.
- **Not proven, so a risk, each with what would detect it:**

| Not proven | What would detect it |
|---|---|
| A restore after the cache has aged or been evicted (the job then falls back to two passes) | The gate's "world source" line says `pass 1`; the run is slower, not wrong |
| A changed settings file gives a clean miss in practice (the key covers the jar hash and the whole `server.properties` and `spigot.yml`) | The same line; a wrong hit would show as a changed result against the workstation |
| A failed counted pass does not save the world (by the step's condition, not yet seen) | The next run's "world source: cache" after a failed run, with the failed run's id |
| Drift of the restored world over repeated hits (never re-saved; it grew from 265 MB to 269 MB within one run) | The gate's size line, compared run to run |
| The stall returns | A watchdog failure in the run. A stall shows as a failure, never as a false pass; the judge's "AS EXPECTED" line is the only pass |

- **Cost:** a run uses GitHub's free minutes per GitHub's public-repository terms, and only when someone starts it. The EULA is accepted only for runs started by the repository owner's account in this repository.
- **Cache scope (Hypothesis):** a cache made on one branch may not be readable from another, so a first run on a new branch is likely to take two passes.
- **Revisit when:** a Paper or game version roll (the cache key changes with the jar), or any run whose counted pass fails for a reason the workstation does not reproduce.
