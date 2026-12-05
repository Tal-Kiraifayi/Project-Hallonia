# 4. The team's working notes live here while Hallonia is built, and move to the standards repository at a release

- **Status:** accepted for the direction, 2026-12-05, by the owner. The release mechanism is Proposed.
- **Standard:** ITIL release management (what goes into a release); ITIL knowledge management and KCS Evolve Loop (reusable knowledge is published where others can find it)
- **Disposition:** Adopt

## Context

Hallonia now carries notes about how its AI team works, not about the product: the playbook, the role cards, the retrospective log and the project instructions file. They are specific to this project while it is built, but the lessons in them are meant for other projects too. The owner's standards live in the public repository `Tal-Kiraifayi/Claude` (project "Agentic Best Practice and Standards").

The owner, 2026-12-05: "These iterations of the files are going to be specific only to Project [Hallonia] and the work we're doing on this one … when we put any long-term releases out of [Hallonia], obviously these meta working notes would be removed from that public repository for that use, and then they would be consolidated or archived into that main project."

## Decision

| Files | Kind |
|---|---|
| `CLAUDE.md`, `.claude/agents/`, `docs/playbook/`, `docs/retrospectives/` | Working notes: how the team works |
| Everything else, including `docs/decisions/` about the product, the requirements, the proposal and the manual test plans | Product: stays with Hallonia |

```mermaid
flowchart LR
    subgraph H["Hallonia, while it is built"]
        WN["Working notes<br/>playbook, role cards,<br/>retrospectives, CLAUDE.md"]
    end
    subgraph S["Tal-Kiraifayi/Claude"]
        INS["insights/ and standards/<br/>lessons any project can use"]
        ARC["Archive of Hallonia's<br/>working notes"]
    end
    REL["Hallonia LTS release<br/>product only"]
    WN -- "each Sprint Retrospective:<br/>lessons that are not Hallonia-specific,<br/>by pull request there" --> INS
    WN -- "at each LTS release:<br/>a snapshot, archived" --> ARC
    WN -. "left out of the release" .-> REL
```

1. **While Hallonia is built,** the working notes live in this repository, next to the work they steer.
2. **At each Sprint Retrospective,** a lesson in the Kaizen that is Adopted and not specific to Hallonia is offered to the standards repository by pull request there, under its own rules (comply or explain, an ADR for a decision).
3. **At each LTS release,** the working notes are left out of what is released, and a snapshot is archived in the standards repository.

## Proposed, for the owner at the first LTS

How the notes are "removed" for a release: cut the release from a branch that drops the working-notes paths, while `main` keeps them as long as development continues. The alternative is to delete them from `main` at the release, which also takes them away from the team still working. Either way git history keeps every version.

## Consequences

- Every working-notes file must stay free of anything that cannot be published in the standards repository either: the same public-repository rules apply in both.
- A lesson is copied, not moved, until the release: Hallonia's copy keeps its project evidence; the standards copy is the general form.
- The archive path in the standards repository is chosen when the first snapshot is made.
