package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Arrival;
import dev.hallonia.spike.core.DeathLines;
import dev.hallonia.spike.core.Posture;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.core.loop.Outcome;
import dev.hallonia.spike.core.loop.OwnerLine;
import dev.hallonia.spike.core.loop.TypedOrder;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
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
                    "drop", "fresh", "ask");
    /** The words of {@code /companion ask} (Epic 0 design, open point a). */
    static final String ASK_USAGE = "ask <words>";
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
            + " | kit | pack | trade | mob <type> | backlog | resume | drop | " + ASK_USAGE
            + " | fresh. Right-click the companion for their pack, sneak"
            + " and right-click to ask them to make something. They follow on foot; come fetches them when they cannot keep up."
            + " A new order is weighed against the job in hand: follow and hold"
            + " set the job aside, backlog lists what waits, resume sends them back, drop forgets it."
            + " The world starts peaceful; mob <type> switches it to easy. fresh makes them as new beside you:"
            + " full health and food; their pack and what they wear stay theirs, and no new kit is given. kit and fresh"
            + " are test commands for operators. Also: "
            + String.join(" | ", BEHAVIOUR_COMMANDS.values().stream().map(Subcommand::usage).sorted().toList()) + ".";

    /** The end of what an operator is told for a piece nothing could take all of: the rest stays, no kit piece. */
    static final String KIT_PIECE_NOT_PUT_IN = ": nothing could take all of what was there, so what was not taken stays"
            + " and the kit piece was not put in.";

    /** What an operator is told when kit is asked for while the companion eats (Proposed), with their name. */
    static final String KIT_WHILE_EATING = "%s is eating; try again when they have finished.";

    /** What a player who is not an operator is told for kit (Proposed), with the companion's name. */
    static final String OPERATOR_ONLY_KIT =
            "Only an operator can give %s the kit again: it is a test command."
                    + " You have it once, with your first companion.";

    /**
     * What an operator is told when the kit displaced something (Proposed): each item, with its amount and kind, and
     * where it is now.
     */
    static String kitMovedLine(String name, List<CompanionPack.Moved> moved) {
        List<String> notOn = moved.stream().filter(each -> each.where() == CompanionPack.Where.KEPT)
                .map(CompanionPack.Moved::slot).toList();
        List<String> stopped = moved.stream().filter(each -> each.where() == CompanionPack.Where.STOPPED)
                .map(CompanionPack.Moved::slot).toList();
        if (!stopped.isEmpty()) {
            return name + " does not have all of the kit on: the command stopped at " + stopped.getFirst()
                    + " because a write failed and could not be undone, so it is not known where what was there is."
                    + " Nothing after it was changed. What was in the slots before it: " + movedList(moved) + ".";
        }
        String start = notOn.isEmpty() ? name + " has the kit on."
                : name + " has the kit on, but not the piece for " + String.join(", ", notOn)
                + KIT_PIECE_NOT_PUT_IN;
        return start + " What was in those slots: " + movedList(moved) + ".";
    }

    private static String movedList(List<CompanionPack.Moved> moved) {
        return String.join(", ", moved.stream()
                .map(each -> each.item().getAmount() + " " + Items.id(each.item().getType()) + " "
                        + each.where().words())
                .toList());
    }

    /** What a player who is not an operator is told, with the companion's name. */
    static final String OPERATOR_ONLY_FRESH = "Only an operator can make %s fresh: it is a test command.";

    /**
     * What the owner is told when making their companion fresh did not work and was stopped (Proposed): the new pack
     * could not surely be given everything, so the old companion stays and nothing of its pack was touched. What it was
     * doing, its meal, its jobs and its screens, may have ended: they end before the pack is tried.
     */
    static String freshStopped(String name) {
        return "Making " + name + " fresh did not work and was stopped: they keep their pack and stay as"
                + " they are. What they were doing may have ended.";
    }

    /** What the owner is told once their companion, who has this name, has been made fresh. */
    static String freshReply(String name) {
        return freshReply(name, true);
    }

    /**
     * As {@link #freshReply(String)}, and whether everything was kept (the wording is Proposed): "Ranger is as new:
     * full health and food. Their new body appears beside you when there is ground for it. Their pack, what they wear and
     * what they hold are theirs still, and there is no new kit." If the meal's leftovers did not come over, " Not
     * everything they carried could be saved." The pack never loses an item here: it is staged first, so nothing is
     * dropped and a slot that is not sure stops the fresh.
     */
    static String freshReply(String name, boolean everythingKept) {
        return name + " is as new: full health and food."
                + " Their new body appears beside you when there is ground for it."
                + " Their pack, what they wear and what they hold are theirs still, and there is no new kit."
                + (everythingKept ? "" : " Not everything they carried could be saved.");
    }

    private final CompanionRoster companions;
    private final RequestScreens requests;
    private final LoopCompanions loop;

    CompanionCommand(CompanionRoster companions, RequestScreens requests, LoopCompanions loop) {
        this.companions = companions;
        this.requests = requests;
        this.loop = loop;
    }

    /** Every word a player can type after {@code /companion}. Each is on one of {@link TypedWords}' two lists. */
    static List<String> words() {
        return Stream.concat(SUBCOMMANDS.stream(), BEHAVIOUR_COMMANDS.keySet().stream()).toList();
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
        String word = args[0].toLowerCase(Locale.ROOT);
        if (isAnsweredAsOneWhoLeft(player, companion, word)) {
            return true;
        }
        if (word.equals("fresh")) {
            makeFresh(player, companion);
            return true;
        }
        if (word.equals("come")) {
            // Before the wait below: with its body unloaded far off, come is how its owner fetches it.
            noteTypedOrder(player, !companion.saysItStandsStill() && companion.comeToOwner()
                    ? Optional.of(TypedOrder.of(word, Outcome.DONE)) : Optional.empty());
            return true;
        }
        if (word.equals("ask")) {
            // Before the wait below: criterion 14 puts "no words" first.
            ask(player, companion, List.of(args).subList(1, args.length));
            return true;
        }
        Presence presence = companion.presence();
        if (presence == Presence.AWAY) {
            // Before the wait: away is asked before not arrived (the Epic 0 design, decision 37). Told each time, at once,
            // apart from the line told once after 10 seconds away; nothing changes and no version is raised.
            player.sendMessage(Component.text(DeathLines.tooFarAwayLine(companion.name())));
            return true;
        }
        if (presence == Presence.NOT_ARRIVED) {
            player.sendMessage(Component.text(Arrival.waitingLine(companion.name())));
            return true;
        }
        Optional<TypedOrder> takenOn = switch (word) {
            case "follow" -> typedOrder(companion, OrderWord.FOLLOW);
            case "hold" -> typedOrder(companion, OrderWord.HOLD);
            case "resume" -> typedOrder(companion, OrderWord.RESUME);
            default -> runOther(player, companion, word, args);
        };
        noteTypedOrder(player, takenOn);
        return true;
    }

    /**
     * For a companion that has left by itself (contract N15), whatever the word but {@code fresh} once it is put away:
     * while it still tries to leave, one
     * line that says so; once it is put away, {@code come} brings it back and every other word is answered with one
     * line. Brought back, it appears by its own tick, which tells its owner, or tells them that there is no ground; a
     * dead one answers {@code come} as any dead one does. False for a companion that is here.
     */
    private boolean isAnsweredAsOneWhoLeft(Player player, DemoCompanion companion, String word) {
        UUID ownerId = player.getUniqueId();
        if (companions.isLeaving(ownerId)) {
            player.sendMessage(Component.text(OwnerLine.STILL_LEAVING.text(companion.name())));
        } else if (!companions.isPutAway(ownerId) || word.equals("fresh")) {
            // Fresh brings the one that left, as new, with its pack: it is not answered with the line of one who left.
            return false;
        } else if (!word.equals("come") || !companions.bringBack(ownerId)) {
            player.sendMessage(Component.text(OwnerLine.HAS_LEFT.text(companion.name())));
        } else if (companion.isDeadOrReturning()) {
            companion.comeToOwner();
        } else {
            loop.broughtBackBy(ownerId, TypedOrder.of(word, Outcome.DONE));
        }
        return true;
    }

    /**
     * Through the one entry point the AI's order reaches too (loop contract, section 3). The order as taken on, by the
     * same outcomes as the AI's order ({@link Outcome#raisesTheVersion}); empty if it came to nothing.
     */
    private static Optional<TypedOrder> typedOrder(DemoCompanion companion, OrderWord word) {
        Outcome outcome = CompanionOrders.apply(companion, word, Map.of(), CompanionOrders.WhenRefused.TYPED).outcome();
        return outcome.raisesTheVersion() ? Optional.of(TypedOrder.of(word.wire(), outcome)) : Optional.empty();
    }

    /**
     * A typed word that changes what the companion does raises its version when taken on, as {@link TypedWords} says for
     * each (contract, section 6; Proposed); so it drops a queued request (N11) only then. The request screen's orders go by
     * the same rule ({@link LoopCompanions#ownerOrdered}).
     */
    private void noteTypedOrder(Player player, Optional<TypedOrder> takenOn) {
        loop.ownerOrdered(player.getUniqueId(), takenOn);
    }

    /**
     * {@code /companion ask <words>} (Epic 0 design, open point a): criterion 14's checks in their order, the first that
     * applies being all that happens, and nothing is kept. A request taken is told nothing: the contract has no line for
     * it. The words are never run as a command, matched against order words, or written to a log here.
     *
     * @platform.paper companion-ask: A word of the /companion command, through the plugin.yml command and its executor;
     *     the words are the command's arguments joined by spaces. Tested headless (loop_ask_reaches_the_waiting_ai and the
     *     other loop_ask checks).
     */
    private void ask(Player player, DemoCompanion companion, List<String> words) {
        String line = switch (loop.ask(player.getUniqueId(), String.join(" ", words), companion.presence())) {
            case USAGE_LINE -> askUsageLine();
            case TOO_FAR_AWAY -> DeathLines.tooFarAwayLine(companion.name());
            case WAITING_LINE -> Arrival.waitingLine(companion.name());
            case NOT_DRIVEN, NO_AI_ATTACHED, NOT_RAISED -> OwnerLine.NO_AI_ATTACHED.text(companion.name());
            case RAISED -> null;
        };
        if (line != null) {
            player.sendMessage(Component.text(line));
        }
    }

    /** Contract N9: the usage line for {@code /companion ask} with no words, in the form of the other commands' lines. */
    static String askUsageLine() {
        return "/companion " + ASK_USAGE;
    }

    /**
     * Every other word. The order as taken on, for a word that gives one; empty for a word that gives none, or one that
     * came to nothing. {@code drop}, which the contract's section 3 gives no outcome, is {@code done} when taken on.
     */
    private Optional<TypedOrder> runOther(Player player, DemoCompanion companion, String word, String[] args) {
        String argument = args.length > 1 ? args[1] : "";
        switch (word) {
            case "swing" -> companion.swing();
            case "pose" -> pose(player, companion, argument);
            case "skin" -> skin(player, companion, argument);
            case "kit" -> {
                // A test command like fresh and mob: a player has the kit once, with their first companion.
                if (player.isOp()) {
                    if (companion.saysItStandsStill()) {
                        return Optional.empty();
                    }
                    if (companion.isEating()) {
                        // Before anything is touched: the meal in its hand is outside the pack, and what the kit moves
                        // could take its place or dress the hand empty. The errand's tool is a copy and a furnace
                        // load is not in the six slots, so a meal is the one thing the kit would interrupt.
                        player.sendMessage(Component.text(KIT_WHILE_EATING.formatted(companion.name())));
                        return Optional.empty();
                    }
                    try {
                        List<CompanionPack.Moved> moved = companion.giveKit();
                        boolean stopped = moved.stream().anyMatch(each -> each.where() == CompanionPack.Where.STOPPED);
                        // The owner is told first: nothing after it can keep the answer from them.
                        if (!moved.isEmpty()) {
                            player.sendMessage(Component.text(kitMovedLine(companion.name(), moved)));
                        }
                        // Stopped: nothing after the stop is changed, so no rations and no dressing.
                        if (!stopped) {
                            companion.pack().giveRations();
                            companion.dress();
                        }
                    } finally {
                        // A displaced piece can go to the owner outside the tick: the write is not left to it, and a
                        // kit piece that throws goes on to the caller (section 10.4).
                        companions.recordNow(player.getUniqueId());
                    }
                } else {
                    player.sendMessage(Component.text(OPERATOR_ONLY_KIT.formatted(companion.name())));
                }
            }
            case "pack" -> companion.showsItsPackTo(player);
            case "trade" -> requests.open(player, companion);
            case "backlog" -> companion.workload().tellBacklog();
            case "drop" -> {
                return !companion.saysItStandsStill() && companion.workload().drop()
                        ? Optional.of(TypedOrder.of(word, Outcome.DONE)) : Optional.empty();
            }
            case "mob" -> {
                // It switches the world off peaceful, for everyone on the server, so it takes an operator.
                if (player.isOp()) {
                    spawnMob(player, argument);
                } else {
                    player.sendMessage(Component.text("Only an operator can spawn a mob: it changes the difficulty for everyone."));
                }
            }
            default -> {
                return runBehaviourCommand(player, companion, args);
            }
        }
        return Optional.empty();
    }

    /**
     * A test command, like mob, so it takes an operator. The companion is made as new, full health and food, beside its
     * owner, but keeps its pack, what it wears and what it holds, and gets no new kit (owner, 2026-12-26, "Keep the pack,
     * no new kit"). The refusal names the companion in hand; the reply names the fresh one.
     */
    private void makeFresh(Player player, DemoCompanion companion) {
        if (!player.isOp()) {
            player.sendMessage(Component.text(OPERATOR_ONLY_FRESH.formatted(companion.name())));
            return;
        }
        if (companion.saysItStandsStill()) {
            return;
        }
        DemoCompanion fresh = companions.makeFresh(player);
        if (fresh == companion) {
            // The write as its screens were closed may have been the one that threw: then that is the reason.
            if (!companion.saysItStandsStill()) {
                player.sendMessage(Component.text(freshStopped(companion.name())));
            }
            return;
        }
        // The pack is staged, so none of it is lost; leftovers of the meal that did not come over are not known safe.
        player.sendMessage(Component.text(freshReply(fresh.name(), fresh.keptTheMealsLeftovers())));
    }

    private Optional<TypedOrder> runBehaviourCommand(Player player, DemoCompanion companion, String[] args) {
        Subcommand subcommand = BEHAVIOUR_COMMANDS.get(args[0].toLowerCase(Locale.ROOT));
        if (subcommand == null) {
            player.sendMessage(Component.text(HELP));
            return Optional.empty();
        }
        try {
            return subcommand.run(player, companion, List.of(args).subList(1, args.length));
        } finally {
            // Every command of ours that can change the pack ends with a compare-and-write (section 10.4): hunger give
            // adds food outside the tick.
            companions.recordNow(player.getUniqueId());
        }
    }

    private static void pose(Player player, DemoCompanion companion, String name) {
        Pose pose = posesToAskFor()
                .filter(candidate -> candidate.name().equalsIgnoreCase(name))
                .findFirst()
                .orElse(null);
        if (pose == null) {
            player.sendMessage(Component.text("Poses a companion accepts: " + String.join(", ", poseNames())));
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
        return posesToAskFor().map(pose -> pose.name().toLowerCase(Locale.ROOT)).sorted().toList();
    }

    /** What a mannequin can do, without sleeping: a companion sleeps in a bed only ({@link Posture#canBeAsked}). */
    private static Stream<Pose> posesToAskFor() {
        return Mannequin.validPoses().stream().filter(pose -> Posture.canBeAsked(Appearance.corePose(pose)));
    }
}
