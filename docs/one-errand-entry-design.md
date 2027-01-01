# One way in for an errand: what is left to do

- **Status:** Proposed. Nothing is built.
- **Answers:** [known issues](known-issues.md), row M6, issue [#124](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/124): "Two entry paths for errands (`CompanionOrders` and `DemoCompanion.start` for craft, smelt and trade)."
- **Read at:** `main`, `6edfaf8a`, and the open pull request [#323](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/323). Files are in `spikes/body-paper/src/main/java/dev/hallonia/spike/paper/` unless a path is given.

**In short:** most of M6 is done, or is done by #323. Two small pull requests close it. Reading the paths side by side also found one fault that a player can meet (section 3) and two differences that only the owner can call right or wrong (section 4).

## 1. The ways in today

Every new errand is weighed in one place, `Workload.schedule`: the triage table, the room in the backlog, then start, wait or refuse (`Workload.java:146-174`). An errand that was taken on before and only waited, in the backlog or for the unit in hand, is started by `Workload` itself and is not weighed again (`:395-420`). These lead to it:

| Who asks | Through | Then |
|---|---|---|
| The owner types `gather` | `GatherCommand`, `CompanionOrders.apply` | `Workload.schedule` (`CompanionOrders.java:162`) |
| The AI orders `gather` | `PaperLoopGame`, the same `CompanionOrders.apply` | The same line |
| The owner types `craft` or `smelt` | `CraftCommand`, `SmeltCommand` | `DemoCompanion.take` (`DemoCompanion.java:320-329`) |
| The owner picks a line on the request screen | `RequestScreens.ask` | `DemoCompanion.take` |

`DemoCompanion.start`, which the row names, is called by no production code. Only the server checks use it, more than 50 times in 14 files.

After #323 the first two go through `DemoCompanion.schedule` instead of reaching into the companion's work. Then `DemoCompanion` is the one way in, with two methods: `schedule` weighs the errand, and `take` adds what happens when the table cannot weigh it.

## 2. What is left

| # | Pull request, no behaviour change | Shown by |
|---|---|---|
| 1 | After #323. `GatherWood` and `HarvestCrops` give their arguments for the decision log themselves, as the craft and smelt errands do; today `GatherCommand` builds them, and a gather errand that came through `take` would be logged with none. What happens to an order that the triage table cannot weigh is written twice: in `DemoCompanion.take` (`:322-326`) and in `CompanionOrders.WhenRefused.TYPED` (`:70-72`). It becomes one method of `DemoCompanion`, which both call. The tests that are missing come first (below) | Unit tests, one for each errand's arguments among them; the check of the `order_typed` line in `DecisionLogGameChecks`; `loop_no_row_for_an_order_is_logged`, `loop_ai_order_same_as_typed`, `loop_request_screen_order_as_typed` |
| 2 | `DemoCompanion.start` goes. The checks call `take`, and ask `isPresent()` where they used the yes or no of `start` (`DemoCompanion.java:312-314`). Both rows of the architecture description that name `start` are corrected (`docs/architecture.md:1601-1602`); #323 rewrites the second and still names it. M6 closes | The build; the same checks with the same results |

Number 2 touches check files that #320, #324, #326, #328 and #329 change too, so it comes after them.

**Missing tests, to be written before number 1.** Nothing covers these today:

- `ItemWords.read`: its three lines, and the count from 1 to 64. The line for no words needs only a stand-in player. The others look an item up first, the wrong count too, and ask the game's list of items (`Items.java:17-19`); if that does not answer without a server, those cases are server checks.
- Typed `craft` and `smelt` while the companion is away, has not arrived, or has a full backlog. Server checks.
- The request screen with a full backlog. A server check; it goes with section 3.

**Looked at and left alone:**

- **The question whether the companion is there** is asked in three places (`CompanionCommand.java:118-128`, `CompanionOrders.java:131-139`, `RequestScreens.java:162`). The answer has one home, `DemoCompanion.presence()`. The typed words and the orders refuse a companion who is away and one who has not arrived; the screen refuses only one who is away. No way was looked for to have a screen open for one who has not arrived; a screen is closed when its companion is replaced (`RequestScreens.java:80-88`). What else differs is who is told and in which order things are checked, and that is meant: the AI's order has its arguments checked first, by the [loop contract](epic-0-loop-contract.md), and the AI hears a code where the owner hears a line.
- **A table of doors,** each with its list of checks. It would be a new class to hold four rows that seldom change. To be looked at again if a fifth way in is added.

## 3. A fault: the request screen can take items for a job it then refuses

For a line that needs the owner's items, the screen moves them into the companion's pack first and has the errand weighed after (`RequestScreens.java:131-140`, `:161-175`; `RequestMenu.java:118-137`). The errand is refused when the backlog, which holds 8, has no room for what the new errand would push into it: the job in hand, and one that waits for the unit in hand to end (`Workload.java:152-157`). So: 8 jobs waiting and one in hand, for example. The owner reads that the companion already has 8 jobs, and the items stay in the companion's pack. They are not lost: the owner can take them out again. For every smelt, with or without items handed over, the screen also tries to open the furnace on the next tick, whatever the answer was, so after a refusal too; it opens if the companion still has a body and a furnace is near (`:166-189`). Read in the code, not tried on a server.

**Proposed: look, weigh, then move.** All in the same call, so nothing can change in between.

1. `RequestMenu` looks, as today and in today's order: is the line still offered, do the slots hold the items, has the pack room. A refusal here is told as today and nothing is weighed. So with items missing and no room in the backlog, the owner still hears about the items. It answers with the errand and the hand-over prepared, and moves nothing.
2. `RequestScreens.ask` gives the errand to `DemoCompanion.take`, once, as today. The triage table is asked once and its answer logged once, for a refused order as for any other. A refusal is told by the same line as today, notes no order as taken on, and raises no version.
3. Only if the errand was taken on, the prepared hand-over is carried out, and for a smelt the furnace is tried on the next tick.

**Replaced for the room question (owner's card, 2026-12-26, pull request #416):** the screen asks whether the backlog has room before anything moves, not take-first; the refusal is still logged and told once, by the same code.

The items reach the pack after the errand is taken on and before its first tick of work. That is safe: taking an errand on does not look into the pack, and a smelt counts what is there when it works, not when it is made (`CurrentErrand.java:46-50`, `RequestMenu.java`, `errandFor`). Setting another job aside for it moves nothing into the pack.

- Not chosen: to ask first whether the backlog has room. It needs a second home for the rule on room, or a second reading of it. It would tell the owner of the full backlog where today they hear about missing items, and a refused order would leave no line of the triage table's answer in the log.

**Checks, seen failing first:**

- Items in the slots and no room in the backlog: nothing moves. In the log stands one answer of the table, and no order is noted.
- A smelt from the pack alone, with a furnace in reach and no room: the furnace stays shut.

Both with no room in two ways: 8 waiting and one in hand, and 7 waiting, one in hand and one that waits for it.

**Checks that hold today and must go on holding:** items missing and no room, the line about the items, nothing weighed; 8 waiting and nothing in hand, the order is taken on.

It is a pull request of its own, as a fix, after #323 and #325, which change the same files.

**Seen beside it, not part of the fix:** the line for a full backlog always says 8 jobs (`TriageLines.java:76-78`), also when 7 are waiting and two more would join them.

## 4. For the owner

Neither holds up section 2 or 3. Until they are answered, nothing changes.

1. **How many at once?** `gather` takes a count up to 256; `craft` and `smelt` up to 64. Nothing says why. One limit for all, or as it is?
2. **Does the companion say what they will do?** Told to gather, they answer with one line: what, how many, how far. Told to craft or smelt, they say something only if another job has to wait or be finished first. Should they confirm those orders too, as they do for gather?

## 5. Measures

| Measure | Today | After |
|---|---|---|
| Methods of `DemoCompanion` that only checks call to start an errand | 1 | 0 |
| Copies of the rule for an order that cannot be weighed | 2 | 1 |
| Ways in that can take items for a refused job | 1 | 0 |

## 6. Standards

| Element | Standard | Disposition |
|---|---|---|
| One way in to the companion's work | Facade | Adopt; #323 builds it |
| One home for the rule on what cannot be weighed | Don't repeat yourself | Adopt |
| Tests of today's behaviour before the change | Characterization test (Feathers) | Adopt |
| No table of doors | You aren't gonna need it (Extreme Programming) | Adopt |
