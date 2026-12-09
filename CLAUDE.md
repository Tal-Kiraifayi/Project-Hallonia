# Hallonia: instructions for contributors and their AI sessions

Hallonia is AI-directed companion bots for Minecraft: Java Edition, as a Paper plugin and a NeoForge mod on one shared Java core. Start with the [README](README.md), the [requirements](docs/hallonia-refined-requirements.md) and the [V1 proposal](docs/v1-companion-proposal.md).

## Rules

- **This repository is public.** No personal data, local user paths, private world or people's names, session transcripts or secrets in any commit, issue or pull request. Check before every push.
- **Product only.** Code, product documents, test plans and product decisions belong here. How a team organises its own work belongs in that team's own space.
- **One writer, one worktree.** Every session or person that changes files works in its own git worktree and branch. The main checkout is not a workspace.
- **Platform differences are tagged.** Every Paper and NeoForge difference is marked `@platform.*` beside the code, in the same commit. `spikes/platform_notes.py` collects them and fails on a malformed or one-sided tag.
- **A build someone tests is pushed first.** Commit and push before asking anyone to test it.
- **Game source is read locally, never committed.**
- **Status labels:** decisions are Proposed, Confirmed, Superseded or Rejected; evidence is Hypothesis, Tested or Verified. A decision by the owner is quoted in their words with its date.
- **Verified versions.** `verified-versions.json` declares the newest Minecraft version each platform is verified on. It changes only with the checks, a played case and the owner's go. A newer stable version gets a `dev/mc-<version>` branch.
- **The lab.** The played world is kept on the current Minecraft version and on the one before; the lab rolls only on the owner's OK. `main` targets the current one.
- **A build is deployed for testing only when the checks said AS EXPECTED on its commit** (decision record 3).
- **Secret scanning.** Before the first write in a session, read the repository's secret scanning and push protection settings. With either off, stop and report. Never bypass a push-protection block.
- **Files an agent never reads, prints or copies,** whatever tool it has: environment files, private keys, key stores, a game server's properties file, credential stores. (For a runtime without this repository's hooks, this line is the rule.)
- **A ruling applies to the situation it was given in.** Using it for another feature, phase or moment is a new decision for the owner.
- **Who builds.** Claude Code sessions build this project; Codex reviews. How the team organises itself lives in its own space.
- **One rule set, two files.** `CLAUDE.md` and `AGENTS.md` (the file Codex and other agents read) hold the same text. Change both in the same commit; CI fails if they differ.
- **Decisions** that depart from a standard are recorded in [docs/decisions/](docs/decisions/), following the [standards alignment](docs/standards-alignment.md): comply or explain.

## Proof

- Logic with no game class lives in `core` and has unit tests.
- Game behaviour has headless checks. A check whose outcome can vary passes five full runs out of five.
- Known failures are listed in each spike's `expected-results.tsv`; an unexpected pass fails too.
- Behaviour a player sees has manual cases in `docs/manualTest_<name>.md`, run on a test server in a copy of a played world.
