# 13. V1 comes out for Paper first; NeoForge is the next release

- **Status:** Confirmed: the owner, on buttons, 2026-12-29. Asked: "May Hallonia's V1 come out for Paper first, with
  NeoForge following later? Today your requirements say both must come together." Answer: "Paper first
  (Recommended)". Shown with it: NeoForge stays planned as the next release; its players wait longer, and some
  shared code may need changing again when it catches up.
  The owner also answered "Yes, prepare it (Recommended)" to "Should Hallonia get an early test version for Paper
  servers first, around January 5 to 15?". Shown with it: one companion per player, optionally played by Claude on
  the same PC; the page says plainly what is missing (NeoForge, groups of companions, linking an AI app); most test
  cases are played by an agent, the owner plays one short sitting to judge how smoothly it moves; nothing is
  published without another yes.
- **Standard:** release scope as the requirements state it: G-02, Q-01 and the roadmap in section 9.
- **Disposition:** Adapt: the requirements stay, their release gate changes from both platforms to Paper.

## Context

The requirements said a feature is done only when it works on Paper and NeoForge (Q-01), and the roadmap put V1 on
both. The Paper side is further along; NeoForge has a body and a play start, not the V1 features.

## Decision (Confirmed)

V1, and "done" for V1, mean Paper. The NeoForge release is the next one after V1.

## Consequences

- **Stays the same:** one shared core; no Paper-only logic in the core; NeoForge's existing checks keep running.
  G-02 still names Paper and NeoForge as the two platforms.
- **Changes:** V1 and "done" for V1 mean Paper. NeoForge's players wait longer for the release, and some shared code
  may need changing again when NeoForge catches up.
- **Risk:** drift between the two platforms. Kept in check by the points above and the existing platform tags.
- **No extra line in the rules for agents** that version 1 means Paper: the owner, on a button, 2027-01-01: "No":
  "Agents have to find the decision record themselves; four of six didn't." This record stays the one place.

## Alternatives

- **Both platforms together,** as the requirements said. Rejected by the owner on 2026-12-29.
