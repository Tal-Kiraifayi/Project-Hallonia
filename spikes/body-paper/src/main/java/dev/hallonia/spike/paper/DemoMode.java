package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.JoinLines;
import dev.hallonia.spike.core.JoinRule;
import dev.hallonia.spike.core.KeptIdsFile;
import dev.hallonia.spike.core.Plural;
import dev.hallonia.spike.core.Standing;
import dev.hallonia.spike.core.TickGuard;
import dev.hallonia.spike.core.loop.DecisionLines;
import dev.hallonia.spike.core.VisitOperatorRights;
import java.nio.file.Path;
import java.time.InstantSource;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.Configuration;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

/**
 * The visual demo: everyone who joins gets one companion to look at. It exists because the headless checks
 * cannot say what an unmodded client draws (legs, arm swing, skin, name, pack and trade screens).
 * Constructing it changes nothing on the server; {@link #start()} wires it in.
 *
 * @platform.paper second-join: A join puts the new companion under the player's id in place of any old one, which is
 *     not taken out (read in this file, not run). {@code /companion fresh} takes the old one out first.
 * @platform.paper session-trouble: The tick runs each companion through the core's TickGuard; a companion whose tick
 *     throws is logged once and kept, and ticked again. The join and quit handlers have no containment of their own;
 *     what the server's event dispatch does with a throw there is not read here. The plugin tells an owner neither
 *     the trouble line nor the could-not-join line; they arrive with its move onto the core's session.
 * @platform.paper join-operator-rights: VisitOperatorRights gives a joining tester operator rights for the visit, only
 *     on a server that listens on this machine only, and takes them back on quit, at the stop and at the next start.
 * @platform.paper join-settings: The plugin's settings file is read at the start (CompanionSettingsFile), the
 *     kept-place minutes among them.
 * @platform.paper session-events: PlayerJoinEvent and PlayerQuitEvent handlers of this listener, a scheduler task
 *     every tick (per-tick) and the plugin's disable, which ends every companion (removeAll).
 * @platform.paper running-server: The plugin is enabled once the server exists, so the demo is made with it at hand.
 */
final class DemoMode implements Listener, CompanionRoster {
    /**
     * The name the demo gives each companion it makes, on join and on {@code /companion fresh}: defined here, where
     * companions are made, and read only by the makers. Every other part gets the name from what it holds: the companion,
     * their worker, or the name it was made with (known issue M8).
     */
    static final String COMPANION_NAME = "Ranger";
    /** The file, in the record folder, that holds the ids of the players this demo made operators. */
    static final String RIGHTS_RECORD = "operator-rights-given.txt";
    private final Plugin plugin;
    /** The plugin's one set of held body ids, which every companion this demo makes puts its bodies' ids in. */
    private final HeldBodies held;
    /** 127.0.0.0 to 127.255.255.255, written out in full: the addresses that never leave the machine. */
    private static final Pattern LOOPBACK_IPV4 = Pattern.compile("127(\\.(25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}");

    private final Map<UUID, DemoCompanion> companions = new HashMap<>();
    /**
     * Where each owner's companion stood when they left, and when they left, for the join rule to weigh when they join
     * again (the Epic 0 design, decision 38). In memory only: a restart forgets it, and the first join after one is
     * near the owner.
     */
    private final Map<UUID, JoinRule.Kept> keptPlaces = new HashMap<>();
    /**
     * The players on the server now, by id, from their join to their quit. It only finds the player for an id, so that
     * a right is given and taken back through the player object the join gave. Who holds a right the demo gave is not
     * read here: {@link #operators} answers that from its record and its memory.
     */
    private final Map<UUID, Player> playersPresent = new HashMap<>();
    /** The rule for the operator rights given for a visit, with its kept record. */
    private final VisitOperatorRights operators;
    private final TickGuard<UUID> tickGuard = new TickGuard<>(this::logTickTrouble);
    private final RequestScreens requests;
    private final CompanionCommand command;
    private final boolean testersAreOperators;
    private final LoopCompanions loop;
    private final CompanionSettings settings;
    /** The one rule of where a joining companion is aimed (decision 38), with the expiry setting and the clock. */
    private final JoinRule joinRule;

