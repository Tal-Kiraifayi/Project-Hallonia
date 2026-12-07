# 6. A small MCP tool server of our own for Epic 0, not the official MCP Java SDK

- **Status:** accepted, 2026-12-06 by the owner's date (2026-12-07 UTC). Proposed with the [loop contract](../epic-0-loop-contract.md) (section 11, N13); the owner confirmed it with the contract (the Epic 0 design, decision 20)
- **Standard:** the Model Context Protocol (MCP), Streamable HTTP transport; the official MCP Java SDK as its reference implementation
- **Disposition:** Adopt the protocol. **Deviate** from its implementation for Epic 0 only, with the revisit triggers below.

## Context

The loop's endpoint is an MCP tool server inside the game (contract, section 7). The prior art reading ([F0.1](../epic-0-prior-art-and-outside-rules.md), section 2, criterion 2) proposed adopting the official MCP Java SDK (MIT, 2.2.0, Java 17 or later) "subject to the contract spike". The contract's trial showed that Claude Code takes a plain http server on a loopback address on both of its client runtimes, and that both fall back to protocol revision `2025-11-25` when the server does not offer `2026-07-28`.

## Decision

For Epic 0 the endpoint is a small server of our own:

- The protocol logic (JSON-RPC dispatch, the MCP methods `initialize`, `notifications/initialized`, `ping`, `tools/list` and `tools/call`, the `Origin` and `Host` rules) is game-free and lives in `core`, working on plain Java maps and lists, with no dependency (decision record 1 holds).
- The HTTP listener (the JDK's `com.sun.net.httpserver`, module `jdk.httpserver`) and the JSON text (Gson, which the Paper API provides to plugins) sit in the Paper adapter.
- It answers on revision `2025-11-25` only.

## Why not the SDK, now

- **No fit failure was found; the reason is cost and size.** The SDK was not tried in the game. Its HTTP transports are servlets, so it brings a servlet container (Jetty, as the one Paper plugin that uses it embeds), Project Reactor, Jackson 3 and a JSON schema validator, packed into a plugin jar or loaded as libraries, for a proof that needs four tools and five methods.
- The trial server answers those five methods for its two tools in under 200 lines. That figure is the trial's: it has no queue, no versions and no `Host` check, so the endpoint will be larger.
- One port in `core` keeps the protocol behind an interface, so the SDK can replace it without touching the tools, the queue or the snapshot.

## Consequences and risks

- **Hand-written security checks.** The `Origin` and `Host` rules are written by us, where the SDK has a validator (off by default). Each rule gets a unit test per case, and S0.2.1 has a server check for a refused `Origin`.
- **Protocol drift.** The current revision is `2026-07-28`; the endpoint stays on `2025-11-25`. If a client stops falling back, the loop stops connecting.
- **Rework later.** A remote endpoint with authentication (Epics 2 and 3, link codes and tokens) needs what the SDK and the specification's authorization part provide; building that by hand is not planned.
- The trial's evidence covers one app (Claude Code 2.1.335, command-line, headless). Codex (F0.3) has its own client.

## Revisit when, whichever comes first

1. The start of Epic 2.
2. The first endpoint that is not on the owner's machine, or the first that needs authentication.
3. A client the loop uses no longer falls back to `2025-11-25`.
4. The proof needs something only `2026-07-28` has (for example its tasks extension).
5. Codex's client (F0.3) does not connect to it.
