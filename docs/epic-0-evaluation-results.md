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

The scores on this page were made with version 1 of the tool words. The file has moved on since, and these runs were not made again with it: version 2 added the answer word `refused_unloaded` to `give_order`'s description (the design's decision 37), and version 3 has `stop`'s description say that the companion keeps their last order (the design's decision 46).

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