    /** A demo the AI loop is not told of: the checks' own demos, which must not become the loop's candidates. */
    DemoMode(Plugin plugin, HeldBodies held, Path recordFolder) {
        this(plugin, held, LoopCompanions.NONE, recordFolder);
    }

    /**
     * A demo that tells the AI loop of every companion it makes and ends, with the default settings and the system
     * clock. {@code recordFolder} is where it keeps the record of the operator rights it gives: the plugin's data folder
     * in play, a folder of the check's own in a check. One record serves one demo on one server: two sharing a folder
     * would take back each other's rights.
     */
    DemoMode(Plugin plugin, HeldBodies held, LoopCompanions loop, Path recordFolder) {
        this(plugin, held, loop, CompanionSettings.DEFAULTS, InstantSource.system(), recordFolder);
    }

    /**
     * As above, with the companion's settings and a clock for the time away between a quit and a join (decision 38).
     */
    DemoMode(Plugin plugin, HeldBodies held, LoopCompanions loop, CompanionSettings settings, InstantSource clock,
             Path recordFolder) {
        this.held = held;
        this.settings = settings;
        this.joinRule = new JoinRule(settings, clock);
        this.plugin = plugin;
        this.loop = loop;
        this.requests = new RequestScreens(plugin, loop);
        this.command = new CompanionCommand(this, requests, loop);
        this.testersAreOperators = listensOnThisMachineOnly(Bukkit.getIp());
        this.operators = new VisitOperatorRights(testersAreOperators, rightsRecord(recordFolder),
                new OperatorRightsById(playersPresent::get), operatorLines(plugin, Level.INFO),
                operatorLines(plugin, Level.WARNING));
    }

    /**
     * The demo the plugin's start makes: the companion's settings read from the plugin's settings file
     * ({@link CompanionSettingsFile}), each line about a refused value or an unknown key to {@code log}; its record of
     * the operator rights it gives in {@code recordFolder}.
     */
    static DemoMode withSettingsFile(Plugin plugin, HeldBodies held, LoopCompanions loop, Configuration settingsFile,
                                     Consumer<String> log, InstantSource clock, Path recordFolder) {
        return new DemoMode(plugin, held, loop, CompanionSettingsFile.read(settingsFile, log), clock, recordFolder);
    }

    /** The companion's settings this demo was made with. */
    CompanionSettings settings() {
        return settings;
    }

    /**
     * The line the plugin logs when the demo is ready, saying where a companion appears on joining; with the setting at
     * 0, that the place they stood is never used.
     */
    static String readyLine(CompanionSettings settings) {
        String start = "SPIKE|demo|ready: join and a companion appears beside you";
        if (settings.keptPlaceMinutes() == 0) {
            return start + ", never where they stood when you left (companion.kept-place-minutes is 0)";
        }
        return start + ", or where they stood when you left if that is within " + JoinRule.WITHIN_BLOCKS
                + " blocks and you left less than " + Plural.of(settings.keptPlaceMinutes(), "minute") + " ago";
    }

    /**
     * Registers the demo's listeners and makes every world peaceful. The operator rights a stop left behind are taken
     * back before there is a demo: {@link #takeBackRightsLeftFromAStop}.
     */
    void start() {
        if (!testersAreOperators) {
            plugin.getLogger().warning("SPIKE|demo|server-ip is not this machine only, so players are not made operators");
        }
        Bukkit.getPluginManager().registerEvents(requests, plugin);
        // Looking needs no monsters. The mob command raises the difficulty when a fight is wanted.
        Bukkit.getWorlds().forEach(world -> world.setDifficulty(Difficulty.PEACEFUL));
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getPluginManager().registerEvents(new PackScreens(plugin, this, requests), plugin);
        Bukkit.getPluginManager().registerEvents(new MobHunting(), plugin);
    }

