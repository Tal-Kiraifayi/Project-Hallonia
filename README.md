# Hallonia

AI-directed companion bots for Minecraft: Java Edition (Paper plugin and NeoForge mod on one shared Java core), driven from the owner's own AI app (Claude Code first, then Codex, then Copilot).

## Start here

- [Refined requirements (2026-12-02)](docs/hallonia-refined-requirements.md): the planning baseline. Every requirement is marked Confirmed, Proposed, Verified or Open. Section 12 lists open decisions; section 10 lists the proposed V1 epics.

## How the work is orchestrated

Hallonia is built by a Scrum team whose Developers are AI sessions, orchestrated by one session and reviewed by another.

- [Playbook](docs/playbook/README.md): roles, events, artifacts and the flow of a backlog item.
- [Human-in-the-loop protocol](docs/playbook/human-in-the-loop-protocol.md): how the agents think, where the owner steps in, and how to phrase requests.
- [Automation Kaizen](docs/playbook/automation-kaizen.md): which role card, model or script does each kind of work, the brief template, and the lessons register.
- [Definition of done](docs/playbook/definition-of-done.md).
- [Role cards](.claude/agents/): the individual contributors, as Claude Code sub-agent definitions.
- [Retrospectives](docs/retrospectives/): one dated file per review day, entries appended. The first holds the baseline review and the deliverable check against the V1 definition of done.

## Work tracking

Hierarchy: Version > Epic > Feature > User Story > Work item (Task, Test, Bug). Work is managed in the linked GitHub Project.

## Licence

[MIT](LICENSE). Hallonia is not an official Minecraft product and is not approved by or associated with Mojang or Microsoft.
