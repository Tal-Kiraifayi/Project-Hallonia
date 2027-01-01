# Hallonia

**NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.** Contact: this repository's [issues page](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues).

AI-directed companion bots for Minecraft: Java Edition, driven from the owner's own AI app (Claude Code first, then Codex, then Copilot).

The plan is a Paper plugin and a NeoForge mod on one shared Java core. Today there are two spikes: Paper (companion body, V2 behaviours and a demo) and NeoForge (body checks, and a play start where a player who joins gets one companion).

## Start here

- [Refined requirements (2026-12-02)](docs/hallonia-refined-requirements.md): the planning baseline. Every requirement is marked Confirmed, Proposed, Verified or Open. Section 12 lists open decisions; section 10 lists the proposed V1 epics. Owner decisions of 2026-12-03 are recorded in the V1 proposal until the requirements are updated.

## What exists today

Built in the [Paper spike](spikes/body-paper/README.md) and Tested headless. None of it is a release. For a server owner's view of the Paper plugin, with what is not proven: [install page](docs/install.md).

| Behaviour | Where it is described |
|---|---|
| Body and skins | [Demo code](spikes/body-paper/README.md#demo-code) |
| Follow | [Demo code](spikes/body-paper/README.md#demo-code) |
| Hold | [Pose and fighting rules](spikes/body-paper/README.md#pose-and-fighting-rules) |
| Fight back and shield | [Shield and eating rules](spikes/body-paper/README.md#shield-and-eating-rules) |
| Eat and hunger | [Hunger](spikes/body-paper/README.md#hunger) |
| Sleep | [Sleep and return rules](spikes/body-paper/README.md#sleep-and-return-rules) |
| Safe return (respawn) | [Sleep and return rules](spikes/body-paper/README.md#sleep-and-return-rules) |
| Craft and smelt | [Crafting and smelting](spikes/body-paper/README.md#crafting-and-smelting) |
| Gather wood and crops | [Gathering](spikes/body-paper/README.md#gathering) |
| Request screen | [Crafting and smelting rules](spikes/body-paper/README.md#crafting-and-smelting-rules) |
| Normal start | [Two jars and the normal start](spikes/body-paper/README.md#two-jars-and-the-normal-start) |
| Demo mode | [Visual demo](spikes/body-paper/README.md#visual-demo) |
| Build stamp | [Visual demo](spikes/body-paper/README.md#visual-demo) |

`/companion` has these subcommands: follow, hold, come, swing, pose, skin, kit, pack, trade, mob, backlog, resume, drop, fresh, ask, hunger, craft, smelt and gather. `kit`, `mob` and `fresh` are for operators only, and in the normal start `swing`, `pose` and setting `hunger` too. What each does: [command table](spikes/body-paper/README.md#commands).

## Build and check

From `spikes/body-paper`, run `./gradlew check headlessChecks`. Steps and prerequisites: [How to run](spikes/body-paper/README.md#how-to-run).

CI (`.github/workflows/checks.yml`) runs the build, the unit tests and the script tests. It does not run the server checks: [decision 3](docs/decisions/0003-server-checks-stay-out-of-ci.md). CI also scans the full history for secrets on every pull request and every push to `main`, with the rules in [`.gitleaks.toml`](.gitleaks.toml).

**On GitHub (proposed, awaiting the owner; [decision 3, amendment](docs/decisions/0003-server-checks-stay-out-of-ci.md)).** The workflow `.github/workflows/server-checks.yml` runs both spikes' headless checks on GitHub's machines. It starts only by hand, on a branch, from the Actions tab or `gh workflow run server-checks.yml --ref <branch>`. Its execution is owner-only: a first job fails the run for anyone else. A run counts only if the guard job and both platform jobs ran and passed (none skipped), on the pull request's exact head commit; read each platform job's judge lines (in the trial, Paper "346 checks: 342 passed, 4 failed; 4 known gaps, 0 accepted either way" and NeoForge "81 checks: 79 passed, 2 failed; 2 known gaps, 0 accepted either way") and quote both on the pull request with the run's id. Both come from the same run, each with its run attempt (each platform job prints its run id and attempt in its log and summary). A re-run by anyone but the owner fails in the platform job itself. A watchdog or a failed gate is a failed run, never a pass. Until accepted, the workstation run is the only one that counts.

A pre-commit hook scans your staged changes for secrets before each commit. Turn it on for your clone with `git config core.hooksPath .githooks`. It needs [gitleaks installed](https://github.com/gitleaks/gitleaks#installing); without it, the hook refuses every commit. The CI check is the control and the hook is the early warning: the hook can be skipped, and the CI check cannot.

## Verified versions

`main` builds against the versions declared in [`verified-versions.json`](verified-versions.json), at the repository's root, which also records what each platform's status rests on.

| What | Version | Status |
|---|---|---|
| Minecraft: Java Edition | 26.3 | the version both platforms build against |
| Paper | 26.3, build 273, stable | verified |
| NeoForge | 26.3.0.119 | built, not verified |

A version is declared verified for `main` only when the full checks read "AS EXPECTED" on it in five runs of five, a played case passed on it, and the owner has given the go. The go is the owner's go for the merge of the change that sets or changes the declaration.

- **Paper, verified:** the full runs and the played cases it rests on are named in the file.
- **NeoForge, built, not verified:** CI builds it and its headless checks have been run since its code last changed, but it has neither the runs nor the played case that "verified" asks for; the file names the run it has.

CI runs `spikes/verified_versions.py`, which fails when the build files, the Paper server JAR's file name as the build file and the Paper spike's README give it, or this table differ from the declaration.

## Documents

- [CLAUDE.md](CLAUDE.md): working rules for the repository
- [Security](SECURITY.md): no secrets here, what to do if one leaks, and the controls in place
- [Architecture and class diagrams](docs/architecture.md)
- [Refined requirements](docs/hallonia-refined-requirements.md)
- [V1 companion proposal](docs/v1-companion-proposal.md)
- [The body on NeoForge: design (Proposed)](docs/neoforge-body-design.md)
- [Standards alignment](docs/standards-alignment.md)
- [AI decision design (Proposed)](docs/ai-decision-design.md): which tier makes each bot decision (game code, curated tables, a cheaper model, a planner model), and how the tables are curated
- [Spike E-06: decision events (Accepted)](docs/spike-e06-decision-events.md): which in-game events go to game code, a decision table, or the AI, and the first tier 1 table
- [Decision records](docs/decisions/)
- Manual test plans: [body](docs/manualTest_companionBody.md), [body, run 3](docs/manualTest_companionBody_run3.md), [hunger](docs/manualTest_companionHunger.md), [protected places](docs/manualTest_protectedPlaces.md), [crafting](docs/manualTest_companionCrafting.md), [gathering](docs/manualTest_companionGathering.md), [V2 run 1](docs/manualTest_companionV2_run1.md), [normal start](docs/manualTest_normalStart.md)

## Work tracking

Hierarchy: Version > Epic > Feature > User Story > Work item (Task, Test, Bug). Work is managed in the linked GitHub Project.

## Licence

[MIT](LICENSE). The notice that Hallonia is not an official Minecraft product is at the top of this file.
