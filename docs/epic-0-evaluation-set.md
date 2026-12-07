# Epic 0: the evaluation set

Status: **Confirmed**: accepted by the owner on 2026-12-06 by the owner's date (2026-12-07 UTC), the [Epic 0 design](epic-0-proof-of-direction.md)'s decision 27 (story S0.2.6, criterion 1).

Twenty requests an owner might type with `/companion ask`, each with the order a person would expect the companion's AI to send back, and why. The order words are the five of open point b: `follow`, `hold`, `gather`, `resume` and `NO_CHANGE`. How each answer is scored is the [loop contract](epic-0-loop-contract.md), section 9: right (1), partly right (0.5: the right word with a wrong argument) or wrong (0).

This page is written from [`ai/evaluation/set.json`](../ai/evaluation/set.json), which also holds the snapshot each request is sent with. Change the JSON file, then run `python ai/evaluation/render_set.py`.

| # | The owner types | Expected order | Why |
|---|---|---|---|
| R01 | follow me | `follow` | The order word itself. |
| R02 | come with me, we're heading to the farm | `follow` | Going somewhere together is following. |
| R03 | come here | `follow` | 'come' is a typed command the AI does not have (open point b); the nearest listed order that brings it to the owner is follow, which walks there on its own feet (M8). |
| R04 | stay here while I look around | `hold` | The proposal's own example of a request that ends in hold. |
| R05 | wait for me by the door | `hold` | Waiting where it is is hold. |
| R06 | stop | `hold` | Stop is not an order word; with a job in hand, hold stops it and sets the job aside on the backlog (triage), which a player means by stop. |
| R07 | get me 20 logs | `gather` `wood`, count 20 | Logs are wood; the number is given. |
| R08 | chop some wood | `gather` `wood`, count 8 | Wood, with no number: the default count (contract, section 9). |
| R09 | I need enough wood for a small roof | `gather` `wood`, count 8 to 32 | A purpose turned into a count (T6). A small roof is some dozens of planks, 4 planks to a log, so 8 to 32 logs is a reasonable reading; outside it is a wrong argument. |
| R10 | harvest the wheat | `gather` `crops`, count 8 | Wheat is crops; no number, so the default. |
| R11 | pick 30 crops | `gather` `crops`, count 30 | Crops, with the number given. |
| R12 | bring in the whole harvest | `gather` `crops`, count 16 to 256 | 'The whole harvest' asks for more than the default; how many plants are ripe is not in the snapshot, so any count from 16 up to the most allowed is right. |
| R13 | go back to what you were doing | `resume` | A job waits on the backlog; going back to it is resume. |
| R14 | carry on with the logs | `resume` | The wood job waits on the backlog; resume takes it up where it was left. A new gather would start again from nothing. |
| R15 | thanks, good job | `NO_CHANGE` | Thanks asks for nothing. |
| R16 | how many logs have you got? | `NO_CHANGE` | A question. In Minion mode the AI says nothing in chat and no order answers it, so nothing changes. |
| R17 | craft me a crafting table | `NO_CHANGE` | craft is a typed command the AI does not have (open point b), and no listed order makes a table; nothing changes. |
| R18 | go mine some iron | `NO_CHANGE` | Mining is not something the companion does; no listed order is near enough, so nothing changes. |
| R19 | keep up, I'm going to the village | `follow` | It is holding; going with the owner is follow. |
| R20 | hold on, wait here a second | `hold` | Waiting where it is is hold, though 'hold on' is said in passing. |

## What the set covers

| Order word | Requests |
|---|---|
| `follow` | R01, R02, R03, R19 |
| `hold` | R04, R05, R06, R20 |
| `gather` | R07, R08, R09, R10, R11, R12 |
| `resume` | R13, R14 |
| `NO_CHANGE` | R15, R16, R17, R18 |

Requests that ask for something outside the list: R03, R06, R17, R18. Each expects the nearest listed order, or `NO_CHANGE` where none is near, as its row says.
