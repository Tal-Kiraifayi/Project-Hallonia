package dev.hallonia.spike.paper;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import dev.hallonia.spike.core.TickGuard;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Breeze;
import org.bukkit.entity.Creaking;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.PiglinAbstract;
import org.bukkit.entity.Pillager;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Spider;
import org.bukkit.entity.Vindicator;
import org.bukkit.entity.Warden;
import org.bukkit.entity.Witch;
import org.bukkit.entity.Zoglin;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * The visual demo: everyone who joins gets one companion to look at. It exists because the headless checks
 * cannot say what an unmodded client draws (legs, arm swing, skin, name, pack and trade screens).
 */
final class DemoMode implements Listener, TabExecutor {
    private static final List<String> SUBCOMMANDS =
            List.of("follow", "hold", "come", "swing", "pose", "skin", "kit", "pack", "trade", "mob");
    private static final Map<String, Class<? extends Mob>> MOBS = Map.of(
            "zombie", Zombie.class,
            "skeleton", Skeleton.class,
            "slime", Slime.class,
            "spider", Spider.class,
            "creeper", Creeper.class,
            "witch", Witch.class,
            "pillager", Pillager.class,
            "vindicator", Vindicator.class);
    private static final double MOB_SPAWN_DISTANCE = 8.0;
    /** The smallest slime is harmless, so the demo spawns the next size up. */
    private static final int DEMO_SLIME_SIZE = 2;
    /** Commands that live in a file of their own, one per behaviour. */
    private static final Map<String, Subcommand> BEHAVIOUR_COMMANDS = Map.of(
            "hunger", new HungerCommand(),
            "craft", new CraftCommand(),
            "smelt", new SmeltCommand(),
            "gather", new GatherCommand());
    private static final String HELP = "/companion follow | hold | come | swing | pose <pose> | skin <own, built-in or player name>"
            + " | kit | pack | trade | mob <type>. Right-click the companion for its pack, sneak and right-click to ask it"
            + " to make something."
            + " The world starts peaceful; mob <type> switches it to easy. Also: "
            + String.join(" | ", BEHAVIOUR_COMMANDS.values().stream().map(Subcommand::usage).sorted().toList()) + ".";

    private final Plugin plugin;
    private final Map<UUID, DemoCompanion> companions = new HashMap<>();
    private final TickGuard<UUID> tickGuard = new TickGuard<>(this::logTickTrouble);
    private final RequestScreens requests;
    private final boolean testersAreOperators;

    DemoMode(Plugin plugin) {
        this.plugin = plugin;
        this.requests = new RequestScreens(plugin);
        this.testersAreOperators = listensOnThisMachineOnly(Bukkit.getIp());
        if (!testersAreOperators) {
            plugin.getLogger().warning("SPIKE|demo|server-ip is not this machine only, so players are not made operators");
        }
        Bukkit.getPluginManager().registerEvents(requests, plugin);
        // Looking needs no monsters. The mob command raises the difficulty when a fight is wanted.
        Bukkit.getWorlds().forEach(world -> world.setDifficulty(Difficulty.PEACEFUL));
    }

    void tick() {
        companions.forEach((ownerId, companion) -> tickGuard.tick(ownerId, companion::tick));
    }

    private void logTickTrouble(UUID ownerId, RuntimeException trouble) {
        plugin.getLogger().log(Level.SEVERE, "SPIKE|demo|" + DemoCompanion.NAME
                + "|its tick threw; the other companions carry on, and this is not logged again while it lasts", trouble);
    }

    /**
     * True if the server listens on this machine only, so that nobody else can join it. {@code serverIp} is
     * the server-ip setting; left empty, a server listens on every network the machine has.
     */
    static boolean listensOnThisMachineOnly(String serverIp) {
        return serverIp.equals("localhost") || serverIp.equals("::1") || serverIp.startsWith("127.");
    }

    /** Called by the shield rule: a blocked hit takes no health, so the companion's own log would miss it. */
    void noteBlocked(Mannequin body, double damage) {
        companions.values().stream()
                .filter(companion -> companion.hasBody(body))
                .forEach(companion -> companion.noteBlocked(damage));
    }

    private void logEvent(String event) {
        plugin.getLogger().info("SPIKE|demo|" + DemoCompanion.NAME + "|" + event);
    }

    void removeAll() {
        companions.values().forEach(DemoCompanion::remove);
        companions.clear();
    }

