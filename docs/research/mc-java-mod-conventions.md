# Minecraft: Java Edition plugin and mod conventions

The established conventions for building Paper plugins and NeoForge mods, how projects share one core across platforms, and the general norms around them. Then a comparison with what Hallonia does today.

- **Purpose:** contributors and their AI sessions follow the platform norms by default, and record a reason where Hallonia differs (comply or explain, [standards alignment](../standards-alignment.md)).
- **Read on:** 2026-12-06, against Minecraft 26.3, Paper 26.3 and NeoForge 26.3. Repository state compared: `main` at `4f8470c`.
- **Status:** a reference, not a decision. Nothing here changes a requirement. Gaps are reported, not fixed.
- **Marks:** each finding carries **V** (Verified: read on the primary page or repository file on the date above), **NV** (Not verified) or **C** (Conflicting sources). The number in brackets is the source in [section 8](#8-sources).
- **Method:** official documentation and the projects' own repositories only, read on the date above. Where a rendered docs site would not load, its source repository was read instead (the docs sites are built from them). Everything is paraphrased; no code is reproduced.

## 1. Summary: the norms that matter most

1. **Java 25 and year-based versions.** Minecraft numbers releases year.release.patch since 26.1 (26.1, 26.1.2, 26.3). Every release from 26.1 needs Java 25; 1.20.5 to 1.21.11 needed Java 21. [40][41] V
2. **No more obfuscation.** Mojang stopped obfuscating Java Edition after 1.21.11. Mojang's own names are the names everywhere: Paper runs Mojang-mapped, NeoForge no longer needs Parchment for parameter names, and Fabric retired Yarn and Intermediary. Reobfuscated (Spigot-mapped) plugins do not load on Paper 26.1 and later. [3][17][42][43] V
3. **Paper: public API first.** Build against `paper-api` with Gradle (Kotlin DSL) and a Java 25 toolchain. Server internals are "not guaranteed to be stable"; when needed, use paperweight-userdev, not reflection. [1][3][4] V
4. **Paper: plugin.yml is the established format; paper-plugin.yml is marked Experimental.** Choose paper-plugin.yml only for what it adds (bootstrapper, loader, classloader isolation). [5][6] V
5. **Paper: Brigadier commands through the lifecycle API** (`LifecycleEvents.COMMANDS`) are "the new Paper way"; plugin.yml `commands:` with a `CommandExecutor` is "the old way", still documented, not deprecated. [8][9] V
6. **Main thread for world and entity work; async for I/O.** Never block or sleep the main thread. On Folia, every world or entity touch goes through the region, entity, global or async scheduler; these schedulers also work on Paper. [10][11] V
7. **Adventure components, MiniMessage for user-written text,** no legacy `§` codes. Server-side translation through `GlobalTranslator`. [13][14] V
8. **NeoForge: ModDevGradle or NeoGradle from the per-version MDK,** `META-INF/neoforge.mods.toml`, a mod id of `[a-z][a-z0-9_]{1,63}`, `DeferredRegister` for every registry entry, the mod bus for lifecycle events and `NeoForge.EVENT_BUS` for game events. [20][21][22][23] V
9. **NeoForge: respect physical and logical sides.** Game logic only where `level.isClientSide()` is false; client-only code behind a `@Mod(dist = Dist.CLIENT)` entry point; test on a dedicated server. [24] V
10. **One core, thin adapters.** Multi-platform projects keep the shared logic in a `common` module that knows nothing of any loader, and reach platform code through interfaces (the Java `ServiceLoader` in MultiLoader-Template, platform bootstrap interfaces in LuckPerms and spark, `@ExpectPlatform` in Architectury). Projects that span Paper and mod loaders keep that core free of Minecraft classes, because Paper has no vanilla-only layer they share. [35][36][37][38] V
11. **Never imply official status.** No Mojang code or assets in what you ship; Minecraft may be a secondary name only; the "not an official Minecraft product, not approved by or associated with Mojang or Microsoft" disclaimer goes prominently on the product and its listings. [44][45] V
12. **Proof:** unit tests for logic without the game; MockBukkit for Paper (branch per Minecraft version); the vanilla GameTest framework through NeoForge's `gameTestServer` run. CI on the official templates is: validate the Gradle wrapper, set up Java 25, `./gradlew build`. [31][56][47][48] V

## 2. Paper plugins

### 2.1 Build and project layout

- Gradle with the Kotlin DSL is the documented path; Maven is labelled discouraged. [1] V
- Toolchain `JavaLanguageVersion.of(25)`. The Paper README and the test plugin agree. Paper's own version is 26.3, channel stable. [1][2][16] V
- API dependency: `compileOnly` on `io.papermc.paper:paper-api` from `repo.papermc.io/repository/maven-public/`. Since 26.1 the version is written `26.3.build.<n>` (a pinned build, for example `26.3.build.272-stable`, or `26.3.build.+`). Before 26.1 it was `<mc>-R0.1-SNAPSHOT`. [1] V
- **paperweight-userdev** (`io.papermc.paperweight.userdev`) is for plugins that need server internals. `paperweight.paperDevBundle(...)` replaces the `paper-api` dependency. Only the latest plugin version is supported: v2.0.0-beta.24 (released 2026-09-25). [3][4] V
- Paper has run Mojang-mapped since 1.20.5. From 26.1 reobfuscation is gone: the docs say reobfuscated plugins will not work from 26.1, and the Mojang-mapped output (`MOJANG_PRODUCTION`) is the only one. A plugin with no declared mappings namespace is assumed Mojang-mapped if it is a Paper plugin. [3][17] V
- The jar manifest attribute `paperweight-mappings-namespace` is written by paperweight (`mojang` for the userdev jar). It is in paperweight's source, not in the docs. [18] V
- **Dev server:** the run-task plugins (`xyz.jpenilla.run-paper`, task `runServer`), latest v3.1.0. [1][19] V
- **Conflicting:** the official `paperweight-test-plugin` repository pins userdev beta.21 and the 26.1.2 dev bundle; the docs pin beta.24 and 26.3. The example repository lags; follow the docs. [2][3] C

### 2.2 plugin.yml and paper-plugin.yml

- plugin.yml needs `name`, `version` and `main`. `api-version` takes 1.13 up to 26.3; without it the plugin loads as legacy, with a warning. `load` is `STARTUP` or `POSTWORLD` (default). `libraries` lists Maven Central coordinates, so they need not be shaded. Soft dependencies: `softdepend`, `loadbefore`. [6] V
- paper-plugin.yml adds a **bootstrapper** (runs before the server starts) and a **loader** (builds the plugin's classpath). Dependencies are split into `bootstrap` and `server`, each with `load` (BEFORE, AFTER, OMIT), `required` and `join-classpath`. It has no `commands` field: commands go through Brigadier. Plugins cannot see each other's classes unless they depend on each other or join the classpath. Cycles stop the server. [5] V
- The paper-plugin.yml page is marked **Experimental** and "subject to change"; it is not a drop-in replacement, and both files may sit in one jar. The page gives no rule for choosing. [5] V

### 2.3 Events

- A listener implements `Listener`; handlers are `@EventHandler` methods with one event parameter, registered with `registerEvents` in `onEnable`. [7] V
- Priority order LOWEST, LOW, NORMAL, HIGH, HIGHEST, MONITOR: later runs have the last say. MONITOR observes and must not change the event. `ignoreCancelled = true` skips events already cancelled. [7] V
- Some events are async (for example `AsyncChatEvent`); calling the Bukkit API from them is unsafe, so hand work to the scheduler. Keep listeners on hot events (movement) light and return early. [10][12] V

### 2.4 Scheduler, main thread and Folia

- Sync tasks run on the main thread; most of the Bukkit API is unsafe from async tasks. Use async for web, file and database work. Never `Thread.sleep` on the main thread. Durations in ticks stretch when TPS falls. [10][11] V
- `BukkitScheduler` (`Server#getScheduler()`) is the non-Folia scheduler. The `EntityScheduler` (`Entity#getScheduler()`) ties a task to an entity, drops it when the entity is removed, and needs a delay of at least one tick. [10] V
- **Folia** (regionized threading): declare `folia-supported: true` (the docs say this alone is "not nearly enough"), then route all work through `GlobalRegionScheduler` (no region), `RegionScheduler` (a location, not entities), `EntityScheduler` (follows the entity between regions) and `AsyncScheduler`. These schedulers also exist on Paper, so code written for them runs on both. Detect Folia with `ServerBuildInfo...isBrandCompatible(...)`. [11] V

### 2.5 Commands

- Paper's command system is Brigadier. Register in `LifecycleEvents.COMMANDS` through the `Commands` registrar; registrations survive reload. The preferred place is the bootstrapper (paper-plugin.yml); without one, `getLifecycleManager()` in `onEnable`. `BasicCommand` exists for simple string-argument commands. [8] V
- The comparison page calls Brigadier "the new Paper way" and plugin.yml commands "the old way"; neither is marked deprecated or experimental. [9] V
- Same shape as NeoForge: vanilla commands are Brigadier on both platforms (NeoForge registers through `RegisterCommandsEvent`). NV (the NeoForge commands page was not read)

### 2.6 Configuration, permissions and stored data

- **Config:** `saveDefaultConfig()` copies the bundled `config.yml` once; `getConfig()` reads it. Other YAML files through `YamlConfiguration`; load and save them off the main thread. Configurate (Sponge's library, used inside Paper) is named as the richer option. [15] V
- **Permissions:** declared in plugin.yml under `permissions:` with `description`, `default` (op, notop, true, false) and `children`. Commands may carry a `permission`; players see only commands they may use. The server's own nodes are dotted and namespace-first (`minecraft.command.<name>`). [6][27] V. A written rule for plugins (`<plugin>.<node>`) was not found; it is inferred. NV. How paper-plugin.yml declares permissions was not found. NV
- **Persistent data container (PDC):** custom data on items, entities, chunks, worlds, block entities and more, without server internals. Keys are `NamespacedKey`, preferably built from the plugin instance; reuse the key objects. Data is not copied between holders. [28] V

### 2.7 Text and logging

- Paper implements Adventure natively. Components are immutable trees. **MiniMessage** is bundled and recommended for text users write (commands, config). Legacy `§` codes are on deprecated methods and Mojang has said client support for them will go. [13] V
- **Localisation:** translatable components are resolved on the server through `GlobalTranslator`, with a `TranslationStore` of `ResourceBundle`s per locale. [14] V
- **Logging:** `getLogger()` is `java.util.logging`; Paper adds `getComponentLogger()` and `getSLF4JLogger()` (the Log4J getter is deprecated). The debugging page uses the SLF4J logger, not `System.out`. [29][30] V

### 2.8 Testing and publishing

- **MockBukkit** (MIT, active) has one branch per Minecraft version; the default is `minecraft/v26.3`, artifact `org.mockbukkit.mockbukkit:mockbukkit-v26.3`. Its README says that line targets Paper API 26.2 while its example uses `v26.3-SNAPSHOT`. [31] C
- No Paper page names an integration-test convention. A real server started by run-paper is the available route. NV
- **Hangar:** the Gradle plugin `io.papermc.hangar-publish-plugin`; versions with a hyphen go to a Snapshot channel; never put development builds in Release; the API key lives in a CI secret. [32] V
- **Hangar rules:** a unique name with no platform name, version or tagline, and nothing implying an official PaperMC project. Forbidden: obfuscated code, paywalled features, ads, plain re-uploads, offline-mode projects, built-in special access or operator rights for chosen users, download links that earn money or need a login. [33] V
- **Modrinth rules:** accurate licence, environment and tags; dependencies listed per version; the title is the name only; AI use disclosed. Its upload API takes `loaders`, `game_versions` and `version_type`. The exact loader ids for Paper were not found. [34][46] V / NV for the loader ids

### 2.9 Performance and internals

- Internals may change at any time and get no support from PaperMC. Since 1.20.5 CraftBukkit is not relocated into a versioned package, so reading the version from package names no longer works. [4] V
- spark is bundled since 1.21 and is the preferred profiler; Timings is off and deprecated. [12][49] V

## 3. NeoForge mods

### 3.1 Build and metadata

- The MDK is now per Minecraft version in the NeoForgeMDKs organisation: `MDK-<mc>-ModDevGradle` and `MDK-<mc>-NeoGradle`. Getting Started asks you to pick one; no page names a default. [20][21] V
- The 26.3 ModDevGradle MDK pins `net.neoforged.moddev` 2.0.149 and a Java 25 toolchain. NeoGradle's 26.3 MDK pins 7.1.39. 26.1 needs Java 25 and Gradle 9.1 or newer. [20][39] V
- ModDevGradle run types: `client`, `server` (with `--nogui`), `gameTestServer`, and `data` (client data, output to `src/generated/resources`, which is added to the main source set). [20][22] V
- Parchment is optional from 26.1: Mojang's names now include parameter names. [39] V
- **Metadata** is `META-INF/neoforge.mods.toml` (renamed from `mods.toml` at NeoForge 20.5 for Minecraft 1.20.5; a jar without it is skipped). The MDK fills a template under `src/main/templates` from `gradle.properties`. [23] V for the file; NV for the version of the rename (seen in a search result only)
- Required: top-level `license` (an SPDX id is suggested; the MDK default is "All Rights Reserved"), and `modId`, `version`, `displayName`, `description`. Dependencies: `type` required, optional, incompatible or discouraged; `side` BOTH, CLIENT or SERVER; `ordering`; `versionRange` in Maven range syntax; an optional `reason`. [23] V
- **Mod id:** lowercase letters, digits and underscores, 2 to 64 characters (`[a-z][a-z0-9_]{1,63}`), matching the `@Mod` constant. The group id should match the base package; the package is named after the mod id. [20][23] V

### 3.2 Registries, events and sides

- **DeferredRegister** over raw `RegisterEvent`; `register(modBus)` in the mod constructor or nothing is registered. Helpers for blocks and items (`DeferredBlock`, `DeferredItem`). Registration runs after constructors and before configs load. Datapack registries load from JSON at world load. [25][20] V
- **Two buses:** each mod gets its own mod bus, passed into the constructor; game events go to `NeoForge.EVENT_BUS`. Many mod-bus events run in parallel, so main-thread work goes through `enqueueWork`. `@EventBusSubscriber` takes `modid` and `value` (the side); bus routing is automatic now, by whether the event is an `IModBusEvent`. The version in which the `bus` parameter went was not found. [26] V / NV for the version
- Priorities HIGHEST to LOWEST; cancellable events implement `ICancellableEvent`. [26] V
- **Sides:** the physical side is the program you run (client or dedicated server); the logical side is where the logic runs. Game logic only when `level.isClientSide()` is false. `@Mod(dist = Dist.CLIENT)` for client-only entry points, `Dist.DEDICATED_SERVER` for server-only ones. Avoid static state shared by both logical sides. [24] V

### 3.3 Networking, data, config and code changes

- **Payloads:** a record implementing `CustomPacketPayload` with a `StreamCodec`, registered in `RegisterPayloadHandlersEvent` through a versioned `PayloadRegistrar`. Handlers run on the main thread by default. Limits: 1 MiB to the client, under 32 KiB to the server. How optional payloads behave with a client that lacks the mod is not on that page. [50] V / NV for optional payloads
- **Data generation:** `GatherDataEvent.Client` (may hold every provider) and `GatherDataEvent.Server` (datapack providers only); run with `runClientData` or `runServerData`. [51] V
- **Config:** `ModConfigSpec` built with a builder and registered on the mod container. **Conflicting:** the docs (26.1 branch) list STARTUP, CLIENT, COMMON and SERVER; the 26.3 MDK registers `ModConfig.Type.LOCAL`, and FancyModLoader `main` has LOCAL, CLIENT, SYNCED and STARTUP. Check the enum of the target version before writing config code. [52][20][53] C
- **Stored data:** data attachments on entities, chunks, levels and block entities; data components on item stacks; `SavedData` for level-wide data. Entity attachments are not copied on death unless asked. [54] V
- **Access transformers:** `META-INF/accesstransformer.cfg` is picked up by ModDevGradle; otherwise declared in `neoforge.mods.toml`. A directive changes only the member it names. **Mixins:** a `[[mixins]]` entry naming the config file. A NeoForge statement on when to prefer one over the other was not found. [55][23] V / NV for the guidance

### 3.4 Testing, text and compatibility

- **GameTest:** tests are registered instances (JSON under `data/<ns>/test_instance`, datagen, or `RegisterGameTestsEvent`); test functions go in `BuiltInRegistries.TEST_FUNCTION`; structures are `.nbt` files. `runGameTestServer` exits with the number of failed required tests. Vanilla added entity and mob builders for tests in 26.2. [56][57] V
- **Logging:** the MDK holds a static SLF4J logger from `LogUtils.getLogger()`. The docs logging page returned 404. [20] V for the MDK
- **Localisation:** `assets/<modid>/lang/en_us.json`, keys `registry.modid.name`; missing keys fall back to `en_us`, then to the raw key. The docs say components are translated on the client, not the server. [58] V
- **Compatibility:** tags merge across datapacks; check the existing Minecraft and NeoForge tags first; use the shared `c` namespace for tags other mods would want. Use NeoForge's built-in capabilities before inventing one. Optional integrations: `compileOnly` on the other mod's API, `localRuntime` for its jar. A written norm against replacing vanilla behaviour was not found. [59][60][20] V / NV for the vanilla norm
- **Versions:** NeoForge versions carry the full Minecraft version plus a build number (`26.3.0.119`); `-beta` means breaking changes may still land. For mods, semantic versioning is suggested, in a form Maven version ranges can read. [61] V

## 4. Sharing one core across platforms

| Approach | Layout | How platform code is reached | What the shared code may depend on | Source, mark |
|---|---|---|---|---|
| MultiLoader-Template | `common`, `fabric`, `neoforge`, `build-logic` | An interface in `common` with a `ServiceLoader` helper; each loader ships an implementation and a `META-INF/services` file | Vanilla Minecraft only (compiled with NeoForm), plus Mixin as compile-only | [35] V |
| Architectury | `common`, `fabric`, `neoforge`, built with Architectury Loom | `@ExpectPlatform` static methods, rewritten at build time; an optional API of events, networking and registries | Vanilla Minecraft and the Architectury API | [36] V |
| LuckPerms | `api`, `common`, one module per platform (Bukkit, Fabric, Forge, NeoForge, Sponge, Velocity and more) | Platform bootstrap, scheduler and logger interfaces in `common`; each platform implements them | No Minecraft classes: it spans Bukkit and mod loaders | [37] V |
| spark | `spark-api`, `spark-common`, `spark-minecraft`, one module per platform including Paper and NeoForge | A `SparkPlugin` interface in common, implemented per platform | No Minecraft classes in common | [38] V |

- **What belongs in common:** game-independent rules, and (for mod-loader-only projects) code that uses vanilla classes only. Entry points, metadata files, registries and event wiring belong in thin platform modules. [35][37][38] V
- **For a project that spans Paper and NeoForge:** Paper has no vanilla-only layer that it shares with mod loaders, so the shared core holds no Minecraft classes and talks to the game through ports, as LuckPerms and spark do. [37][38] V (inferred from both projects' layouts)
- **Versioning in multi-loader templates:** MultiLoader-Template sets a mod version that starts with the Minecraft version (`26.3.0.0`) and a range `[26.3, 26.4)`; Fabric API uses `<version>+<mc>`. Neither is a written standard; Modrinth keeps Minecraft versions in a separate field and asks for semantic versioning. [35][46] V

## 5. General norms

### 5.1 Versions and Java

| Minecraft | Java | Mappings | Source, mark |
|---|---|---|---|
| 1.20.4 | 17 | Obfuscated | [41] V |
| 1.20.5 to 1.21.11 | 21 | Obfuscated; Paper Mojang-mapped at runtime from 1.20.5 | [41][4] V |
| 26.1, 26.2, 26.3, 26.4 release candidate | 25 | Not obfuscated; Mojang's names | [40][41][42] V |

### 5.2 EULA, usage guidelines and licence

Hallonia's own deeper reading is in [Epic 0: prior art and outside rules](../epic-0-prior-art-and-outside-rules.md). The points that shape any plugin or mod:

- A mod is original work without a substantial part of Mojang's code or content; Mojang decides what counts. Own-made mods may not be sold or used to make money. A mod is shipped on its own, never as a modded copy of the game. [44] V
- No Mojang code, textures, models or sounds in what is shipped. [45] V
- Nothing may suggest the work is official, approved or associated with Mojang. The disclaimer (paraphrased: not an official Minecraft product, not approved by or associated with Mojang or Microsoft) goes prominently on the product, its listing, description and website. Minecraft may be a secondary, descriptive name, never the main one. [45] V
- Servers may charge for access only at one price for all, with all enabled mods except admin tools; no pay-to-win; nothing with real-world value. [45] V
- Removing obfuscation did not change the EULA or the guidelines; the game jar now carries a licence file pointing to the EULA. [42] V
- Licences: SPDX ids in metadata are suggested by NeoForge; the NeoForge MDK and its template default to "All Rights Reserved" until changed. [23][47] V

### 5.3 Logging, text and performance

- SLF4J is the common logger: the MultiLoader-Template, the NeoForge MDK and Paper's debugging page all use it. A written "never `System.out`" rule was not found on any official page. [35][20][30] V / NV for the rule
- Lang files are JSON per locale under the mod's namespace; the default is `en_us`. NeoForge resolves translations on the client; Paper offers server-side translation through `GlobalTranslator`. [58][14] V
- **Difference that matters for server-only projects:** a client without the mod has no copy of its lang files, so a mod's translation keys show as raw keys on such a client. Paper's server-side translator avoids this; NeoForge's docs give no server-side route. V for the two statements; the consequence is inferred
- The server targets 20 ticks per second, 50 ms per tick; a tick over 50 ms falls behind. spark reports TPS and milliseconds per tick (median, 95th percentile, maximum). [10][49] V

### 5.4 CI and publishing

- Official templates build with: Gradle wrapper validation, Java 25 (Temurin), `./gradlew build` (Fabric example mod, NeoForge MDK, spark). MultiLoader-Template ships no workflow. `gradle/actions/setup-gradle` validates the wrapper by default. [47][48][38][62] V
- Publishing tools: Minotaur for Modrinth (Modrinth's own), `hangar-publish-plugin` for Hangar, CurseGradle for CurseForge, and `mod-publish-plugin` or the `mc-publish` action for several sites at once. [63][32][64] V
- CurseForge: English names without game or version names, a changelog per file, all compatible loaders tagged, no outside download links. [65] V

## 6. Where Paper and NeoForge differ

| Topic | Paper | NeoForge | Mark |
|---|---|---|---|
| Build plugin | Plain Gradle with `paper-api` (public API), or paperweight-userdev for internals | ModDevGradle or NeoGradle from the MDK | V |
| Metadata | plugin.yml (established) or paper-plugin.yml (experimental) | `neoforge.mods.toml` | V |
| Reaching game code | Public API; internals unsupported | Vanilla classes directly; access transformers and mixins to widen | V |
| Entry point | `JavaPlugin` subclass, `onEnable` | `@Mod` class with a constructor taking the mod bus, per side | V |
| Events | One bus, `@EventHandler`, LOWEST to MONITOR | Mod bus and game bus, HIGHEST to LOWEST; no MONITOR level | V |
| Threading | Main thread, plus Folia's regional schedulers | Main server thread; parallel mod-bus events use `enqueueWork` | V |
| Commands | Brigadier through the lifecycle API | Brigadier through `RegisterCommandsEvent` | V / NV |
| Stored data | Persistent data container | Data attachments, data components, `SavedData` | V |
| Config | YAML (`config.yml`), Configurate | `ModConfigSpec` (TOML), types differ by version | V / C |
| Translation | Server-side through `GlobalTranslator` | Client-side lang files | V |
| Tests | MockBukkit | GameTest | V |
| Publishing | Hangar, Modrinth | Modrinth, CurseForge | V |

## 7. Hallonia compared

Hallonia today is two spikes (`spikes/body-paper`, `spikes/body-neoforge`); nothing is a release. Each row is a convention from sections 2 to 5, what the repository does, and the gap. Disposition under comply or explain: **Adopt**, **Adapt** (tailored, with the reason), **Deviate** (needs a decision record), or **Open** (Hallonia has not decided).

| # | Convention | Hallonia today | Gap | Disposition and reason |
|---|---|---|---|---|
| 1 | Java 25 toolchain, Minecraft 26.x | Java 25 in both builds and in CI; both spikes on 26.3 (`spikes/body-paper/build.gradle.kts`, `spikes/body-neoforge/build.gradle.kts`, `.github/workflows/checks.yml`) | None | Adopt |
| 2 | Paper: Gradle Kotlin DSL, `compileOnly paper-api`, pinned build | Same; `paper-api:26.3.build.273-stable` (`spikes/body-paper/build.gradle.kts`) | None | Adopt. `compileOnly` on the API keeps requirement B-07 (public API) enforced by the compiler |
| 3 | Paper: paperweight-userdev for internals | Not used | None today. Needed only if villager-brain route 2 is chosen (`docs/v1-companion-proposal.md`, section 6.9) | Open, tied to that decision |
| 4 | Paper: run-paper for a dev server | A hand-written `headlessRun` Exec task against a server folder (`spikes/body-paper/build.gradle.kts`) | Bespoke where a vendor-named plugin exists | Adapt. The headless run sets system properties, clears old results and judges them; run-paper was not assessed for that. Record the reason or try run-paper's `runServer` |
| 5 | Paper: plugin.yml vs paper-plugin.yml | plugin.yml with `api-version: '26.3'` (`spikes/body-paper/src/main/resources/plugin.yml`) | None | Adopt. paper-plugin.yml is marked experimental |
| 6 | Paper: Brigadier commands through `LifecycleEvents.COMMANDS` | plugin.yml `commands:` and `setExecutor` (`spikes/body-paper/src/headless/java/dev/hallonia/spike/paper/SpikePlugin.java` line 53), with Hallonia's own word parsing (`Subcommand.java`, `CompanionCommand.java`) | Uses "the old way"; no typed arguments or tab completion from Brigadier; parsing is hand-written | Open. Brigadier is also NeoForge's command system, so one command tree shape could serve both adapters |
| 7 | Paper: event priorities; MONITOR observes only | `@EventHandler(priority = HIGH, ignoreCancelled = true)` in `ShieldRule.java`; the two MONITOR handlers only count blocked hits (`DemoChecks.java` line 420, `ItemUseChecks.java` line 137) | None | Adopt |
| 8 | Main thread for world and entity work; async for I/O | One `runTaskTimer` every tick drives all companions (`SpikePlugin.java`); requirement G-08 states the rule | None for Paper | Adopt |
| 9 | Folia: regional and entity schedulers | `BukkitScheduler` only; requirement G-07 says Folia is not supported in V1 (Proposed) | The global tick loop would have to become per-entity tasks for Folia. Prior art (RPP) supports Folia | Deviate, Proposed in G-07. Needs a decision record when G-07 is confirmed. Using `Entity#getScheduler()` on Paper now would keep that door open at little cost |
| 10 | Config: `config.yml` (Paper), `ModConfigSpec` (NeoForge) | None; the mode is a JVM system property (`-Dhallonia.spike.mode`) | No operator config yet; tier profiles (proposal decision 14) will need one | Open. Note the NeoForge config type names conflict between docs and 26.3 |
| 11 | Permissions declared in plugin.yml, checked with `hasPermission` | No `permissions:` block; operator-only commands check `isOp()` (`CompanionCommand.java` lines 114 and 127) | Operators cannot grant or deny through a permissions plugin; the proposal's whitelist says to build on the platform's permission system | Open. Proposal section on the whitelist already leans Adopt. NeoForge's permission API was not researched (NV) |
| 12 | PDC with `NamespacedKey`, preferably from the plugin instance | `new NamespacedKey("hallonia_spike", ...)` on item meta and a goal key (`CompanionPack.java`, `HuntCompanionGoal.java`) | Fixed string namespace instead of the plugin instance | Adapt. A fixed namespace that matches the NeoForge mod id keeps keys the same on both platforms. Record it |
| 13 | Persistent companion state (PDC on Paper, data attachments on NeoForge) | Kept in memory only (`DemoMode.java`, `docs/architecture.md` 2.1) | Companions forget everything on restart | Open, product decision |
| 14 | Adventure components; MiniMessage for user-written text; no legacy codes | `Component.text(...)` throughout; no legacy codes; no MiniMessage | None for code-written text | Adopt |
| 15 | Localisation: lang files and translation keys | English strings in the code | No translation keys. Server-only (G-03) means NeoForge's client-side lang files would show raw keys to unmodded clients | Open. A server-side translation route is needed on NeoForge; on Paper, `GlobalTranslator` is the convention |
| 16 | Logging through the platform's logger, SLF4J where offered | Paper: `getLogger()` (java.util.logging) with `SPIKE|` lines that scripts read; NeoForge: `LogUtils` (SLF4J) | Two logger APIs; the core has none | Adapt. The `SPIKE|` line format is a machine contract for the check scripts. Paper's `getSLF4JLogger()` would give one API on both sides |
| 17 | Unit tests for logic without the game | JUnit 5 in `spikes/body-paper/core/src/test` (280 tests); `core` compiles with no game classes | None | Adopt |
| 18 | Paper tests with MockBukkit | Not used; a headless real-server harness of Hallonia's own (`spikes/body-paper/src/headless`) | No fast in-process Paper tests | Adapt, recorded in [standards alignment](../standards-alignment.md) and [decision 3](../decisions/0003-server-checks-stay-out-of-ci.md). MockBukkit lags the newest Paper API (README says 26.2 for the 26.3 line), and Hallonia's checks need real ticking |
| 19 | NeoForge tests with GameTest and `gameTestServer` | Not used; a server run with Hallonia's own harness (`spikes/body-neoforge/src/main/java/dev/hallonia/spike/SpikeRun.java`) | Not using the vendor's test runner, whose exit code is the failure count and which CI could run | Open. GameTest might let NeoForge checks run in CI, which decision 3 rules out today; worth a spike |
| 20 | NeoForge: ModDevGradle from the 26.3 MDK | `net.neoforged.moddev` 2.0.148, NeoForge 26.3.0.119 (`spikes/body-neoforge/build.gradle.kts`, `gradle.properties`) | One patch behind the MDK pin (2.0.149) | Adopt |
| 21 | `neoforge.mods.toml`: SPDX licence | `license = "All Rights Reserved"` (`spikes/body-neoforge/src/main/resources/META-INF/neoforge.mods.toml`) while the repository is MIT (`LICENSE`) | The MDK default was left in and contradicts the licence | Adopt the convention: should read `MIT` |
| 22 | Mod id rules; package named after the mod id | `hallonia_spike`; package `dev.hallonia.spike` | Valid. The product id is still to be chosen | Adopt |
| 23 | `@Mod(dist = ...)` per side; logic on the logical server | `@Mod(..., dist = Dist.DEDICATED_SERVER)` (`SpikeMod.java`) | The mod does not load on the integrated server of a single-player or LAN game | Open: is single-player in scope? Requirement G-03 says server-only |
| 24 | Server-only mods: keep unmodded clients able to join | No registry entries, no payloads (requirement G-04); `side = "SERVER"` on dependencies | The metadata setting that stops clients flagging a server-only mod as missing was not researched | Adopt; check the metadata field (NV) |
| 25 | Two buses: lifecycle on the mod bus, game events on `NeoForge.EVENT_BUS` | Exactly that, through `addListener` (`SpikeMod.java`) | None | Adopt |
| 26 | `DeferredRegister` for registry entries | None registered (G-04) | None | Adopt (nothing to register) |
| 27 | Access transformers or mixins only when needed | Neither used; the proposal names an access transformer for villager-brain route 2 | None today | Open, tied to the same decision as row 3 |
| 28 | Shared core: a common module with no loader code, platform code behind interfaces | `core` is a Gradle subproject inside the Paper build (`spikes/body-paper/settings.gradle.kts`), free of game classes; the NeoForge spike does not use it; port types still carry Paper types ([decision 1](../decisions/0001-core-module-now-port-types-later.md)) | No root multi-project; NeoForge cannot consume `core`; ports not yet in plain types | Adapt, staged and recorded in decision 1. Matches the LuckPerms and spark shape (Minecraft-free core), not MultiLoader's (vanilla-aware common), which is right for a Paper plus NeoForge pair |
| 29 | Platform differences isolated in adapter modules | `@platform.*` tags beside the code, collected by `spikes/platform_notes.py` | No equivalent found in the projects read; theirs is the module boundary alone | Bespoke, recorded in standards alignment. Still no published equivalent found |
| 30 | Version: semantic version, Minecraft version separate or as a range | `0.0.1+<commit>` in plugin.yml; `0.0.1` in mods.toml; dependency range `[26.3,26.4)` | None; build metadata after `+` is valid semver | Adopt |
| 31 | CI: wrapper validation, Java 25, `./gradlew build` | All three (`setup-gradle` validates the wrapper by default), plus pinned action SHAs and a secret scan | None | Adopt |
| 32 | Publishing to Hangar and Modrinth (Paper), Modrinth and CurseForge (NeoForge) | Not set up | Nothing to publish yet. Hangar forbids built-in operator rights for chosen users: the demo makes local players operators | Open. Before any listing, keep the demo's operator grant out of a published build |
| 33 | Disclaimer and naming | README carries the not-official disclaimer; the name is Hallonia, with no Minecraft or platform name | Listings will need it too | Adopt |
| 34 | No Mojang code or assets shipped; game source not committed | Rule in `CLAUDE.md`; built-in skins are the game's own, referred to, not shipped | None | Adopt |

### The five gaps that matter most

1. **The shared core is not shared yet (row 28).** `core` sits inside the Paper build and the NeoForge spike does not use it. The established shape for a Paper plus NeoForge pair is a root build with a Minecraft-free `core` and one thin module per platform, platform code behind interfaces. Decision 1 already stages this; the revisit trigger is the NeoForge V2 build.
2. **Commands are on "the old way" (row 6).** Brigadier is the current Paper convention and also NeoForge's command system. Moving to it gives typed arguments and completion, and one command shape across both adapters.
3. **No localisation route that works for unmodded clients (row 15).** Paper translates on the server; NeoForge's documented route is client-side lang files, which unmodded clients do not have. Hallonia needs a decision before its text grows.
4. **Permissions are operator checks, not permission nodes (row 11).** Server operators expect to grant and deny through their permission plugin; the proposal already leans that way.
5. **Licence metadata contradicts the repository (row 21).** `neoforge.mods.toml` says All Rights Reserved while the repository is MIT; a listing would publish the wrong licence.

Also worth a decision soon: Folia (row 9), persistence (row 13), and whether GameTest could bring NeoForge checks into CI (row 19).

### Not verified, or conflicting

| Item | State | What was tried |
|---|---|---|
| NeoForge config types (COMMON and SERVER in the docs; LOCAL and SYNCED in the 26.3 MDK and loader source) | Conflicting | Docs page, MDK, FancyModLoader `main` |
| MockBukkit's 26.3 line: Paper API 26.2 or 26.3 | Conflicting | Its README says both |
| paperweight-test-plugin pins vs the docs | Conflicting | The example repository is behind the docs |
| Version in which `neoforge.mods.toml` replaced `mods.toml` (20.5) | Not verified | Seen in a search result; the announcement was not opened |
| Version in which `@EventBusSubscriber` lost its `bus` parameter | Not verified | Loader source read; no changelog found |
| NeoForge commands page, permission API, the metadata setting for server-only mods | Not verified | Not in the research scope that was read |
| NeoForge optional payloads with unmodded clients | Not verified | Not on the payload page |
| NeoForge guidance on access transformers versus mixins | Not verified | No page found |
| A written plugin permission naming rule | Not verified | Only the server's own nodes are documented |
| Modrinth loader ids for Paper plugins | Not verified | Not on the API page read |
| A written "no `System.out`" or "do not replace vanilla behaviour" rule | Not verified | Not found on any official page |
| A Paper integration-test convention | Not verified | No docs page |
| Paper async chunk loading guidance | Not verified | No docs page found in the index |

## 8. Sources

All read on 2026-12-06. Where a rendered page would not load, its source repository was read.

| # | Source |
|---|---|
| 1 | Paper, project setup: https://docs.papermc.io/paper/dev/project-setup |
| 2 | PaperMC, paperweight-test-plugin: https://github.com/PaperMC/paperweight-test-plugin |
| 3 | Paper, paperweight-userdev: https://docs.papermc.io/paper/dev/userdev (source: https://github.com/PaperMC/docs, `paper/dev/getting-started/userdev.md`) |
| 4 | Paper, internals: https://docs.papermc.io/paper/dev/internals |
| 5 | Paper, Paper plugins: https://docs.papermc.io/paper/dev/getting-started/paper-plugins (source: PaperMC/docs, `paper-plugins.md`) |
| 6 | Paper, plugin.yml: https://docs.papermc.io/paper/dev/plugin-yml |
| 7 | Paper, event listeners: https://docs.papermc.io/paper/dev/event-listeners |
| 8 | Paper, command registration: https://docs.papermc.io/paper/dev/command-api/basics/registration and introduction |
| 9 | Paper, Bukkit and Brigadier compared: https://docs.papermc.io/paper/dev/command-api/misc/comparison-bukkit-brigadier |
| 10 | Paper, scheduler: https://docs.papermc.io/paper/dev/scheduler |
| 11 | Paper, Folia support: https://docs.papermc.io/paper/dev/folia-support |
| 12 | Paper, how plugins work; chat events: https://docs.papermc.io/paper/dev/how-do-plugins-work, https://docs.papermc.io/paper/dev/chat-events |
| 13 | Paper, component API: https://docs.papermc.io/paper/dev/component-api/introduction |
| 14 | Paper, internationalisation: https://docs.papermc.io/paper/dev/component-api/i18n |
| 15 | Paper, plugin configurations: https://docs.papermc.io/paper/dev/plugin-configurations |
| 16 | Paper repository README and `gradle.properties`: https://github.com/PaperMC/Paper |
| 17 | Fabric, obfuscation announcement: https://fabricmc.net/2025/10/31/obfuscation.html |
| 18 | paperweight source, constants: https://github.com/PaperMC/paperweight (`paperweight-lib/.../constants/constants.kt`); releases: https://github.com/PaperMC/paperweight/releases |
| 19 | run-task: https://github.com/jpenilla/run-task |
| 20 | NeoForge MDK for 26.3: https://github.com/NeoForgeMDKs/MDK-26.3-ModDevGradle (and https://github.com/NeoForgeMDKs/MDK-26.3-NeoGradle) |
| 21 | NeoForge MDK index; Getting started: https://github.com/neoforged/MDK, https://docs.neoforged.net/docs/gettingstarted/ |
| 22 | ModDevGradle: https://github.com/neoforged/ModDevGradle |
| 23 | NeoForge, mod files: https://docs.neoforged.net/docs/gettingstarted/modfiles/ |
| 24 | NeoForge, sides: https://docs.neoforged.net/docs/concepts/sides/ |
| 25 | NeoForge, registries: https://docs.neoforged.net/docs/concepts/registries/ |
| 26 | NeoForge, events: https://docs.neoforged.net/docs/concepts/events/; FancyModLoader `EventBusSubscriber`: https://github.com/neoforged/FancyModLoader |
| 27 | Paper, permissions reference: https://docs.papermc.io/paper/reference/permissions |
| 28 | Paper, persistent data container: https://docs.papermc.io/paper/dev/pdc |
| 29 | Paper API, `Plugin.java`: https://github.com/PaperMC/Paper (`paper-api/src/main/java/org/bukkit/plugin/Plugin.java`) |
| 30 | Paper docs source, debugging and Adventure platform pages: https://github.com/PaperMC/docs |
| 31 | MockBukkit: https://github.com/MockBukkit/MockBukkit, https://docs.mockbukkit.org |
| 32 | Hangar publishing: https://docs.papermc.io/misc/hangar-publishing |
| 33 | Hangar guidelines: https://hangar.papermc.io/guidelines |
| 34 | Modrinth content rules: https://modrinth.com/legal/rules |
| 35 | MultiLoader-Template: https://github.com/jaredlll08/MultiLoader-Template |
| 36 | Architectury: https://github.com/architectury/architectury-api, https://github.com/architectury/architectury-plugin, https://github.com/architectury/architectury-docs |
| 37 | LuckPerms: https://github.com/LuckPerms/LuckPerms |
| 38 | spark: https://github.com/lucko/spark |
| 39 | NeoForge 26.1 release post: https://neoforged.net/news/26.1release/ |
| 40 | Minecraft, new version numbering: https://www.minecraft.net/en-us/article/minecraft-new-version-numbering-system |
| 41 | Mojang launcher version manifest (Java version per release): https://launchermeta.mojang.com/mc/game/version_manifest_v2.json |
| 42 | Minecraft, removing obfuscation in Java Edition: https://www.minecraft.net/en-us/article/removing-obfuscation-in-java-edition |
| 43 | Fabric docs, mappings and porting: https://github.com/FabricMC/fabric-docs |
| 44 | Minecraft EULA: https://www.minecraft.net/en-us/eula |
| 45 | Minecraft Usage Guidelines: https://www.minecraft.net/en-us/usage-guidelines |
| 46 | Modrinth API, create version: https://docs.modrinth.com/api/operations/createversion/ |
| 47 | NeoForge MDK for 26.1, CI workflow: https://github.com/NeoForgeMDKs/MDK-26.1-ModDevGradle |
| 48 | Fabric example mod, CI workflow: https://github.com/FabricMC/fabric-example-mod |
| 49 | Paper, profiling; spark docs: https://docs.papermc.io/paper/profiling, https://github.com/lucko/spark-docs |
| 50 | NeoForge, payloads: https://docs.neoforged.net/docs/networking/payload/ |
| 51 | NeoForge, resources and data generation: https://docs.neoforged.net/docs/resources/ |
| 52 | NeoForge, configuration: https://docs.neoforged.net/docs/misc/config/ |
| 53 | FancyModLoader, `ModConfig.java`: https://github.com/neoforged/FancyModLoader (`loader/src/main/java/net/neoforged/fml/config/ModConfig.java`) |
| 54 | NeoForge, data attachments: https://docs.neoforged.net/docs/datastorage/attachments/ |
| 55 | NeoForge, access transformers: https://docs.neoforged.net/docs/advanced/accesstransformers/ |
| 56 | NeoForge, game tests: https://docs.neoforged.net/docs/misc/gametest/ |
| 57 | NeoForge porting primers, 26.2 and 26.3: https://github.com/neoforged/.github (`primers/26.2`, `primers/26.3`) |
| 58 | NeoForge, internationalisation: https://docs.neoforged.net/docs/resources/client/i18n/ |
| 59 | NeoForge, tags: https://docs.neoforged.net/docs/resources/server/tags/ |
| 60 | NeoForge, capabilities: https://docs.neoforged.net/docs/inventories/capabilities/ |
| 61 | NeoForge, versioning: https://docs.neoforged.net/docs/gettingstarted/versioning/ |
| 62 | gradle/actions, setup-gradle (wrapper validation): https://github.com/gradle/actions (`docs/setup-gradle.md`) |
| 63 | Minotaur: https://github.com/modrinth/minotaur |
| 64 | mod-publish-plugin, mc-publish, CurseGradle: https://github.com/modmuss50/mod-publish-plugin, https://github.com/Kir-Antipov/mc-publish, https://github.com/matthewprenger/CurseGradle |
| 65 | CurseForge project guidelines: https://support.curseforge.com/en/support/solutions/articles/9000197279-curseforge-project-guidelines |
