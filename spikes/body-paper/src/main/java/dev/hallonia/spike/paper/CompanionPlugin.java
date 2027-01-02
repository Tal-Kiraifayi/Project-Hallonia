package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.EarlierBuild;
import dev.hallonia.spike.core.EarlierDataFolder;
import dev.hallonia.spike.core.BedMarks;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.KnownError;
import dev.hallonia.spike.core.StartMode;
import dev.hallonia.spike.core.TickParts;
import dev.hallonia.spike.core.loop.LoopSettings;
import dev.hallonia.spike.paper.body.BodyEntry;
import dev.hallonia.spike.paper.body.FarmlandRule;
import dev.hallonia.spike.paper.body.SavedBodies;
import dev.hallonia.spike.paper.body.SummonRefusal;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.fight.ShieldRule;
import dev.hallonia.spike.paper.home.BedMarkUpkeep;
import dev.hallonia.spike.paper.home.WorldBeds;
import java.nio.file.Path;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * The plugin a server owner installs, through the public Paper API only. It gives each player who joins a companion,
 * and by itself sets no difficulty and gives nobody a right (docs/design/normal-start.md). What it does change as it
 * starts is Hallonia's own: it takes back the rights a demo recorded and left, and clears away tagged bodies that came
 * back from a save and bed marks a stop left. Started with {@code -Dhallonia.spike.mode=demo} it is the demo of the
 * project's own test servers, which prepares the server for its testers ({@link StartMode}). With any other value it
 * does nothing. The checks are not in this plugin: their JAR starts with a class that extends this one and adds their
 * mode.
 *
 * <p>In both modes the owners' records are live ({@link RecordUse#LIVE}), in every world and with no option. The AI
 * loop's endpoint opens here only in the demo, and in a normal start only if the plugin's settings file switches it on
 * ({@code ai-loop.enabled}); the settings are read once, and it closes when the plugin stops ({@link AiLoop}). The
 * decision log, which the Book of Life is drawn from, is kept in every start.
 * The plugin does not run beside the earlier test build {@code HalloniaBodySpike} ({@link EarlierBuild}).
 *
 * @platform.paper start-mode: System.getProperty, read once as the plugin is enabled; with none the normal start.
 *     Tested by normal_start_check.py in server run 188 (GitHub run 53145179547 at 45427a29), five of five starts.
 * @platform.neoforge start-mode: Not built: the mod still does nothing without the property (SpikeMod).
 * @platform.paper per-tick: A scheduler task that runs every tick drives the companions.
 * @platform.paper scan-turn: Bukkit#getCurrentTick, the server's own tick for all worlds, gives the turns at the scan
 *     for a bed (core SearchTurns); a world's time can stand still. Unit tested in core, with a tick the test sets.
 * @platform.neoforge scan-turn: MinecraftServer.getTickCount(). Not built.
 * @platform.paper way-turn: Bukkit#getCurrentTick again, one number for all worlds, gives the turns at the search for a
 *     way (core WayTurns, from the same BedMarks): five start on a tick. Unit tested in core, with a tick the test
 *     sets; the server check follow_six_asking_together_five_start_the_sixth_next_tick passed five of five (Tested,
 *     run 104).
 */
public class CompanionPlugin extends JavaPlugin {
    private static final String MODE_PROPERTY = "hallonia.spike.mode";
    private DemoMode demo;
    /** The ids of the companion bodies made on this server: one set, handed to the maker and to the entry rule. */
    private final HeldBodies heldBodies = new HeldBodies();
    private final WorldBeds worldBeds = new WorldBeds();
    /** The beds companions have marked and not given back: one set, handed to the maker and told of each chunk. */
    private final BedMarks bedMarks = new BedMarks(worldBeds, Bukkit::getCurrentTick);
    private final BedMarkUpkeep bedMarkUpkeep = new BedMarkUpkeep(bedMarks, worldBeds);
    /** What the rule for saved bodies has said since the plugin started, for the checks to read. */
    private final List<String> savedBodyLines = new ArrayList<>();
    private final SavedBodies savedBodies = new SavedBodies(heldBodies, line -> {
        savedBodyLines.add(line);
        getLogger().warning("HALLONIA|saved body|" + line);
    });
    /** What starting the AI loop left: the decision log, and the running loop or none. */
    private AiLoop.Started aiLoop = AiLoop.Started.notYet();

