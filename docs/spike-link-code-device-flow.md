# Spike T-02: does the OAuth Device Authorization Grant fit the link code?

Status: **Proposed**, 2026-12-25. Backlog item [#25](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/25). Nothing here is built; no decision is taken until the owner rules (section 6). Ruled on 2027-01-01 for where the code is typed: on a browser page ([decision record 15](decisions/0015-the-link-code-is-typed-on-a-browser-page.md)).

## 1. Question

The [AI decision design](ai-decision-design.md), section 4, lists "link code from an in-game command, entered in the AI app" as Open, with RFC 8628 as the candidate. Requirements `O-03` and `T-02` ([requirements](hallonia-refined-requirements.md)) say: the owner runs an in-game command, gets a link code, enters it in the AI app plugin, and every tool call is then tied to that owner. Comply or explain asks for the standard check before a custom pairing flow is designed. [Decision 6](decisions/0006-own-mcp-server-for-epic-0.md) already says the remote endpoint should use what the MCP SDK and the specification's authorization part provide.

## 2. Method

Read-only. Sources read on 2026-12-25: [RFC 8628](https://www.rfc-editor.org/rfc/rfc8628); the [MCP authorization specification](https://modelcontextprotocol.io/specification/latest/basic/authorization) (version 2026-07-28 at the time); the vendor pages in section 5. Nothing about the project was sent to any outside service. Page text was read through a fetch tool that summarizes; quotes below are from those summaries of the pages, and the section numbers of the RFC were checked against its own headings.

## 3. The flow mapped onto the owner link

RFC 8628: an input-constrained **device** asks the **authorization server** (AS) for a `device_code` and a `user_code` (section 3.1, 3.2). The device shows the `user_code` and a `verification_uri` and **polls** the token endpoint (3.3, 3.4). The user opens the URI on a second device, signs in and enters the code (3.3). The AS then releases the token to the polling device (3.5).

| RFC 8628 role | In the RFC | The owner link |
|---|---|---|
| Device (client) | Shows the code, polls for the token | **Not the game.** The party that needs a token is the AI app (the MCP client). It shows nothing and has no reason to poll |
| User code | Shown by the device | Shown by the **game**, after an in-game command |
| Who enters the code | The user, at the AS, in a browser | The user, in the **AI app** (the plugin) |
| Authorization server | Checks the code, signs the user in, asks consent | Would be the game server or a service beside it. It already knows who the player is (Mojang-verified join, `O-03`) |
| Resource server | The API | The game's MCP endpoint |
| Token goes to | The device that showed the code | The AI app that received the code |

**The direction is reversed, and that breaks the fit.** In the RFC the code travels from the client to the person to the AS, and the token returns to the client that displayed it. Here the code travels from the AS side (the game) to the person to the client (the AI app), which then needs a token. That is the same shape as a one-time pairing or authorization code, not a device grant. The game cannot be the RFC's device: it needs no token. The AI app cannot be the RFC's device: it shows no code. Keeping the RFC's endpoints would mean the AI app calls a device authorization endpoint it does not need, only to throw the code away.

## 4. Disposition

| Element | Standard and term | Disposition | Reason |
|---|---|---|---|
| Wire protocol between the AI app and the game's endpoint | MCP authorization (OAuth 2.1 with PKCE, protected resource metadata RFC 9728, resource indicators RFC 8707) | **Adopt** | The AI apps already speak it (section 5). Decision 6 says not to hand-build it |
| RFC 8628 device grant as that protocol | RFC 8628 | **Deviate** | Fit failure: direction reversed (section 3), and the MCP specification names no device grant (the section list shows only the authorization-code flow with PKCE, plus extensions for client credentials, enterprise-managed authorization and others). No AI app documentation read mentions it. Would need an ADR |
| The link code itself, as the proof of who the owner is | RFC 8628 user code rules, sections 5.1, 5.2, 6.1 | **Adapt** | The code plays the part of the user code: a short secret read by a person. Take the rules, not the flow |
| Where the code is entered | RFC 8628 section 3.3 (the user enters it at the AS) | **Adapt** | Enter it on the AS's own sign-in page, opened by the standard authorization-code flow, not in the AI app's chat |

**Recommended shape (hypothesis, to be proven by a spike build):** the AI app connects to the endpoint as any MCP client does, gets a 401, discovers the AS, and opens the AS's authorize page in a browser. That page asks for the link code. The AS checks the code, binds the token to the owner's permanent ID, and the standard code exchange finishes. The link code replaces the login and consent screen; nothing else in the protocol changes.

**Why enter it in the browser, not in the AI app:** a code typed into the AI app passes through the model's context. A code typed on the AS's page does not. This is the [secrets management standard](https://github.com/Tal-Kiraifayi/Claude/blob/main/standards/secrets-management-standards.md), section 6 ("agents never see secret values"), as [decision 7](decisions/0007-ai-endpoint-loopback-no-token-for-epic-0.md) records it. A short one-time code is a weak secret, so the risk is small, but the browser route also gives the plugin nothing custom to build.

### What an Adapt keeps from RFC 8628

| Item | RFC source | Keep as |
|---|---|---|
| Entropy | 5.1: the code SHOULD have enough entropy to make brute force infeasible; the RFC's example, 8 characters of base 20, is about 34.5 bits | Same alphabet, `BCDFGHJKLMNPQRSTVWXZ` (6.1, an example and not a rule: no digits, no vowels, so no look-alike letters), 8 characters. Spoken aloud or typed from a chat window it stays readable |
| Rate limit | 5.1: the server SHOULD rate-limit attempts | Limit per owner and per source address; lock the code after a small number of wrong tries. The numbers are the design's (section 6) |
| Expiry | 3.2 `expires_in`; 3.5 `expired_token` | Short life. One use, and a new code kills the old one: this project's additions, the RFC only asks for a limited life. Matches `X-04` ("link code invalid or expired") |
| Polling interval | 3.2 `interval` (default 5 s), 3.5 `slow_down` (+5 s) | **Not needed.** Nothing polls for the code. The AI app waits on the browser step. Drop it |
| Revocation | Not in RFC 8628 | Unlinking an AI connection revokes its code and tokens (design section 6, retirement) |
| Phishing warning | 5.4: tell the user what they are authorizing | The authorize page names the server and the owner's in-game name, and states what the AI app may do |
| Code and token separation | 5.2, 5.6: device code needs very high entropy; clients are public | Tokens are long random values, never the link code. Treat the AI app as a **public client** |
| Code over a non-visual channel | 5.7, 6.2 | Not needed; the in-game chat shows the code to its own player only (check that no one else sees it: 5.5, session spying) |

## 5. Client support the AI apps would need

| Fact | Mark | Source |
|---|---|---|
| MCP authorization is OPTIONAL; HTTP transports SHOULD follow it; servers MUST publish RFC 9728 metadata; clients MUST send the `resource` parameter; PKCE authorization-code flow is the one shown. Client ID metadata documents SHOULD be supported; dynamic client registration is deprecated and kept for older clients, so a new server should not rest on it | Verified | [MCP specification, authorization](https://modelcontextprotocol.io/specification/latest/basic/authorization) |
| The MCP specification's authorization section does not mention the device grant | Verified for this page, 2026-07-28. Other pages not read | same |
| The MCP authorization extensions repository lists Enterprise-Managed Authorization, OAuth Client Credentials, DPoP and Workload Identity Federation; none is a device grant | Verified for the titles; the extension texts were not read | [ext-auth](https://github.com/modelcontextprotocol/ext-auth) |
| Claude (claude.ai, Desktop, mobile) custom connectors: OAuth with client ID metadata (CIMD), dynamic registration (DCR) or an own client; API key as a bearer header; callback `https://claude.ai/api/mcp/auth_callback`; refresh tokens needed to stay signed in; no device flow mentioned | Verified | [Claude Help, custom connectors](https://support.claude.com/en/articles/11175166-get-started-with-custom-connectors-using-remote-mcp) |
| Claude connects **from Anthropic's cloud** to a server reachable on public HTTPS port 443; private servers need an IP allowlist or (Enterprise) an MCP tunnel | Verified | same. Bears on `T-03`: a game on the owner's PC is not reachable, so a bridge or a hosted endpoint is needed before any sign-in can work |
| Claude Code: OAuth 2.0 for remote HTTP servers, sign-in by `/mcp` in a browser; `claude mcp login` prints a URL when no browser exists and you paste the redirect URL back (not a device code); CIMD, DCR and pre-set client ID supported; static `Authorization` header supported | Verified | [Claude Code, MCP](https://code.claude.com/docs/en/mcp) |
| Claude Code supports a device-code flow | Not found: a second reading covered the whole page, and it names none | same |
| Codex: OAuth (CIMD, DCR or pre-set client ID) with `codex mcp login`, `--no-browser` with pasted redirect URL, a fixed callback port, a bearer token from an environment variable, static or helper-made headers; no device code described | Verified | [Codex, MCP](https://learn.chatgpt.com/docs/extend/mcp?surface=cli) (redirected from developers.openai.com/codex/mcp) |
| GitHub Copilot CLI: remote servers by static headers; a "Connectors" preview where GitHub handles sign-in; no OAuth or device flow described | Verified for what the page says | [Copilot CLI, add MCP servers](https://docs.github.com/en/copilot/how-tos/copilot-cli/customize-copilot/add-mcp-servers) |
| Copilot in Visual Studio: an Auth button opens a sign-in window for a remote OAuth server; JetBrains, Xcode, Eclipse: header with a token | Verified | [Copilot Chat with MCP](https://docs.github.com/en/copilot/how-tos/provide-context/use-mcp/extend-copilot-chat-with-mcp) |
| Copilot in VS Code, and the Copilot coding agent: how remote servers sign in | Not verified | The VS Code page read says only "follow its authentication instructions"; the coding agent page was not read |
| Any of the three apps implements RFC 8628 as an MCP client | Not verified; no page read says so. Absence from a page is not proof of absence | |
| The apps' behaviour when the AS asks for a typed code on its authorize page | Not verified. Expected to work for any app using the browser redirect (hypothesis); to be proven in a build | |
| A plugin can add its own "link" tool that takes the code | Not verified for each app; it would be a custom flow outside OAuth and puts the code in the model's context | |

## 6. What stays the owner's or the design's decision

| Decision | Who |
|---|---|
| Accept the Deviate from RFC 8628 and the recommended shape (standard MCP authorization, link code on the AS's page); the ADR | Owner (change authority: policy-changing) |
| Where the AS lives: in the game server, in the bridge (`T-03`), or hosted | Design, Epic 2 and 3; depends on `T-03` |
| Code life, number of wrong tries, rate limits, token life, refresh policy | Design, then the owner for any number that changes policy |
| Whether a plugin may also take a typed code as a fallback, given the secrets standard | Owner |
| Token storage and how a token reaches the app without an AI session seeing it | Design, secrets standard section 6 |
| Revoking on unlink, on owner logout, on a Minecraft name change (the link keys on the permanent ID) | Design (requirements, epic 3 tests) |

## 7. Next step

One build spike, no secret created before the owner rules: a stand-in AS that issues a code and shows a code page, and one client from each of Claude Code and Codex signing in against it. Pass when both complete the code exchange and the token carries the owner's ID. Measure: sign-in completed without the code appearing in the AI session's context (yes or no, per app).
