# Spike: can Codex and Copilot run a sub-agent on a cheaper model?

Status: **Proposed**, 2026-12-25. Backlog item [#23](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/23). Source: [AI decision design](ai-decision-design.md), section 7.

## 1. Question

Tier 2 of the [AI decision design](ai-decision-design.md) (a Cohort bot's chat line, turning a request into an order) assumes a worker on a cheaper model. Claude Code can set that per sub-agent. Can Codex and GitHub Copilot?

## 2. Method

Read-only. Vendor documentation and release notes read on 2026-12-25. Nothing was installed, configured or run, and nothing about the project was sent to any service. Marks: **Verified** (the vendor's current documentation states it), **Not verified** (no vendor text found, or only third-party text), **Conflicting** (vendor sources disagree).

## 3. Answer

**Yes for all three apps, on most surfaces. Two surfaces are not settled.** The mechanism is the same: a custom agent file with a `model` field. Codex adds a global default. Copilot CLI adds a settings override.

| App and surface | Can a sub-agent use a different model? | Setting and where it goes | Arrived | Mark |
|---|---|---|---|---|
| Claude Code (the fact in the issue) | Yes | `model` in the sub-agent's Markdown frontmatter: `sonnet`, `opus`, `haiku`, `fable`, a full model ID or `inherit`. Files in `.claude/agents/` or `~/.claude/agents/`. Order: per-call `model`, then the file, then `CLAUDE_CODE_SUBAGENT_MODEL`, then the main model. [Docs](https://code.claude.com/docs/en/sub-agents) | Date not found | Verified |
| Codex, desktop app, CLI and IDE extension | Yes | `model` and `model_reasoning_effort` in a TOML agent file (`name`, `description`, `developer_instructions` also required): `.codex/agents/` or `~/.codex/agents/`. Global default: `agents.default_subagent_model` and `agents.default_subagent_reasoning_effort` in `config.toml`. Order: the file, then an explicit spawn value, then the `[agents]` default, then the parent's. So a file that names a model wins over a cheaper one asked for at the spawn. The page names one model for "fast, narrowly scoped agents": `gpt-6-luna`. [Docs](https://learn.chatgpt.com/docs/agent-configuration/subagents) | See 3.1 | Verified (one page covers all three clients) |
| Codex, ChatGPT web | The page names no agent files here; you pick a model in the message box | Not applicable | | Not verified |
| Copilot CLI | Yes | Agent file `model` (also `models`, `reasoningEffort`) in `.github/agents/` or `~/.copilot/agents/`. Settings override in `settings.json`: `subagents.agents.<name>.model`, with `modelPolicy`, `effortLevel`, `contextTier`; `"inherit"` follows the parent. Interactive: `/subagents` (alias `/agents`). [Settings](https://docs.github.com/en/copilot/reference/copilot-cli-reference/cli-config-dir-reference), [command reference](https://docs.github.com/en/copilot/reference/copilot-cli-reference/cli-command-reference), [custom agents](https://docs.github.com/en/copilot/how-tos/copilot-cli/customize-copilot/create-custom-agents-for-cli) | CLI 1.0.62, 2026-06-13 ([changelog](https://github.com/github/copilot-cli/blob/main/changelog.md)) | Verified |
| Copilot CLI, session model set to Auto | **No**: "subagents always inherit the resolved session model regardless of this field" | Pick a fixed session model | | Verified |
| Copilot in VS Code, Local harness | Yes | `model` (string or ordered list) in `.github/agents/*.agent.md`; an explicit model passed to `runSubagent` wins. Local subagents are "checked against the main model's cost tier". Local is deprecated, removal planned February 2027. [Subagents](https://code.visualstudio.com/docs/copilot/agents/subagents), [file reference](https://code.visualstudio.com/docs/agents/reference/custom-agent-file-reference) | Custom agents as sub-agents: VS Code 1.109, January 2026, behind `chat.customAgentInSubagent.enabled` ([notes](https://code.visualstudio.com/updates/v1_109)) | Verified |
| Copilot in VS Code, Copilot harness (the `task` tool) | Unclear | The file reference says model preferences "apply to Local and Copilot chat sessions". The subagents page gives no order for the Copilot harness | Not found | Not verified |
| Copilot cloud agent (github.com) | Unclear | `model` is in the shared property table: "Model to use when this custom agent executes"; unset inherits the default. The page names no sub-agent behaviour and no per-surface limit. [Reference](https://docs.github.com/en/copilot/reference/custom-agents-configuration) | Not found | Not verified |

### 3.1 When Codex got it

- **Documented now:** subagents are on by default ("Current Codex releases enable subagent workflows by default"). The page has no version or date.
- **Official dated evidence:** the Codex changelog entry of 2026-03-17 recommends GPT-5.4 mini "for ... subagents" ([changelog](https://learn.chatgpt.com/docs/changelog)).
- **General availability, 2026-03-16:** from one blog post, not from OpenAI. Not verified.
- The earliest changelog entries were not fully read. The first release is Not verified.

### 3.2 Conflicts and caveats

- **Conflicting (format only):** the VS Code file reference says Copilot uses "runtime model IDs", different from Local's "qualified model display names". A search result quoting older text shows `Claude Sonnet 4.5 (copilot)`. Use the IDs the editor's completions insert.
- **Custom agent files do not override** the parent's `sandbox_mode`, `approval_policy`, `model_provider` or `mcp_servers` in Codex.
- The model names above are what the vendors' pages show today. Names change often; the settings do not.

## 4. Cost effect if an app could not do it

All three can, so no app is forced onto the session model by capability. The cost effect applies where the setting is not used, or cannot be: Copilot CLI on Auto, the unverified surfaces, or a Cohort bot that never sets the field.

| Pair (per 1M tokens, standard, 272K input or less) | Input | Output | Ratio |
|---|---|---|---|
| Codex API: GPT-6 Sol vs GPT-6 Luna | $2.00 vs $0.10 | $10.00 vs $0.50 | **20 to 1** both |
| Codex API: GPT-6.3 Astra vs GPT-6 Luna | $8.00 vs $0.10 | $40.00 vs $0.50 | **80 to 1** both |
| Copilot billing: GPT-6.2 Sol vs GPT-6 Luna | $2.00 vs $0.10 | $10.00 vs $0.50 | **20 to 1** both |

Sources: [OpenAI API pricing](https://developers.openai.com/api/docs/pricing) and [Copilot models and pricing](https://docs.github.com/en/copilot/reference/copilot-billing/models-and-pricing), both read 2026-12-25. Copilot bills per token in AI credits (1 credit = $0.01), at the same list rates as the API for these models.

- **Estimate:** a tier 2 task that runs on the session model instead of a lightweight one costs about 20 times more per token, up to 80 times if the session is on the top model. This assumes the same tokens in each case. A cheaper model may need more retries, so the true ratio is lower. Hypothesis, to be measured with #21.
- **Included allowances (subscription limits):** the only official figure found is old. On 2026-03-17 OpenAI said GPT-5.4 mini used 30% of the included limit of GPT-5.4, about 3.3 times longer. It does not cover the current models. Today's ratio is **not known**.
- **Copilot Claude pair:** the Haiku 5.5 and Sonnet 5.5 default rows were not read in full. Ratio **not known**.
- **Sub-agent overhead:** both vendors say sub-agents cost extra tokens ("consume more tokens than comparable single-agent runs"; "a smaller main context doesn't necessarily mean lower total usage"). For one chat line, a sub-agent may cost more than answering inline. Tier 2 in a plugin should call the cheap model directly where the app allows it.

## 5. What this means for the design

- Tier 2 is not blocked on any app. The AI app plugin epic (5) can state it as: set the sub-agent's `model` in the app's own agent file.
- Provide one agent file per app, with the cheap model named in one place. Keep model names out of tier 1 rules, because they change (comply or explain: **Adopt** each vendor's own setting, no wrapper).
- Weak side: Copilot CLI on Auto ignores the field, and Local in VS Code ends in February 2027. Both need a check at plugin start, reported once, in line with the graceful-degradation rule.

## 6. Not verified, and how to close it

| Item | Next step |
|---|---|
| Copilot harness sub-agent model order (VS Code) | One session: set `model` in an `.agent.md`, delegate, read the model on the sub-agent row |
| Cloud agent honours `model` for a delegated sub-task | Ask GitHub, or run one task and read the session log |
| Codex first release with subagents and `default_subagent_model` | Read the older changelog entries |
| Current subscription-limit ratios | Not published; measure with #21 |
| Claude Code release date | Read the Claude Code changelog |
