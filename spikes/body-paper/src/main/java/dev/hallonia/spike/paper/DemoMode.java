package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.KeptIdsFile;
import dev.hallonia.spike.core.TickGuard;
import dev.hallonia.spike.core.VisitOperatorRights;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.command.TabExecutor;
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
    /** 127.0.0.0 to 127.255.255.255, written out in full: the addresses that never leave the machine. */
    private static final Pattern LOOPBACK_IPV4 = Pattern.compile("127(\\.(25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}");

    private final Map<UUID, DemoCompanion> companions = new HashMap<>();
    /**
     * Where each owner's companion stood when they left, so that it appears there when they join again. In memory
     * only: a restart forgets it, and the first join after one is at the owner's respawn point or the world's spawn.
     */
    private final Map<UUID, Location> lastPlaces = new HashMap<>();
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

    /** A demo the AI loop is not told of: the checks' own demos, which must not become the loop's candidates. */
    DemoMode(Plugin plugin, Path recordFolder) {
        this(plugin, LoopCompanions.NONE, recordFolder);
    }

    /**
     * A demo that tells the AI loop of every companion it makes and ends. {@code recordFolder} is where it keeps the
     * record of the operator rights it gives: the plugin's data folder in play, a folder of the check's own in a check.
     * One record serves one demo on one server: two sharing a folder would take back each other's rights.
     */
    DemoMode(Plugin plugin, LoopCompanions loop, Path recordFolder) {
        this.plugin = plugin;
        this.loop = loop;
        this.requests = new RequestScreens(plugin, loop);
        this.command = new CompanionCommand(this, requests, loop);
        this.testersAreOperators = listensOnThisMachineOnly(Bukkit.getIp());
        this.operators = new VisitOperatorRights(testersAreOperators, new KeptIdsFile(recordFolder.resolve(RIGHTS_RECORD)),
                new OperatorRightsById(playersPresent::get), line -> logOperators(Level.INFO, line),
                line -> logOperators(Level.WARNING, line));
    }

    /**
     * Takes back the operator rights a stop left behind, then registers the demo's listeners and makes every world
     * peaceful.
     */
    void start() {
        takeBackRightsLeftFromAStop();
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
     * online or not. {@link #start()} calls this before it registers anything: the plugin is enabled while the server
     * loads its worlds, before its first tick, and a joining player is only handled in a tick (MinecraftServer#loadLevel
     * and #tickChildren in the game's source), so nobody has joined yet. A check calls it directly.
     */
    void takeBackRightsLeftFromAStop() {
        operators.reconcile();
    }

    /** The executor for /companion; the plugin entry point attaches it, because only it can look the command up. */
    TabExecutor command() {
        return command;
    }

    /** The request screens' listener, which {@link #start()} registers; a check hands it a screen's events itself. */
    RequestScreens requests() {
        return requests;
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

    /** The rule's lines give counts only, never a player's name or id. */
    private void logOperators(Level level, String line) {
        plugin.getLogger().log(level, "SPIKE|demo|operators|" + line);
    }

    /**
     * Called when the plugin stops. A server stops its plugins before it lets its players go, so no quit
     * event comes for whoever is still online: their companions end here, and every operator right the demo gave,
     * the player online or not.
     */
    void removeAll() {
        try {
            companions.keySet().forEach(loop::ended);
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
        DemoCompanion companion = keep(player, DemoCompanion.joining(name, owner, line -> logEvent(name, line),
                lastPlaces.get(player.getUniqueId())));
        loop.made(player.getUniqueId(), player.getName(), companion, owner);
        player.sendMessage(Component.text(companion.name() + " is your companion. " + CompanionCommand.HELP));
    }

    /** The old companion's errand ends early and its backlog is forgotten; the new one is made beside its owner. */
    @Override
    public DemoCompanion makeFresh(Player owner) {
        DemoCompanion old = companions.get(owner.getUniqueId());
        if (old != null) {
            loop.ended(owner.getUniqueId());
            old.remove();
        }
        PlayerOwner freshOwner = new PlayerOwner(owner);
        String name = COMPANION_NAME;
        DemoCompanion fresh = keep(owner, new DemoCompanion(name, freshOwner, line -> logEvent(name, line)));
        loop.made(owner.getUniqueId(), owner.getName(), fresh, freshOwner);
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
            loop.ended(event.getPlayer().getUniqueId());
            // Dead, or never put anywhere, it stood nowhere this visit: a place from an earlier one is not kept.
            Location stood = companion.lastPlace();
            if (stood != null) {
                lastPlaces.put(event.getPlayer().getUniqueId(), stood);
            } else {
                lastPlaces.remove(event.getPlayer().getUniqueId());
            }
            companion.remove();
        }
    }
}
