# 5. Copilot joins the epic bug bash from Epic 5; Epic 0's bug bash runs with Codex

- **Status:** accepted, 2026-12-06.
- **Date:** 2026-12-06. Proposed by Claude.
- **Owner's words, 2026-12-06:** "Yes to all", in answer to a list of recommended rulings in which this one read: "Copilot left out of the Epic 0 bug bash: leave it to Epic 5, recorded as a decision."
- **Standard:** requirement `Q-03` (Confirmed): "When every feature in an epic is accepted, the epic gets integration testing and a bug bash with Codex and Copilot before the next epic starts." Also `AI-02` (Confirmed): "Claude default, Codex fallback, both others in the bug bash".
- **Disposition:** Deviate, for Epic 0 and until Epic 5 is accepted.

## Context

Epic 0 proves the decision loop with Claude Code and with Codex ([Epic 0 design](../epic-0-proof-of-direction.md), F0.2 and F0.3). Codex is therefore already set up when Epic 0 ends, and it runs the bug bash.

Copilot is not. The requirements (section 7.3 and section 8) list its current capabilities and its billing model as not verified, and the plugin for the AI apps, Copilot included, is Epic 5.

## Decision

- Epic 0's bug bash (`Q-03`) runs with Codex only.
- Copilot is taken up in Epic 5, the epic that builds its connection. Proposed: it joins the bug bash at the close of the first epic that ends after Epic 5 is accepted.
- `Q-03` and `AI-02` stay as written. This record is the exception to them.

## Why `Q-03` does not fit Epic 0 as written

- **Fit failure:** running Copilot through the loop means building and vetting its connection first. That is Epic 5's work. Doing it inside Epic 0 would put a later epic's feature in front of the proof that decides whether that epic is built at all.
- Copilot's billing is unknown, so the cost of a bug bash with it cannot be stated yet.

## Consequences

- Epic 0 closes with one second opinion (Codex), not two.
- **Risk:** a defect only Copilot would have found goes unseen until Epic 5. Accepted: Epic 0's code is spike code, thrown away by intent.
- Epics 1 to 4 also close before Copilot is connected. Proposed, not yet ruled: their bug bashes run with Codex too. The owner's ruling covers Epic 0.
- **Revisit when:** Epic 5 is accepted, or the epic order changes so that the AI app plugin comes earlier. Then this record is closed and `Q-03` applies in full.