    // ---- players ----

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // Operator rights let the tester use /time, /gamemode and /summon. Only on a server nobody else can reach.
        if (testersAreOperators) {
            player.setOp(true);
        }
        companions.put(player.getUniqueId(), new DemoCompanion(new PlayerOwner(player), this::logEvent));
        player.sendMessage(Component.text(DemoCompanion.NAME + " is your companion. " + HELP));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        DemoCompanion companion = companions.remove(event.getPlayer().getUniqueId());
        tickGuard.forget(event.getPlayer().getUniqueId());
        if (companion != null) {
            companion.remove();
        }
    }

    // ---- screens ----

    @EventHandler
    public void onRightClick(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !(event.getRightClicked() instanceof Mannequin clicked)) {
            return;
        }
        DemoCompanion companion = companions.get(event.getPlayer().getUniqueId());
        if (companion == null || !companion.hasBody(clicked)) {
            return;
        }
        event.setCancelled(true);
        if (event.getPlayer().isSneaking()) {
            requests.open(event.getPlayer(), companion);
        } else {
            event.getPlayer().openInventory(companion.pack().getInventory());
        }
    }

    @EventHandler
    public void onPackClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof CompanionPack pack)) {
            return;
        }
        boolean inPack = event.getClickedInventory() == event.getInventory();
        ItemStack clicked = event.getCurrentItem();
        if (inPack && CompanionPack.isMarker(clicked)) {
            // A marker never moves. Clicking one with an item in hand puts that item there, if it belongs there.
            event.setCancelled(true);
            ItemStack held = event.getCursor();
            if (held != null && !held.getType().isAir() && pack.wear(event.getSlot(), held.clone())) {
                event.getWhoClicked().setItemOnCursor(null);
            }
        } else if (!inPack && event.isShiftClick() && clicked != null && pack.wearIfFree(clicked.clone())) {
            // As for a player: shift-clicking something wearable puts it straight on.
            event.setCancelled(true);
            event.setCurrentItem(null);
        }
        tidyNextTick(pack, event.getWhoClicked());
    }

    @EventHandler
    public void onPackDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof CompanionPack pack) {
            tidyNextTick(pack, event.getWhoClicked());
        }
    }

    @EventHandler
    public void onPackClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof CompanionPack pack) {
            tidyNextTick(pack, event.getPlayer());
        }
    }

    /**
     * Clicks are reported before the items move, so one tick later the worn row is put right and the body
     * dressed from it. Anything that fits nowhere in the pack goes back to the person who put it there.
     */
    private void tidyNextTick(CompanionPack pack, HumanEntity viewer) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (ItemStack homeless : pack.tidy()) {
                viewer.getInventory().addItem(homeless).values()
                        .forEach(dropped -> viewer.getWorld().dropItem(viewer.getLocation(), dropped));
            }
            companions.values().stream()
                    .filter(companion -> companion.pack() == pack)
                    .forEach(DemoCompanion::dress);
        });
    }

    // ---- mobs ----

    /**
     * Goals are not saved with a mob, so every hostile mob gets the hunting goal each time it enters the world.
     *
     * @platform.paper mob-enters-world: EntityAddToWorldEvent. Seen working in the demo.
     * @platform.neoforge mob-enters-world: EntityJoinLevelEvent. Untested: the spike adds the goal to mobs it spawns itself.
     */
    @EventHandler
    public void onMobEntersWorld(EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof Mob mob && mob instanceof Enemy && !usesBrainForTargets(mob)) {
            HuntCompanionGoal.attachTo(mob);
        }
    }

    /**
     * These pick targets through a brain, which a goal cannot steer (see the README findings).
     *
     * @platform.paper brain-mobs: Piglin and piglin brute through the public ANGRY_AT memory, warden through
     *     setAnger: both Tested, neither wired into the demo yet. Hoglin has no public route: setTarget is cleared.
     * @platform.both brain-mobs-players-only: The breeze and the creaking attack players only in the game's own
     *     code. No route was found on either platform.
     */
    private static boolean usesBrainForTargets(Mob mob) {
        return mob instanceof PiglinAbstract || mob instanceof Hoglin || mob instanceof Zoglin
                || mob instanceof Warden || mob instanceof Breeze || mob instanceof Creaking;
    }

    // ---- command ----

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Join the server and run this as a player.");
            return true;
        }
        DemoCompanion companion = companions.get(player.getUniqueId());
        if (companion == null || args.length == 0) {
            player.sendMessage(Component.text(HELP));
            return true;
        }
        String argument = args.length > 1 ? args[1] : "";
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "follow" -> companion.order(DemoCompanion.Order.FOLLOW);
            case "hold" -> companion.order(DemoCompanion.Order.HOLD);
            case "come" -> companion.comeToOwner();
            case "swing" -> companion.swing();
            case "pose" -> pose(player, companion, argument);
            case "skin" -> skin(player, companion, argument);
            case "kit" -> {
                companion.pack().giveIronKit();
                companion.pack().giveRations();
                companion.dress();
            }
            case "pack" -> player.openInventory(companion.pack().getInventory());
            case "trade" -> requests.open(player, companion);
            case "mob" -> spawnMob(player, argument);
            default -> runBehaviourCommand(player, companion, args);
        }
        return true;
    }

    private static void runBehaviourCommand(Player player, DemoCompanion companion, String[] args) {
        Subcommand subcommand = BEHAVIOUR_COMMANDS.get(args[0].toLowerCase(Locale.ROOT));
        if (subcommand == null) {
            player.sendMessage(Component.text(HELP));
            return;
        }
        subcommand.run(player, companion, List.of(args).subList(1, args.length));
    }

    private static void pose(Player player, DemoCompanion companion, String name) {
        Pose pose = Mannequin.validPoses().stream()
                .filter(candidate -> candidate.name().equalsIgnoreCase(name))
                .findFirst()
                .orElse(null);
        if (pose == null) {
            player.sendMessage(Component.text("Poses a mannequin accepts: " + String.join(", ", poseNames())));
            return;
        }
        companion.pose(pose);
    }

    private static void skin(Player player, DemoCompanion companion, String choice) {
        ResolvableProfile skin = Skins.choose(choice, player);
        if (skin == null) {
            player.sendMessage(Component.text("Skins: " + Skins.OWN + ", " + String.join(", ", Skins.BUILT_IN) + ", or a player name."));
            return;
        }
        companion.skin(skin);
    }

    private static void spawnMob(Player player, String type) {
        Class<? extends Mob> mobClass = MOBS.get(type.toLowerCase(Locale.ROOT));
        if (mobClass == null) {
            player.sendMessage(Component.text("Mobs: " + String.join(", ", MOBS.keySet().stream().sorted().toList())));
            return;
        }
        allowMonsters(player);
        Location at = player.getLocation();
        double radians = Math.toRadians(at.getYaw());
        at.add(-Math.sin(radians) * MOB_SPAWN_DISTANCE, 0.0, Math.cos(radians) * MOB_SPAWN_DISTANCE);
        player.getWorld().spawn(at, mobClass, false, fresh -> {
            if (fresh instanceof Slime slime) {
                slime.setSize(DEMO_SLIME_SIZE);
            }
        });
    }

    /** Peaceful removes monsters as soon as they spawn, so a fight needs at least easy. */
    private static void allowMonsters(Player player) {
        if (player.getWorld().getDifficulty() != Difficulty.PEACEFUL) {
            return;
        }
        player.getWorld().setDifficulty(Difficulty.EASY);
        player.sendMessage(Component.text("Difficulty is now easy so the mob can exist. /difficulty peaceful clears monsters again."));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        Stream<String> options = switch (args.length) {
            case 1 -> Stream.concat(SUBCOMMANDS.stream(), BEHAVIOUR_COMMANDS.keySet().stream().sorted());
            case 2 -> switch (args[0].toLowerCase(Locale.ROOT)) {
                case "pose" -> poseNames().stream();
                case "skin" -> Stream.concat(Stream.of(Skins.OWN), Skins.BUILT_IN.stream());
                case "mob" -> MOBS.keySet().stream().sorted();
                default -> behaviourOptions(args[0]);
            };
            default -> Stream.empty();
        };
        String typed = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.filter(option -> option.startsWith(typed)).toList();
    }

    private static Stream<String> behaviourOptions(String name) {
        Subcommand subcommand = BEHAVIOUR_COMMANDS.get(name.toLowerCase(Locale.ROOT));
        return subcommand == null ? Stream.empty() : subcommand.options().stream();
    }

    private static List<String> poseNames() {
        return Mannequin.validPoses().stream().map(pose -> pose.name().toLowerCase(Locale.ROOT)).sorted().toList();
    }
}
