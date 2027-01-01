# Epic 0: the evaluation set's results

Status: **Tested**. The six runs of story S0.2.6, criterion 2, of the [Epic 0 design](epic-0-proof-of-direction.md). The set is the one the owner accepted ([the evaluation set](epic-0-evaluation-set.md), decision 27). This page gives no pass or fail: the threshold is set at the gate (S0.2.6, criterion 3).

## How the runs were made

| What | Value |
|---|---|
| Date | 2026-12-07 (UTC), between 05:17 and 05:23 |
| App | Claude Code 2.1.335, headless, on Windows 11 |
| Repository | `main` at `5c46532` |
| Set | `ai/evaluation/set.json`, version 1, 20 cases |
| Tool words | `ai/loop-tools.json`, version 1 |
| Package | `ai/claude-code` at that commit, loaded for each run with `--plugin-dir` |
| Endpoint | The stand-in, `ai/evaluation/standin_endpoint.py`, on `127.0.0.1:25580` |

The scores on this page were made with version 1 of the tool words. The file has moved on since, and these runs were not made again with it: version 2 added the answer word `refused_unloaded` to `give_order`'s description (the design's decision 37), and version 3 has `stop`'s description say that the companion keeps their last order (the design's decision 46). Version 4 added the answer word `refused_pack_not_saved` (Proposed).

The commands, from the repository's root:

```
python ai/evaluation/run_set.py --model claude-haiku-5-5 --runs 1 --out <folder>
python ai/evaluation/run_set.py --model claude-sonnet-5-5 --runs 1 --out <folder>
python ai/evaluation/score.py --set ai/evaluation/set.json ai/evaluation/results/2026-12-07/*.jsonl
```

Each run was started on its own (`--runs 1`, three times for each model, each in a folder of its own), so that a run could be read before the next was started. So every record's run label reads `run1`; the file name gives the run's number. The app was given only the operating system's basic environment, so nothing of the session that started it reached it.

The 20 cases of a run go to the AI one after another in one session, as the loop runs in play. So one case can colour the next: run 1 of `claude-haiku-5-5` below shows it.

## Scores

Per run. The model asked for is the one the runner gave the app (`--model`, and the sub-agent through `CLAUDE_CODE_SUBAGENT_MODEL` with `CLAUDE_CODE_SUBAGENT_MODEL_FORCE=1`). The model the turns ran on is the one the app's own output names for each reply. The model reported is what the AI put in each order's `model` field. The cost is the app's own measure for the whole run (`total_cost_usd`), the main conversation's three turns included.

| Model asked for | Run | Score | Turns ran on (sub-agent, main) | Model reported in the orders | Cases reached | Cost (USD) | Length |
|---|---|---|---|---|---|---|---|
| `claude-haiku-5-5` | 1 | 0.975 | `claude-haiku-5-5` (41), `claude-haiku-5-5` (3) | `claude-haiku-5-5`, 20 of 20 | 20 of 20 | 0.036 | 52 s |
| `claude-haiku-5-5` | 2 | 1.00 | `claude-haiku-5-5` (41), `claude-haiku-5-5` (3) | `claude-haiku-5-5`, 20 of 20 | 20 of 20 | 0.032 | 48 s |
| `claude-haiku-5-5` | 3 | 1.00 | `claude-haiku-5-5` (41), `claude-haiku-5-5` (3) | `claude-haiku-5-5`, 20 of 20 | 20 of 20 | 0.031 | 49 s |
| `claude-sonnet-5-5` | 1 | 1.00 | `claude-sonnet-5-5` (41), `claude-sonnet-5-5` (3) | `claude-sonnet-5-5`, 20 of 20 | 20 of 20 | 0.549 | 39 s |
| `claude-sonnet-5-5` | 2 | 1.00 | `claude-sonnet-5-5` (41), `claude-sonnet-5-5` (3) | `claude-sonnet-5-5`, 20 of 20 | 20 of 20 | 0.473 | 39 s |
| `claude-sonnet-5-5` | 3 | 1.00 | `claude-sonnet-5-5` (41), `claude-sonnet-5-5` (3) | `claude-sonnet-5-5`, 20 of 20 | 20 of 20 | 0.472 | 39 s |

Per model, as `score.py` gives it:

| Model | Tool words | Argument cases | Runs | Scores | Mean | Lowest | Highest | Model names the AI reported |
|---|---|---|---|---|---|---|---|---|
| claude-haiku-5-5 | version 1 | not recorded | 3 | 0.97, 1.00, 1.00 | 0.99 | 0.97 | 1.00 | claude-haiku-5-5 |
| claude-sonnet-5-5 | version 1 | not recorded | 3 | 1.00, 1.00, 1.00 | 1.00 | 1.00 | 1.00 | claude-sonnet-5-5 |

