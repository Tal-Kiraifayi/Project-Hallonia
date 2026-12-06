package dev.hallonia.spike.paper;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Pillager;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Spider;
import org.bukkit.entity.Vindicator;
import org.bukkit.entity.Witch;
import org.bukkit.entity.Zombie;

/** The /companion command: its subcommands, their help and their tab completion. */
final class CompanionCommand implements TabExecutor {
    private static final List<String> SUBCOMMANDS =
            List.of("follow", "hold", "come", "swing", "pose", "skin", "kit", "pack", "trade", "mob", "backlog", "resume",
                    "drop", "fresh");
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
    static final String HELP = "/companion follow | hold | come | swing | pose <pose> | skin <own, built-in or player name>"
            + " | kit | pack | trade | mob <type> | backlog | resume | drop | fresh. Right-click the companion for its pack, sneak"
            + " and right-click to ask it to make something. It follows on foot; come fetches it when it cannot keep up."
            + " A new order is weighed against the job in hand: follow and hold"
            + " set the job aside, backlog lists what waits, resume sends it back, drop forgets it."
            + " The world starts peaceful; mob <type> switches it to easy. fresh makes it as new beside you: what"
            + " was in its pack is gone. Also: "
            + String.join(" | ", BEHAVIOUR_COMMANDS.values().stream().map(Subcommand::usage).sorted().toList()) + ".";

    static final String FRESH_REPLY = DemoCompanion.NAME + " is as new: its starting kit, 8 bread and nothing else."
            + " What was in its pack is gone.";

    private final CompanionRoster companions;
    private final RequestScreens requests;

    CompanionCommand(CompanionRoster companions, RequestScreens requests) {
        this.companions = companions;
        this.requests = requests;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Join the server and run this as a player.");
            return true;
        }
        DemoCompanion companion = companions.of(player.getUniqueId());
        if (companion == null || args.length == 0) {
            player.sendMessage(Component.text(HELP));
            return true;
        }
        String argument = args.length > 1 ? args[1] : "";
        String word = args[0].toLowerCase(Locale.ROOT);
        if (word.equals("fresh")) {
            makeFresh(player);
            return true;
        }
        if (word.equals("come")) {
            // Before the wait below: with its body unloaded far off, come is how its owner fetches it.
            companion.comeToOwner();
            return true;
        }
        if (!companion.hasArrived()) {
            player.sendMessage(Component.text(DemoCompanion.NAME + Arrival.WAITING));
            return true;
        }
        switch (word) {
            case "follow" -> companion.order(DemoCompanion.Order.FOLLOW);
            case "hold" -> companion.order(DemoCompanion.Order.HOLD);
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
            case "backlog" -> companion.tellBacklog();
            case "resume" -> companion.resume();
            case "drop" -> companion.dropBacklog();
            case "mob" -> {
                // It switches the world off peaceful, for everyone on the server, so it takes an operator.
                if (player.isOp()) {
                    spawnMob(player, argument);
                } else {
                    player.sendMessage(Component.text("Only an operator can spawn a mob: it changes the difficulty for everyone."));
                }
            }
            default -> runBehaviourCommand(player, companion, args);
        }
        return true;
    }

    /** A test command, like mob: it throws away what the companion carries, so it takes an operator. */
    private void makeFresh(Player player) {
        if (!player.isOp()) {
            player.sendMessage(Component.text("Only an operator can make " + DemoCompanion.NAME + " fresh: what is in its pack would be gone."));
            return;
        }
        companions.makeFresh(player);
        player.sendMessage(Component.text(FRESH_REPLY));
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
