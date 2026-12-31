# Standards alignment: the companion body spikes

Which established standard each part of the spike code follows, and where it does not, why. The method is comply or explain: for each element, find the standard, then Adopt it as it is, Adapt it with a recorded reason, or Deviate with a decision record. Decision records are in [decisions](decisions/).

- **Covers:** `spikes/body-paper`, `spikes/body-neoforge` and the scripts beside them, as of 2026-12-04.
- **Does not cover:** the AI decision design and the product design, which have their own documents.
- **Principle IDs** (G1, C7, S1, A1 and so on) are those of the owner's clean code foundation, `standards/clean-code-foundation.md` in the owner's standards repository.

## The table

| Element | Standard and its term | Disposition | Reason, and where it is recorded |
|---|---|---|---|
| Building the Paper spike | Gradle with the Java plugin and a pinned wrapper | Adopt | Replaced a hand-written `javac` script on 2026-12-04. `compileOnly` on `paper-api` keeps the rule that server internals fail the build. |
| Building the NeoForge spike | Gradle with NeoForge's ModDevGradle plugin | Adopt | The vendor's own tooling |
| Module boundary | Dependency rule (Clean Architecture); a core with no framework | Adopt | `core` is a Gradle project compiled with nothing on its classpath. [Decision 1](decisions/0001-core-module-now-port-types-later.md) |
| Ports (`Owner`, `Worker`, `Errand`) | Ports and Adapters: a port speaks in the application's own types | Adapt, staged | They still carry Paper types. Changed when a second adapter exists to shape them. [Decision 1](decisions/0001-core-module-now-port-types-later.md) |
| Layers in the Paper build | The dependency rule, with the entry point as the outermost component | Adopt | core, then adapter and demo, then check harness and plugin entry point. Each compiles against the ones before it only. |
| Unit tests of the core | xUnit (JUnit 5); one concept per test; FIRST | Adopt | `core/src/test` |
| The stand-in owner | xUnit test double, a Fake | Adopt | `StandInOwner` is a working owner with no player behind it |
| The headless checks | System test (ISTQB): the built plugin in a real server | Adapt | The harness is the spike's own (`Check`, `SpikeRun`, `Arena`), because the public APIs offer none that ticks a server with nobody online. Glossary: a "check" is a system test case. |
| Check harness in both spikes | No duplication | Deviate | Two copies kept. [Decision 2](decisions/0002-check-harness-copied-in-both-spikes.md) |
| Known failures | Expected failure, strict (as pytest's `xfail(strict=True)`): an unexpected pass also fails | Adopt | `expected-results.tsv` in each spike, judged by `spikes/check_results.py` |
| Manual test cases | Acceptance test (ISTQB); a test plan with case ids, steps, expected result, result, build | Adopt | `docs/manualTest_<name>.md` |
| Continuous integration | CI: every change built and tested by a machine | Adapt | Build, unit tests and script tests in GitHub Actions. Server checks run on a workstation. [Decision 3](decisions/0003-server-checks-stay-out-of-ci.md) |
| Decisions | Architecture decision record (Nygard; MADR) | Adopt | `docs/decisions/` |
| Review of the work | Maker-checker (Azure orchestration patterns): the checker is not the maker | Adopt | On 2026-12-04 a second model family reviewed `main` with the brief to prove the claims wrong. Its 22 findings, and the 14 points of a second pass on the fixes alone, were each checked against the code before any change: the spike README, "Adversarial review". |
| Errands | Strategy (Gang of Four) | Adopt | `Errand` is the strategy; a companion holds one at a time |
| A scripted check | Template Method (Gang of Four) | Adopt | `ScriptedCompanionCheck.tick` is the template; `observe` is the step a check fills in |
| The recipe book | Singleton (Gang of Four), which the foundation says to avoid | Deviate, open | `RecipeBook.ofServer()` is a lazy static. Not fixed in this round: it is read-only server data, built once. To be passed in when the errands move behind a port (decision 1's revisit). |
| Hunger | The game's own rule for a player, read from its source | Adopt | Constants named for their source in `HungerRules`. Hallonia's own three rules are marked as its own beside the code. |
| How closely a companion copies a player's rules | AI level of detail, chosen by what the player notices (Sunshine-Hill, *Game AI Pro*, chapter 14, 2013) | Adapt | Copy a player rule only where a watcher would notice or fairness needs it. [Decision 4](decisions/0004-mechanics-fidelity-by-what-a-player-sees.md) |
| Asking before a block is used, broken or planted | Bukkit's cancellable events of a player (`PlayerInteractEvent`, `BlockBreakEvent`, `BlockPlaceEvent`) | Adopt | Raised in the owner's name, as protection plugins listen to a player's; the break in a marked class (mcMMO's practice). `ProtectedPlaces`, [decision 14](decisions/0014-other-plugins-are-asked-in-the-owners-name.md), Proposed |
| The event for a block changed by a non-player | `EntityChangeBlockEvent`, which the server raises for a villager | Deviate | No longer raised for a companion: GriefPrevention and Towny ignore it, and WorldGuard judges it by where the body stands. [Decision 14](decisions/0014-other-plugins-are-asked-in-the-owners-name.md) |
| Raising a player's events ourselves | The server's public API | Deviate | Paper marks their constructors internal, and there is no public way to ask without the player acting. One unit holds them, `AskedPlaces`. [Decision 14](decisions/0014-other-plugins-are-asked-in-the-owners-name.md) |
| What the game refuses the owner before any event | The game's own rules: spawn protection and game mode | Adopt | Read with the public API and copied, as there is no public question for them; a condition the API does not show is a no. `GameLimits`, [decision 14](decisions/0014-other-plugins-are-asked-in-the-owners-name.md) |
| Doors and fence gates on the way | The game's `InteractWithDoor`, by which villagers open and close doors | Adapt | Gates are added, copper doors left out, and the owner's right click is asked for in place of `EntityInteractEvent`, which protection plugins do not judge for a mannequin. [Design](doors-and-gates-design.md) |
| An owner who cannot be asked | Fail-safe defaults (Saltzer and Schroeder) | Adopt | The answer is no: `ProtectedPlaces.canBeAskedAbout` |
| Proof that a companion's record is saved | The server's public API | Deviate | The API tells neither that a save failed nor what a player's file holds, so the file is read. [Decision 12](decisions/0012-the-games-player-file-is-read-for-a-mark.md), Confirmed (the owner, 2026-12-28) |
| Class size and duplication | Single responsibility; no duplication; rule of three | Adopt | The four large classes were split and the copied rules joined on 2026-12-04 |
| Notes on platform differences | None found. Searched: Javadoc custom tags, ADRs, porting guides. | Bespoke, recorded | `@platform.*` tags beside the code, collected by `spikes/platform_notes.py`, which fails on a malformed or one-sided tag |
| Check ids across platforms | One id for one claim (test case identity, ISTQB) | Adopt where the claim is the same | 23 ids are shared. Where the route differs by platform the claim differs, and so does the id. The NeoForge README has the table. |
| Minecraft version of the two spikes | One pinned version | Adopt | Both run 26.3 since 2026-12-04. The NeoForge spike moved from 26.1.2 with no change in any result; what it took is in its README. |

## Definition of done, for this code

The owner's definition of done for any design, applied to the spikes. Items about agents and models do not apply: the spikes have no model in them.

| Item | State |
|---|---|
| Clean code foundation applied | The 2026-12-04 review and the two rounds of fixes. Open: ports in plain types (decision 1), the recipe book singleton. |
| Standards alignment table present; every Deviate has a decision record | This page. One Deviate is marked open and has no record yet: the recipe book singleton. |
| Invariants enforced in code, not in comments | Operator rights only on a local server; a refused hand-over moves nothing; the core cannot import a game class |
| Tests: unit tests for fixed logic | 280 core unit tests; 82 script tests; 119 and 35 headless checks |
| Measures named, with where the data comes from | Share of production lines in core (count the two source folders); headless results against `expected-results.tsv`; V2 manual cases run, of 127 (the body plan has 71 more live cases) |
| Change authority on outward-facing steps | A merge into `main` needs the owner's say each time |
| Total cost of ownership: what will need rework | The port types, when NeoForge V2 is built. The check harness, when the product's own is started. Both are recorded. |
