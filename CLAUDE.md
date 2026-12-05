# Hallonia: instructions for every session and sub-agent

Hallonia runs as a Scrum team whose Developers are AI sessions. Read [docs/playbook/README.md](docs/playbook/README.md) before starting work, and find your role there.

- **Orchestrator:** read [the automation Kaizen](docs/playbook/automation-kaizen.md) before every dispatch, and the open actions in the newest file in [docs/retrospectives/](docs/retrospectives/) at Sprint Planning. Dispatch through a role card in `.claude/agents/`, without a call-time model unless the routing table says so.
- **Worker:** your role card is in `.claude/agents/`; your brief names it. Done means [the definition of done](docs/playbook/definition-of-done.md).
- **Review session:** appends to the dated retrospective file and keeps the playbook, the role cards and this file. Insights for the owner go to the [human-in-the-loop protocol](docs/playbook/human-in-the-loop-protocol.md).
- **Talking with the owner:** decisions that are the owner's are listed in that protocol, section 1. Ask only those; decide and record the rest.

## Rules for everyone

- The repository is public. No personal data, local user paths, private world or people's names, transcripts or secrets in any commit, issue or pull request. Scan before every push.
- Every session that writes works in its own git worktree and branch. The main checkout is not a workspace.
- Every Paper and NeoForge difference is tagged `@platform.*` beside the code, in the same commit.
- A build that anyone tests is committed and pushed first.
- Game source code is read locally and never committed.
- Status labels: Confirmed, Proposed, Verified, Tested, Open, Hypothesis. Owner decisions are quoted in their words with a date.
- Design and code follow the owner's standards (`standards/` in `Tal-Kiraifayi/Claude`): comply or explain, clean code foundation, decision records in `docs/decisions/`.