    @Override
    public final void onEnable() {
        sayWhichBuild();
        Optional<String> refused = EarlierBuild.refusal(name -> Bukkit.getPluginManager().getPlugin(name) != null,
                EarlierBuild.pluginsFolderOf(getDataFolder().toPath()));
        if (refused.isPresent()) {
            getLogger().severe(refused.get());
            getLogger().severe(KnownError.EARLIER_BUILD.line());
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        // Only now: what an earlier test build saved in its folder is moved to this plugin's, and its plugin is not there.
        EarlierDataFolder.moveTo(getDataFolder().toPath(), DemoMode.RIGHTS_RECORD, getLogger()::info);
        String asked = System.getProperty(MODE_PROPERTY);
        StartMode.of(asked).ifPresentOrElse(this::startOrSayWhyNot, () -> startInAnotherMode(asked));
    }

    /** The plugin's version ends in the commit it was built from. The checks' plugin says more. */
    void sayWhichBuild() {
        getLogger().info("HALLONIA|build|" + getPluginMeta().getVersion());
    }

    /** The flag was given a value that is neither start: nothing starts. The checks' plugin knows one more. */
    void startInAnotherMode(String asked) {
        getLogger().severe("HALLONIA|not started: -D" + MODE_PROPERTY + " was \"" + asked + "\". Leave it out for the"
                + " normal start; " + otherModes() + ". Nothing in any world was touched.");
        getLogger().severe(KnownError.START_MODE.line());
        Bukkit.getPluginManager().disablePlugin(this);
    }

    /** What the line above says of the flag's values. */
    String otherModes() {
        return "\"demo\" is for the project's own test servers";
    }

    /** Takes back what a stop left in the folder, unless the folder or its record is a link (one line says so). */
    private void takeBackRightsIn(Path folder) {
        if (EarlierDataFolder.mayBeReplayed(folder, DemoMode.RIGHTS_RECORD, getLogger()::info)) {
            DemoMode.takeBackRightsLeftFromAStop(this, folder);
        }
    }

    /**
     * What a start that throws is told as; the server then logs its stack trace, and stops the plugin. An {@link Error}
     * too: a server of another version throws one where it does not have a method.
     */
    private void startOrSayWhyNot(StartMode mode) {
        try {
            startCompanions(mode);
        } catch (RuntimeException | Error threw) {
            getLogger().severe(KnownError.unknownLine("starting the plugin", threw));
            throw threw;
        }
    }

    private void startCompanions(StartMode mode) {
        Path recordFolder = getDataFolder().toPath();
        // First, before anything that can fail: a settings file that refers to itself makes getConfig() throw.
        takeBackRightsIn(recordFolder);
        EarlierDataFolder.leftBehind(recordFolder, DemoMode.RIGHTS_RECORD, getLogger()::info)
                .ifPresent(this::takeBackRightsIn);
        startAiLoop(mode);
        registerBodyRules();
        giveBedsBack();
        Bukkit.getPluginManager().registerEvents(new RecipeBook.Reloads(), this);
        RecordUse use = RecordUse.LIVE;
        demo = DemoMode.withSettingsFile(this, heldBodies, bedMarks, aiLoop.companions(), getConfig(),
                getLogger()::warning, InstantSource.system(), recordFolder, use, mode);
        demo.start();
        getLogger().info("HALLONIA|demo|records|in use: " + use);
        companionsStarted(demo);
        getCommand("companion").setExecutor(demo.command());
        Bukkit.getPluginManager().registerEvents(new ShieldRule(demo::noteBlocked), this);
        Bukkit.getScheduler().runTaskTimer(this, demo::tick, 1L, 1L);
        if (mode == StartMode.NORMAL) {
            getLogger().info("HALLONIA|normal start: no difficulty was set and joining makes nobody an operator");
        }
        getLogger().info(DemoMode.readyLine(demo.settings()));
        getLogger().info(DemoMode.secondLoginLine(demo.settings()));
        Bukkit.getWorlds().forEach(world ->
                getLogger().info("HALLONIA|demo|difficulty|" + world.getName() + "|" + world.getDifficulty()));
    }

    /** For the checks' plugin: the companions' listeners are registered, and their tick is not scheduled yet. */
    void companionsStarted(DemoMode started) {
    }

    /** Each on its own: a companion that cannot be ended leaves no bed marked. */
    @Override
    public final void onDisable() {
        TickParts parts = new TickParts();
        parts.run(() -> {
            if (demo != null) {
                demo.removeAll();
            }
        });
        // The worlds are saved after the plugins are stopped, so what is given back here is saved.
        parts.run(bedMarks::giveAllBack);
        parts.run(aiLoop::stop);
        parts.finish();
    }

    /**
     * The one start of the loop: the plugin hands in its configuration and the defaults of its start;
     * {@link AiLoop#start} does the rest.
     */
    final void startAiLoop(StartMode mode) {
        aiLoop = startLoop(this, getConfig(), mode, getDataFolder().toPath());
    }

    /**
     * The one start of the loop for a mode, which the plugin's start-up and the checks of a normal start both go through:
     * the mode gives the defaults ({@link LoopSettings#startingFrom}).
     */
    static AiLoop.Started startLoop(JavaPlugin plugin, org.bukkit.configuration.Configuration settings, StartMode mode,
                                    Path dataFolder) {
        return AiLoop.start(plugin, settings, LoopSettings.startingFrom(mode), dataFolder);
    }

    /**
     * In every mode: a mannequin with the companion's tag enters only if its id is held ({@link BodyEntry}), and one
     * that came back from a save is removed and logged ({@link SavedBodies}). A command that would summon one is
     * refused before it runs, with a line ({@link SummonRefusal}). A companion's body tramples no farmland
     * ({@link FarmlandRule}).
     */
    final void registerBodyRules() {
        Bukkit.getPluginManager().registerEvents(new BodyEntry(heldBodies), this);
        Bukkit.getPluginManager().registerEvents(savedBodies, this);
        Bukkit.getPluginManager().registerEvents(new SummonRefusal(), this);
        Bukkit.getPluginManager().registerEvents(new FarmlandRule(), this);
        savedBodies.atStart(Bukkit.getWorlds());
    }

    /**
     * In every mode: a bed a companion marked is given back as its chunk unloads, and one that a hard stop left marked
     * as its chunk loads, or now if it is loaded already ({@link BedMarkUpkeep}).
     */
    final void giveBedsBack() {
        Bukkit.getPluginManager().registerEvents(bedMarkUpkeep, this);
        bedMarkUpkeep.atStart(Bukkit.getWorlds());
    }

    /** The AI loop as the plugin started it, or null. The checks read its settings and its core here. */
    final AiLoop aiLoop() {
        return aiLoop.running().orElse(null);
    }

    /** The plugin's one set of held body ids. The checks hand it to what they make. */
    final HeldBodies heldBodies() {
        return heldBodies;
    }

    /** The plugin's one set of marked beds. The checks hand it to what they make. */
    final BedMarks bedMarks() {
        return bedMarks;
    }

    /** The blocks and records under {@link #bedMarks}; a check stages with it what a hard stop leaves. */
    final WorldBeds worldBeds() {
        return worldBeds;
    }

    final BedMarkUpkeep bedMarkUpkeep() {
        return bedMarkUpkeep;
    }

    final SavedBodies savedBodies() {
        return savedBodies;
    }

    final List<String> savedBodyLines() {
        return savedBodyLines;
    }
}