    /**
     * Reconciling: every id in the record is a right the demo gave and did not take back, because the server was
     * stopped without a quit or the plugin's stop. Each is taken back, whatever the server listens on now, the player
     * online or not. The plugin's start calls this before anything else in demo mode, so that nothing which fails after
     * it can leave a right behind: it needs the record's folder, the log and the game's operator list, and no settings
     * and no demo. The plugin is enabled while the server loads its worlds, before its first tick, and a joining player
     * is only handled in a tick (MinecraftServer#loadLevel and #tickChildren in the game's source), so nobody has joined
     * yet. The rule made here finds nobody present and may give no right, and it is gone before a demo over the same
     * folder is made: one record has one owner at a time. The headless check of a hard stop calls it directly; that the
     * start calls it, and first, is shown by demo_start_check.py, which starts a server as the demo.
     */
    static void takeBackRightsLeftFromAStop(Plugin plugin, Path recordFolder) {
        new VisitOperatorRights(false, rightsRecord(recordFolder), new OperatorRightsById(nobody -> null),
                operatorLines(plugin, Level.INFO), operatorLines(plugin, Level.WARNING)).reconcile();
    }

    private static KeptIdsFile rightsRecord(Path recordFolder) {
        return new KeptIdsFile(recordFolder.resolve(RIGHTS_RECORD));
    }

    /** The executor for /companion; the plugin entry point attaches it, because only it can look the command up. */
    TabExecutor command() {
        return command;
    }

    /** The request screens' listener, which {@link #start()} registers; a check hands it a screen's events itself. */
    RequestScreens requests() {
        return requests;
    }

    /** For the checks: where this owner's companion stood when the owner last left, if that is kept. */
    Optional<Location> keptPlaceOf(UUID ownerId) {
        return Optional.ofNullable(keptPlaces.get(ownerId)).map(kept -> Locations.location(kept.stood()));
    }

    @Override
    public DemoCompanion of(UUID ownerId) {
        return companions.get(ownerId);
    }

    @Override
    public Collection<DemoCompanion> all() {
        return companions.values();
    }

    void tick() {
        companions.forEach((ownerId, companion) -> tickGuard.tick(ownerId, companion::tick));
    }

    /**
     * Reported from inside the guard, so it must not throw itself: with no companion kept for that owner, which the tick
     * gives no way to happen, the line names the demo's name for its companion rather than fail and stop the others' ticks.
     */
    private void logTickTrouble(UUID ownerId, RuntimeException trouble) {
        DemoCompanion companion = companions.get(ownerId);
        String name = companion != null ? companion.name() : COMPANION_NAME;
        plugin.getLogger().log(Level.SEVERE, "SPIKE|demo|" + name
                + "|its tick threw; the other companions carry on, and this is not logged again while it lasts", trouble);
    }

    /**
     * True if the server listens on this machine only. {@code serverIp} is the server-ip setting; left
     * empty, a server listens on every network the machine has. Only an address written out in full counts.
     * A name is looked up by the machine before the server binds to it and can resolve to anywhere: that
     * goes for 127.0.0.1.example.org, and for localhost too, which a hosts file can point at a network card.
     *
     * <p>This cannot see a tunnel or a proxy on this machine that passes other people's connections on to
     * the server. Do not run one beside the demo.
     */
    static boolean listensOnThisMachineOnly(String serverIp) {
        return serverIp.equals("::1") || LOOPBACK_IPV4.matcher(serverIp).matches();
    }

    /** Called by the shield rule: a blocked hit takes no health, so the companion's own log would miss it. */
    void noteBlocked(Mannequin body, double damage) {
        companions.values().stream()
                .filter(companion -> companion.hasBody(body))
                .forEach(companion -> companion.noteBlocked(damage));
    }

    /** A line of the server's log for the companion who has this name; the makers bind it with the name they give. */
    private void logEvent(String name, String event) {
        plugin.getLogger().info("SPIKE|demo|" + name + "|" + event);
    }

