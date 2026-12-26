# One way in for an errand: what is left to do

- **Status:** Proposed. Nothing is built.
- **Answers:** [known issues](known-issues.md), row M6, issue [#124](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/124): "Two entry paths for errands (`CompanionOrders` and `DemoCompanion.start` for craft, smelt and trade)."
- **Read at:** `main`, `6edfaf8a`, and the open pull request [#323](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/323). Files are in `spikes/body-paper/src/main/java/dev/hallonia/spike/paper/` unless a path is given.

**In short:** most of M6 is done, or is done by #323. Two small pull requests close it. Reading the paths side by side also found one fault that a player can meet (section 3) and two differences that only the owner can call right or wrong (section 4).

## 1. The ways in today

Every errand is weighed in one place, `Workload.schedule`: the triage table, the room in the backlog, then start, wait or refuse (`Workload.java:146-174`). These lead to it:

| Who asks | Through | Then |
|---|---|---|
| The owner types `gather` | `GatherCommand`, `CompanionOrders.apply` | `Workload.schedule` (`CompanionOrders.java:162`) |
| The AI orders `gather` | `PaperLoopGame`, the same `CompanionOrders.apply` | The same line |
| The owner types `craft` or `smelt` | `CraftCommand`, `SmeltCommand` | `DemoCompanion.take` (`DemoCompanion.java:320-329`) |
| The owner picks a line on the request screen | `RequestScreens.ask` | `DemoCompanion.take` |

`DemoCompanion.start`, which the row names, is called by no production code. Only the server checks use it, about 50 times in 13 files.

After #323 the first two go through `DemoCompanion.schedule` instead of reaching into the companion's work. Then `DemoCompanion` is the one way in.

## 2. What is left

| # | Pull request, no behaviour change | Shown by |
|---|---|---|
| 1 | After #323. What happens to an order that the triage table cannot weigh is written twice: in `DemoCompanion.take` (`:322-326`) and in `CompanionOrders.WhenRefused.TYPED` (`:70-72`). It becomes one method of `DemoCompanion`, which both call. The tests that are missing come first (below) | Unit tests; `loop_no_row_for_an_order_is_logged`, `loop_ai_order_same_as_typed`, `loop_request_screen_order_as_typed` |
| 2 | `DemoCompanion.start` goes. The checks call `take`. The architecture description is corrected: it still says that `GatherCommand` calls `start` (`docs/architecture.md:1601`). M6 closes | The build; the same checks with the same results |

Number 2 touches check files that #320, #326, #328 and #329 change too, so it comes after them.

**Missing tests, to be written before number 1.** Nothing covers these today:

- `ItemWords.read`: its three lines, and the count from 1 to 64. A unit test.
- Typed `craft` and `smelt` while the companion is away, has not arrived, or has a full backlog. Server checks.
- The request screen with a full backlog. A server check; it goes with section 3.

**Looked at and left alone:**

- **The question whether the companion is there** is asked in three places (`CompanionCommand.java:118-128`, `CompanionOrders.java:131-139`, `RequestScreens.java:162`). The answer has one home, `DemoCompanion.presence()`. What differs is who is told and in which order things are checked, and that is meant: the AI's order has its arguments checked first, by the [loop contract](epic-0-loop-contract.md), and the AI hears a code where the owner hears a line.
- **A table of doors,** each with its list of checks. It would be a new class to hold four rows that seldom change. To be looked at again if a fifth way in is added.
- **The arguments of a gather** for the decision log are built in `GatherCommand`, and for craft and smelt in the errand. Nothing asks a gather errand for them, so nothing is wrong today.

## 3. A fault: the request screen can take items for a job it then refuses

For a line that needs the owner's items, the screen moves them into the companion's pack first and has the errand weighed after (`RequestScreens.java:131-140`, `:161-175`; `RequestMenu.java:118-137`). With a full backlog, 8 jobs waiting, the errand is refused. The owner reads that the companion already has 8 jobs, and the items stay in the companion's pack. They are not lost: the owner can take them out again. For a smelt the furnace is opened too, though nothing will be smelted. Read in the code, not tried on a server.

**Proposed:** the screen asks whether there is room before it takes anything, and opens the furnace only for a job that was taken on. `Workload` answers that question from the same rule that `schedule` uses, so there is no second rule. A pull request of its own, as a fix, with a check that fails first.

## 4. For the owner

Neither holds up section 2 or 3. Until they are answered, nothing changes.

1. **How many at once?** `gather` takes a count up to 256; `craft` and `smelt` up to 64. Nothing says why. One limit for all, or as it is?
2. **Does the companion say what they will do?** Told to gather, they answer with one line: what, how many, how far. Told to craft or smelt, they start and say nothing. Should they answer there too?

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
