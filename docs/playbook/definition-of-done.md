# Definition of done

The Scrum commitment for the Increment. A backlog item is done when every line that applies to it holds. A line that does not apply is skipped with a word of why in the pull request, not silently.

Status: **Proposed**, 2026-12-05. Built from what the project already practises (Fact) plus the lessons of the first review ([retrospective 2026-12-05](../retrospectives/2026-12-05.md)).

```mermaid
flowchart LR
    E["Every item:<br/>merged, CI green,<br/>evidence typed,<br/>nothing private"] --> C["Code:<br/>principles, core tests,<br/>checks 5 of 5,<br/>platform tags"]
    C --> P["Player:<br/>pushed first, manual cases<br/>in a lived-in world,<br/>owner accepts"]
    P --> D["Docs:<br/>links, statuses,<br/>playbook changes<br/>by their own PR"]
    D --> DONE(("Done"))
```

Skip a gate that does not apply to the item, and say why in the pull request.

## Every item

- [ ] Merged to `main` through a pull request, with CI green.
- [ ] The pull request says, for each claim, its evidence type: server check, unit test, client seen, or the owner's word.
- [ ] No personal data, local paths, game files or secrets in the change (the repository is public).
- [ ] Decisions made in the item are recorded: an owner decision in their words with its date; a deviation from a standard as a decision record in `docs/decisions/`.
- [ ] The dispatch log row is written (Kaizen section 5).

## Code

- [ ] Clean code foundation applied; the review cites principle IDs ([standards](https://github.com/Tal-Kiraifayi/Claude/blob/main/standards/clean-code-foundation.md)).
- [ ] Logic with no game class lives in `core` and has unit tests.
- [ ] Game behaviour has headless checks. A check whose outcome can vary (drops, mob moves, timing) passed in 5 full runs out of 5.
- [ ] Known failures are listed in `expected-results.tsv`, and an unexpected pass fails too.
- [ ] Every Paper and NeoForge difference is tagged `@platform.*` beside the code, in the same commit.
- [ ] Which platforms it works on is stated. Paper only is allowed until the owner decides how NeoForge catches up, and is then a listed gap.

## Behaviour a player sees

- [ ] The build that is tested was pushed first, and the test server was redeployed from `main`.
- [ ] Its manual test cases exist in `docs/manualTest_<name>.md` and were run on the test server, in a copy of a played world, following the player heuristics: set-ups say what was found, made by playing, or conjured by command.
- [ ] Partial and failed cases are open issues in the plan, or Bugs on the board.
- [ ] The owner accepted it at Sprint Review.

## Documents and playbook

- [ ] Links resolve and statuses (Confirmed, Proposed, Verified, Open) are current.
- [ ] A change to a role card, the routing table or this file is its own pull request, with the retrospective entry that asked for it.