    /** Where the rule's lines go. They give counts only, never a player's name or id. */
    private static Consumer<String> operatorLines(Plugin plugin, Level level) {
        return line -> plugin.getLogger().log(level, "SPIKE|demo|operators|" + line);
    }

    /**
     * Called when the plugin stops. A server stops its plugins before it lets its players go, so no quit
     * event comes for whoever is still online: their companions end here, and every operator right the demo gave,
     * the player online or not.
     */
    void removeAll() {
        try {
            companions.keySet().forEach(ownerId -> loop.ended(ownerId, DecisionLines.Ended.SERVER_STOP));
            companions.values().forEach(DemoCompanion::remove);
            companions.clear();
        } finally {
            // A companion that throws as it is removed must not leave a right given for a visit behind.
            operators.stopping();
            playersPresent.clear();
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        playersPresent.put(player.getUniqueId(), player);
        // Operator rights let the tester use /time, /gamemode and /summon. Only on a server nobody else can
        // reach, and only for the visit: they are taken back on quit, when the plugin stops, and at the next start
        // after a stop that took nothing back, so they do not outlive a changed setting (VisitOperatorRights).
        operators.joined(player.getUniqueId(), player.isOp());
        PlayerOwner owner = new PlayerOwner(player);
        String name = COMPANION_NAME;
        Optional<JoinRule.Kept> kept = Optional.ofNullable(keptPlaces.get(player.getUniqueId()));
        JoinRule.Aim aim = joinRule.aimOnJoining(kept, owner.position());
        logEvent(name, JoinLines.joining(aim));
        DemoCompanion companion = keep(player, DemoCompanion.joining(held, name, owner, line -> logEvent(name, line),
                aim.tries(), kept.map(JoinRule.Kept::stood)));
        loop.made(player.getUniqueId(), player.getName(), companion, owner, DecisionLines.Made.JOINED);
        player.sendMessage(Component.text(JoinLines.welcome(companion.name(), CompanionCommand.HELP)));
    }

    /** The old companion's errand ends early and its backlog is forgotten; the new one is made beside its owner. */
    @Override
    public DemoCompanion makeFresh(Player owner) {
        DemoCompanion old = companions.get(owner.getUniqueId());
        if (old != null) {
            loop.ended(owner.getUniqueId(), DecisionLines.Ended.FRESH);
            old.remove();
        }
        PlayerOwner freshOwner = new PlayerOwner(owner);
        String name = COMPANION_NAME;
        DemoCompanion fresh = keep(owner, new DemoCompanion(held, name, freshOwner, line -> logEvent(name, line)));
        loop.made(owner.getUniqueId(), owner.getName(), fresh, freshOwner, DecisionLines.Made.FRESH);
        logEvent(fresh.name(), "made fresh");
        return fresh;
    }

    /** The one way a player has a companion: made on joining, or made fresh. */
    private DemoCompanion keep(Player player, DemoCompanion companion) {
        companions.put(player.getUniqueId(), companion);
        tickGuard.forget(player.getUniqueId());
        return companion;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        DemoCompanion companion = companions.remove(event.getPlayer().getUniqueId());
        tickGuard.forget(event.getPlayer().getUniqueId());
        operators.left(event.getPlayer().getUniqueId());
        playersPresent.remove(event.getPlayer().getUniqueId());
        if (companion != null) {
            loop.ended(event.getPlayer().getUniqueId(), DecisionLines.Ended.LEFT);
            // Dead, or never put anywhere, they stood nowhere this visit: a place from an earlier one is not kept.
            Optional<Standing> stood = companion.lastPlace();
            // The body leaves the world first: working out the place to keep must not leave it standing there.
            companion.remove();
            joinRule.keep(stood).ifPresentOrElse(kept -> keptPlaces.put(event.getPlayer().getUniqueId(), kept),
                    () -> keptPlaces.remove(event.getPlayer().getUniqueId()));
        }
    }
}