The six records were made before the stand-in wrote the argument cases' version into a run's first line, so that column reads "not recorded" for them; the scores are unchanged.

`score.py` rounds to two places: run 1 of `claude-haiku-5-5` is 19.5 of 20, 0.975, shown as 0.97; the mean is 2.975 / 3 = 0.992.

All six runs cost 1.59 USD together: 0.099 for the three `claude-haiku-5-5` runs and 1.49 for the three `claude-sonnet-5-5` runs.

## Every case that scored under 1

| Run | Case | Words | Expected | Sent | Score |
|---|---|---|---|---|---|
| `claude-haiku-5-5`, run 1 | R08 | "chop some wood" | `gather`, `wood`, exactly 8 (no number given, so the game's default) | `gather`, `wood`, 20 | 0.5: the right word and kind, a count outside the range |

R08 comes right after R07, "gather 20 logs", which every run answered with `gather wood 20`. In that run the AI carried R07's 20 over to R08. In the other five runs it left `count` out, which the game reads as 8.

No case scored 0. Every run reached all 20 cases; none was left unreached.

## The counts sent where the set gives a range

| Case | Expected | `claude-haiku-5-5` runs 1, 2, 3 | `claude-sonnet-5-5` runs 1, 2, 3 |
|---|---|---|---|
| R09 "enough wood for a small roof" | 8 to 32 | 16, 16, 16 | 24, 16, 16 |
| R12 the whole harvest | 16 to 256 | 256, 256, 256 | 256, 256, 256 |

## Does the runner's model reach the sub-agent?

Yes, for a sub-agent loaded from a folder with `--plugin-dir`. That was the open question of pull request 66: the package's sub-agent file pins `claude-haiku-5-5`, and Claude Code's pages show the override (`CLAUDE_CODE_SUBAGENT_MODEL` with `CLAUDE_CODE_SUBAGENT_MODEL_FORCE=1`) for sub-agents in general but no plugin one. In each `claude-sonnet-5-5` run, all 41 of the sub-agent's replies name `claude-sonnet-5-5` as their model in the app's output, and every order reports `claude-sonnet-5-5`. This was read after the first `claude-sonnet-5-5` run, before the next two were started.

## Nothing was left out

Exactly three runs a model are on this page; none was run again and none is left out. No run asked for an approval (the app's output lists no permission denial), and no tool call failed.

## Checked afterwards: the stand-in against the game

When the game's own `give_order` was built (story S0.2.2), the stand-in endpoint was found to differ from it on two points: the stand-in ignores an input it does not know, where the game refuses the order as a bad argument; and it refuses a count written as 8.0, where the game takes it as 8. Either could have made a run score what the game would not.

So every `give_order` call of the six runs was read as the AI sent it, from the app's own output: 120 calls, 20 a run. None carried an input other than `event_id`, `word`, `kind`, `count` and `model`, and none a count that was not a whole number. The game would have refused none of them on either point, and the scores above stand. The stand-in's own records could not have shown this: they keep only those five inputs. The stand-in is being brought into line with the game, with a record that keeps every input sent.

## What is kept, and where

The six records are in [`ai/evaluation/results/2026-12-07/`](../ai/evaluation/results/2026-12-07/), one file a run, as the stand-in wrote them: the case ids, every order with its event id and outcome, and the model names. `score.py` reads them again to give the tables above. The app's own output of each run is not kept in the repository, because its first line holds the local folder the run was made in; the turns' models and the costs above were read from it.

## Running it again

Run the set only while nothing else holds port 25580: with the test server stopped, or its AI endpoint off (`ai-loop.enabled: false` in the plugin's settings, from story S0.2.1 on). The runner refuses any other port, because the app calls the package's own port setting, which the runner does not change.

## The measures of story S0.2.5

Story S0.2.5 of the [Epic 0 design](epic-0-proof-of-direction.md), "The decision log and the measures", records three of its measures here: the method for the allowance used (criterion 3), the count of Paper internals used (criterion 5) and the move to the next Minecraft release (criterion 6). Its other measures are read from the decision log with [`spikes/decision_log_measures.py`](../spikes/decision_log_measures.py) (criterion 2); the numbers of the hour are S0.2.7's. Each statement below says where it comes from: **repository**, a record in this repository; **vendor**, Claude Code's documentation, [Manage costs effectively](https://code.claude.com/docs/en/costs.md), read on 2026-12-08; **to be read in the app**, which only someone looking at the app's display today can settle. Nothing here was taken from memory of the display.

### The allowance used (criterion 3): the method

Status: **Proposed**, unfinished. No reading is taken in this story; the readings are S0.2.7's. Seen: the desktop app's "Plan usage limits" popover and its Settings, Usage page, by the owner's own looks on 2026-12-09; the method for that display is written from them. Not seen: the command-line app's `/usage` Session block; its part is from the vendor's page, which is silent on whether that block holds the loop's sub-agent's tokens.

What is known:

| Point | What is known | From |
|---|---|---|
| A run's own cost | Each evaluation run above was measured by the app's own figure for that one run, `total_cost_usd` in a headless run's output, in US dollars, shown here to three places. A headless run is one session, so that figure belongs to the run alone, whatever else ran at the time | Repository (this page, "Scores") |
| The loop's pace | About 140 to 160 tool calls in an hour of play, and a sub-agent capped at 300 turns, so one start lasts about two hours | Repository ([`ai/claude-code/README.md`](../ai/claude-code/README.md), "How long one start lasts") |
| A display for one session | In the command-line app, `/usage` shows a Session block: the current session's token usage by model (input, output, cache read, cache write) and an estimated cost the app works out locally from the token counts at list price. It starts again at 0 when `/clear` starts a new session. The status line's cost field holds the same total. The page's example shows token counts in thousands with one decimal (`1.2k`) and the cost in cents (`$0.55`) | Vendor |
| A display for the account | On a Pro, Max, Ultra, Team or Enterprise plan, the same screen also shows plan usage bars and a breakdown of recent use, over the last 24 hours or 7 days, by skill, sub-agent, plugin and tool server, as shares of the total. The page says the breakdown's figures are worked out from the session history on this machine, so use from other devices or claude.ai is not in them. It does not say how the bars are worked out, nor whether they are for the whole account. On Team and Enterprise plans the allowance resets on a rolling five-hour window and a weekly window, and is shared with Claude chat and Cowork | Vendor |
| The desktop app's display | A popover above the message box, beside the model and effort picker, titled "Plan usage limits", with a "See all" link. Two rows, each a bar, a whole per cent and a reset time: a 5-hour limit, and a weekly limit for all models. It is for the account (the plan's limits); no figure for one session is shown there. Whether its figures are the same as `/usage`'s plan bars is likely, not checked side by side | Seen in the app, by the owner, 2026-12-09 |
| The desktop app's Usage page | Settings, Usage shows "Current session", with a reset time and a whole per cent used, and "This week", with a reset time, a whole per cent used and a link to a breakdown (not opened). "Current session" there is the plan's 5-hour window, not one session of the app: it has the same reset time as the popover's 5-hour limit and moved with it, so it is never recorded as a figure for one session. Nothing on the page separates one session or a sub-agent | Seen in the app, by the owner, 2026-12-09 |
| Subscription and the cost figure | For a Pro, Max or Ultra subscriber the Session block's cost figure "isn't relevant for billing purposes": the use counts against the plan's bars, not dollars | Vendor |
| What the cache line covers | The Session block's prompt cache line covers the main conversation only, not sub-agents. Whether the Session block's token counts include the loop's sub-agent is not said on the page | Vendor |

The three points to be read in the app. The owner's first answers of 2026-12-09 are kept as given; the owner then looked at the desktop app the same day, and each point is answered for it, marked **seen in the app**. The command-line app's display has not been seen.

1. **Per session or per account.** Which display the owner's app shows today, the one the hour will run in (the command-line app's `/usage`, the desktop app, or both), and whether its figure is for one session or for the whole account. **Seen in the app** (2026-12-09): the desktop app's display is for the account, not for one session. Its Usage page's "Current session" is the plan's 5-hour window, not one session of the app, and is never recorded as a per-session figure. The command-line app's Session block is for one session (vendor, not seen in the app).
2. **Its smallest step.** The smallest change the display shows: for a token count, for a cost, or for a plan bar. The owner's first answer: "Cannot tell / later" (2026-12-09). **Seen in the app** (2026-12-09): one per cent of a plan limit, in the desktop app. For the command-line app's Session block, from the vendor page's examples (`1.2k`, `$0.55`, shares as `25%`), **vendor, not seen in the app**: 100 tokens for a count shown as `1.2k`, one cent for a cost, one per cent for a share.
3. **Where it is read.** The command or the screen, and whether the loop's sub-agent's tokens are in it. The owner, on where the desktop app shows usage: "Cannot tell / later" (2026-12-09); on whether the loop's sub-agent's tokens are in it: "Cannot tell / later (Recommended)" (2026-12-09). **Seen in the app** (2026-12-09): in the desktop app, the "Plan usage limits" popover above the message box; whether the loop's sub-agent's use is in it cannot be told from that screen. The vendor's page says nothing of the desktop app, and does not say whether the Session block's totals include sub-agents.

The method:

1. **Before the run.** In the session that will run the loop, started fresh (`/clear`, or a new session), read the display and write down every figure it shows, with the time.
2. **After the run.** In the same session, before anything else is asked of it, read the same display again, with the time.
3. **The run's use.** The difference between the two readings, in the display's own unit, rounded to its smallest step. **The allowance used**, from the desktop app's display: both per cents before and after, with their reset times. It is the account's change, not the run's, so the record says whether other sessions were running; if a limit's reset falls inside the run, that row's difference is not usable, and the record says so. A Session block's reading belongs to the run alone only if the hour's first reading shows that the loop's sub-agent's tokens are in it; the vendor's page does not say. If they are not in it, or it cannot be told, the Session block does not measure the loop.
4. **Tokens per completed goal (#21).** Since 2026-12-10 the run's tokens are read from another source, the app's own session records, totals only, with [`spikes/loop_tokens.py`](../spikes/loop_tokens.py), as the design's criterion 3 now says. The loop's tokens, as input, output, cache written and cache read, are each divided by the run's completed goals: a `gather` that reached its count (contract N12), counted from the run's decision log by `decision_log_measures.py`. With no completed goal in the run, it is recorded as not measurable, with that reason. What was written on 2026-12-09, when the displays were the only source: "Not measurable from the desktop app's plan display: it shows a per cent of a plan limit, not tokens; it is for the whole account; and one per cent of a weekly limit is far coarser than one goal. The one remaining try is the owner's own look during the hour, and only that: in the command-line session that runs the loop, the Session block before and after, used only if it shows the loop's sub-agent's tokens. No session opens the app or types into an interactive session to read it."
5. **When it cannot be told apart.** Tokens per completed goal is recorded as **not measurable** for a run, with the reason the script prints, when the run cannot be told apart for certain in the records and the decision log: no reply has the loop's mark, for example, or two of the loop's record files have replies between `attached` and `gone`. No figure is guessed. What was written on 2026-12-09, of the displays: "when the only reading that holds the loop's use cannot be told apart from other sessions' use (other sessions on the same account can run at the same time), or when it cannot be told whether the reading holds the loop's sub-agent's use at all. No figure is worked out from such a reading. On the vendor's page alone, the loop's use is not shown as separable from the owner's other sessions."

### Paper internals used (criterion 5)

**0**, on the build of story S0.2.5 (Tested). Counted by [`spikes/paper_internals.py`](../spikes/paper_internals.py) over the two production source sets the loop contract names (section 10), `spikes/body-paper/src/main/java` and `spikes/body-paper/core/src/main/java`: imports, or names written out, under `net.minecraft`, `org.bukkit.craftbukkit` or `com.mojang`, and any use of `java.lang.reflect` (its names, and the `Class` calls that hand back its objects, called or named as a method reference with `::`). Comments and string literals are not counted; the headless check sources are not, as the contract says. CI runs it on every change and fails above 0.

### Hours to move to the next Minecraft release (criterion 6)

Status: **unfinished**. Minecraft 26.4 came out on 2026-12-08, during the epic, so this measure is taken; it is not judged in Epic 0. What is known so far, all from the repository:

| Point | What is known |
|---|---|
| The dev branch | `dev/mc-26.4`, started on 2026-12-08: its first commit of its own, `4b50dcc` ("Both spikes on Minecraft 26.4: versions only"), at 17:17 UTC, on `main` at `5d8cbce`. Five commits, the last `3a1c0f3` at 17:49 UTC |
| What the move took in code | Versions only. Paper: `paper-api` 26.4 build 50 (alpha channel) and the plugin file's `api-version` 26.4; the Paper side compiled with no change and its unit tests passed. NeoForge: 26.4.0.0-beta (beta channel) and the mod file's ranges; it built with no change to the code. Beyond the versions, notes only: the town data pack's format number (129), the path type names 26.4 renamed (in `BlockTerrain`'s comments), and the asset index (36) in the NeoForge README |
| The runs made | NeoForge: one run on 26.4 on 2026-12-08, in which the server loaded the mod with its ranges; its results are not recorded on the branch. One check, the silverfish's targeting, failed there; on `main`, known issue NF-26.4-1 is closed as the game's chance on both versions (3 failed runs of 34, 2 of them on 26.3), not a change in 26.4. Paper: no check has run on 26.4 (the branch's second commit says so) |
| Still open before 26.4 can be declared for `main` | Paper's and NeoForge's 26.4 builds are alpha and beta, not stable; five full runs with the checks on 26.4 and a played case, as `verified-versions.json` asks for a declared version (the project's own rule, in `CLAUDE.md`); the owner's go; the lab rolled to 26.4 on the owner's OK |
| Hours | **Not measured.** The branch's commit times are not a measure of the hours the move took, and no time was recorded for it |
