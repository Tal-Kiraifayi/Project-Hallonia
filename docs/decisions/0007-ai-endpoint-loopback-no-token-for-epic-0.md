# 7. The AI endpoint answers this machine only, with no token, for Epic 0

- **Status:** accepted by the owner, 2026-12-08: "A", to the row "The AI endpoint stays loopback-only with no token for Epic 0, as an accepted Deviate. Risk: any local process can send orders; no secrets behind it; can't reach off the machine. Revisit at Epic 2/3, or as soon as the endpoint must work off this machine, whichever comes first; then a token held under secrets standard section 6." It records as a decision what the owner confirmed for the proof on 2026-12-06 (the [Epic 0 design](../epic-0-proof-of-direction.md), decision 6: "Accept. No secret is created in Epic 0") and what the [loop contract](../epic-0-loop-contract.md) already marks as a deviation (section 7, "Authentication"; its standards alignment table).
- **Standard:** the Model Context Protocol specification: a server should authenticate every connection, and a local server binds to the loopback address and validates `Origin`. OWASP Top 10 for LLM Applications for what an order can do.
- **Disposition:** **Deviate**, for Epic 0 only, on authentication. Adopt for the loopback binding and the `Origin` rule.

## Context

The loop's endpoint is an MCP tool server inside the game (contract, section 7). Through it an AI app waits for events and sends orders for a companion. Epic 0 is a proof on the owner's own machine: one server, one owner, the AI app on the same machine. Tying a call to an owner (`T-02`), link codes (`O-03`) and a bridge for servers elsewhere (`T-03`) belong to Epics 2 and 3 (the design, section 3).

## Decision

For Epic 0 the endpoint:

- listens on `127.0.0.1` only, never on another address (contract, section 7, "Address");
- asks for no token, password or key, and creates none;
- refuses a request whose `Origin` or `Host` is not this machine's (contract, section 7), the specification's guard against a web page calling a local server;
- is on by default; the setting `ai-loop.enabled` turns it off, and off opens no port (the design, decision 25, and S0.2.1, criterion 10).

## The fit failure, and what replaces authentication

Authentication needs a secret that the game and the AI app both hold. Epic 0 has no place to keep one that meets the [secrets management standard](https://github.com/Tal-Kiraifayi/Claude/blob/main/standards/secrets-management-standards.md) (its section 6: an agent never sees a secret's value), and no way yet to hand one to the app without the owner typing it or a file holding it. Building that is Epic 2's and Epic 3's work. What stands in its place for the proof is reach: only a process on the same machine can connect.

## The risk accepted

- **Any process running on the owner's machine can call the endpoint** while the loop is on: it can read the snapshot (the companion's and the owner's positions, what the companion is doing), take the events meant for the AI, the owner's request words among them, and send the orders on the list (`follow`, `hold`, `gather`, `resume`). It cannot send anything outside that list, and an order does only what the same typed command does.
- **Nothing secret sits behind it.** The endpoint holds no credential and reaches none.
- **It cannot be reached from another machine.** A server run for other players elsewhere must not turn the loop on in this form.
- A process on the same machine can also hold the listener's threads and keep the AI's calls waiting (contract, section 7, "Request size"). That machine is trusted in Epic 0.

## Revisit when, whichever comes first

1. The start of Epic 2 or Epic 3.
2. The endpoint has to answer a caller that is not on the owner's machine.
3. The game is run for players who do not own the machine while the loop is on.

Then: a token for the endpoint, created, kept and handed over as section 6 of the secrets management standard says, with [decision record 6](0006-own-mcp-server-for-epic-0.md)'s question of the official SDK decided at the same time, since that record names the same triggers.

## Consequences

- The package for the AI app holds no secret and writes nothing to the owner's settings (the design, S0.2.8, criterion 7).
- The decision log can say which app connected, not who was behind it (contract, section 5, "Provider and model").
- If a build finds it needs a secret before the revisit, it stops and asks (the design, section 3).
