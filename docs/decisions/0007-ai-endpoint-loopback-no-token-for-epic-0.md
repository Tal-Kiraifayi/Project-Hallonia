# 7. The AI endpoint answers this machine only, with no token, for Epic 0

- **Status:** accepted by the owner, 2026-12-08: "A", to the row "The AI endpoint stays loopback-only with **no token** for Epic 0, as an accepted Deviate. Risk: any local process can send orders; no secrets behind it; can't reach off the machine. Revisit at Epic 2/3, or as soon as the endpoint must work off this machine, whichever comes first; then a token held under secrets standard §6." It records as a decision what the owner confirmed for the proof on 2026-12-06 (the [Epic 0 design](../epic-0-proof-of-direction.md), decision 6: "Accept. No secret is created in Epic 0") and what the [loop contract](../epic-0-loop-contract.md) already marks as a deviation (section 7, "Authentication"; its standards alignment table). Everything below that goes beyond the row and that decision is this record's own wording, and is marked Proposed where it adds a rule.
- **Standard:** the Model Context Protocol specification, revision `2025-11-25`, as the loop contract reads it (section 7): a server should authenticate every connection; a local server binds to `127.0.0.1` and validates `Origin`.
- **Disposition:** **Deviate**, for Epic 0 only, on authentication. Adopt for the loopback binding and the `Origin` rule, with a `Host` check added (the contract's own alignment table).

## Context

The loop's endpoint is an MCP tool server inside the game (contract, section 7). Through it an AI app waits for events and sends orders for a companion. Epic 0 is a proof on the owner's own machine: one server, one owner, the AI app on the same machine. Tying a call to an owner (`T-02`) and link codes (`O-03`) belong to Epics 2 and 3 (the design, section 3). A bridge for servers that are not on the owner's machine (`T-03`) is no part of the proof (contract, section 7, "A bridge process").

## Decision

For Epic 0 the endpoint:

- listens on `127.0.0.1` only, never on another address (contract, section 7, "Address");
- asks for no token, password or key, and creates none;
- checks `Origin` and `Host` as the contract's section 7 says: a request with no `Origin` is accepted, which is every request the AI app sends; one whose `Origin` names this machine (`127.0.0.1`, `localhost` or `[::1]`, any port) is accepted; any other `Origin` is refused; a request whose `Host` is not this machine's address and the endpoint's port, or that has none, is refused. That is the specification's guard against a web page calling a local server. It does not tell one local program from another;
- is on by default; the setting `ai-loop.enabled` turns it off (the design, decision 25). Off opens no port: Proposed in the design (S0.2.1, criterion 10), built, and shown by a server check.

## Why no authentication now, and what stands in its place

The owner's reason is decision 6 itself: no secret is created in Epic 0. Proposed reasoning, this record's own: authentication needs a secret that the game and the AI app both hold, and how such a secret is created, kept and handed to the app so that an AI session never sees its value (the [secrets management standard](https://github.com/Tal-Kiraifayi/Claude/blob/main/standards/secrets-management-standards.md), section 6) is Epic 2's and Epic 3's work, with link codes and owners. What stands in its place for the proof is reach: the endpoint is bound to no address but this machine's own.

## The risk accepted

Any program running on the owner's machine while the loop is on can call the endpoint. That includes another AI session with a shell on that machine, one that has been misled by text it read among them. Such a program can:

- **read** the snapshot (the companion's and the owner's positions and worlds, the companion's health, pack, order and work) and the events meant for the AI, the owner's request words among them;
- **take the AI's place:** a second waiting call takes an open one's place (contract, section 6), so a caller that keeps waiting receives the events and the real AI does not; a call that waits also counts as an AI being attached;
- **use up an event's one order**, so the real AI's order for it is refused (contract, section 3);
- **send the orders on the list** (`follow`, `hold`, `gather`, `resume`, `NO_CHANGE`) and nothing outside it. An order does what the same typed command does, which for `gather` and `resume` means the companion fells trees and harvests crops in the owner's world, and the lines that order tells reach the owner's chat;
- **end the AI's session** with the `stop` tool, once that tool is served (the design, S0.2.4);
- **write into the decision log**, once there is one (S0.2.5): the app's name and the model's name are recorded as the caller gives them, so both can be forged, and calls add lines;
- **keep the AI's calls waiting** by holding the listener's threads (contract, section 7, "Request size").

What it does not give: the endpoint holds no credential and reaches none; it is bound to no other address, so a caller on another machine arrives only through something on this machine that forwards to it, which is then the local program above. That machine is trusted in Epic 0 (contract, section 7).

## Revisit when, whichever comes first

The owner's two:

1. Epic 2 or Epic 3.
2. As soon as the endpoint must work off this machine.

Then: a token for the endpoint, held as section 6 of the secrets management standard says.

Proposed, this record's own:

3. The game is run for players who do not own the machine. Nothing in the code ties the loop to who the players are, so until then the rule is an operating one: a server run for other players sets `ai-loop.enabled` to false.
4. [Decision record 6](0006-own-mcp-server-for-epic-0.md) (a server of our own, not the official SDK) names the start of Epic 2 and the first endpoint off the owner's machine among its own revisit triggers, so the two records are looked at together.

## Consequences

- The package for the AI app holds no secret and writes nothing to the owner's settings (the design, S0.2.8, criterion 7).
- The decision log can say which app said it connected, not who was behind it (contract, section 5, "Provider and model").
- If a build finds it needs a secret before the revisit, it stops and asks (the design, section 3).
