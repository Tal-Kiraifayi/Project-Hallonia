# 15. The link code is typed on a browser page

- **Status:** Confirmed for where the code is typed: the owner, on a button, 2027-01-01: "Browser page (Recommended)":
  "The AI never sees the code, and the apps already support this way. I first prove it with two apps." The protocol
  below is Proposed, and that both apps complete it is a Hypothesis until that trial.
- **Standard:** RFC 8628 (device authorization grant) was the candidate for a code that a person types; the MCP
  specification's authorization part (OAuth 2.1, authorization code with PKCE) is the standard for the endpoint.
- **Disposition:** Adopt MCP authorization. Deviate from RFC 8628 as the protocol; Adapt its rules for the code itself
  (alphabet, length, short life, limited tries).
- **Requirements:** `O-03`, `T-02`. **Issue:** [#25](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/25).

## Context

The requirement had the owner enter the code in the AI app. Typed there, it passes through the model's context.
[The spike](../spike-link-code-device-flow.md) found that the device grant runs the other way round: there the client
shows the code, here the game does.

## Decision

The owner runs the in-game command and gets a code. The AI app opens a page in the browser by the standard sign-in,
and the owner types the code on that page, never in the AI app's chat.

## Consequences

- The plugin for the AI app needs no link tool of its own.
- Something must serve the page: the game server, the bridge (`T-03`) or a host. Open, for Epics 2 and 3.
- **Trial first:** Claude Code and Codex each sign in against a stand-in page. It passes when both complete the
  exchange and the code is not in either session's context. If one fails, this record is looked at again.

## Alternatives

- **In the AI app:** simpler, but the AI sees the code. Not chosen by the owner.
- **The device grant:** the direction is reversed, and no AI app's page that the spike read offers it.
