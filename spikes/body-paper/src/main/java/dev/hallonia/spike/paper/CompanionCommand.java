package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Arrival;
import dev.hallonia.spike.core.DeathLines;
import dev.hallonia.spike.core.Posture;
import dev.hallonia.spike.core.StartMode;
import dev.hallonia.spike.core.TestWords;
import dev.hallonia.spike.core.TypedWord;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.core.loop.Outcome;
import dev.hallonia.spike.core.loop.OwnerLine;
import dev.hallonia.spike.core.loop.TypedOrder;
import dev.hallonia.spike.paper.body.Appearance;
import dev.hallonia.spike.paper.body.Skins;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.pack.CompanionPack;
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
    /**
     * The subcommands in the order the player is offered them: the orders come from {@link TypedWord}; the words among
     * them that are not orders are on {@code TypedWords.LEAVE_THE_VERSION}.
     */
    private static final List<String> SUBCOMMANDS = List.of(TypedWord.FOLLOW.wire(), TypedWord.HOLD.wire(),
            TypedWord.COME.wire(), "swing", "pose", "skin", "kit", "pack", "trade", "mob", "backlog",
            TypedWord.RESUME.wire(), TypedWord.DROP.wire(), "fresh", "ask", "book");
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
            TypedWord.CRAFT.wire(), new CraftCommand(),
            TypedWord.SMELT.wire(), new SmeltCommand(),
            TypedWord.GATHER.wire(), new GatherCommand());
    private static final String SKIN_USAGE = "skin <own, built-in or player name>";
    private static final String HOW_TO_USE_THEM = " Right-click the companion for their pack, sneak"
            + " and right-click to ask them to make something. They follow on foot; come fetches them when they cannot keep up."
            + " A new order is weighed against the job in hand: follow and hold"
            + " set the job aside, backlog lists what waits, resume sends them back, drop forgets it.";
    /** The demo's help, test commands and all. */
    static final String HELP = "/companion follow | hold | come | swing | pose <pose> | " + SKIN_USAGE
            + " | kit | pack | trade | mob <type> | backlog | resume | drop | " + ASK_USAGE + " | book | fresh."
            + HOW_TO_USE_THEM
            + " The world starts peaceful; mob <type> switches it to easy. fresh makes them as new beside you:"
            + " full health and food; their pack and what they wear stay theirs, and no new kit is given. kit and fresh"
            + " are test commands for operators."
            + also(BEHAVIOUR_COMMANDS.values().stream().map(Subcommand::usage));
    /** The normal start's help (Proposed): the demo's without the test commands ({@link TestWords}). */
    private static final String NORMAL_HELP = "/companion follow | hold | come | " + SKIN_USAGE
            + " | pack | trade | backlog | resume | drop | " + ASK_USAGE + " | book."
            + HOW_TO_USE_THEM
            + also(BEHAVIOUR_COMMANDS.entrySet().stream().map(CompanionCommand::usageForEveryone));

    private static String also(Stream<String> usages) {
        return " Also: " + String.join(" | ", usages.sorted().toList()) + ".";
    }

    /** The word alone where the words after it make it a test command. */
    private static String usageForEveryone(Map.Entry<String, Subcommand> command) {
        String word = command.getKey();
        String usage = command.getValue().usage();
        return TestWords.isTest(List.of(usage.split(" "))) ? word : usage;
    }

    /** What a player is told as they join, and when they type nothing the command knows. */
    static String help(StartMode mode) {
        return mode == StartMode.DEMO ? HELP : NORMAL_HELP;
    }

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
     * What a player who is not an operator is told for kit in a normal start (owner, 2026-12-30, "Use it"): no kit comes in that start,
     * so the demo's second sentence would be false there. The demo and the checks keep {@link #OPERATOR_ONLY_KIT}.
     */
    static final String OPERATOR_ONLY_KIT_NORMAL_START = "Only an operator can give %s a kit: it is a test command.";

    static String operatorOnlyKit(StartMode mode, String companionName) {
        return (mode == StartMode.NORMAL ? OPERATOR_ONLY_KIT_NORMAL_START : OPERATOR_ONLY_KIT).formatted(companionName);
    }

    /**
     * What an operator is told when the kit displaced something (Proposed): each item, with its amount and kind, and
     * where it is now.
     */
    static String kitMovedLine(String name, List<CompanionPack.Moved> moved) {
        List<String> notOn = moved.stream().filter(each -> each.where() == CompanionPack.Where.KEPT)
                .map(CompanionPack.Moved::slot).toList();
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
    private final StartMode mode;
    private final String companionName;
    private final boolean bookShowsPlacesAndWords;

    /** @param companionName what this demo calls its companions: an owner whose companion did not come has no other */
    CompanionCommand(CompanionRoster companions, RequestScreens requests, LoopCompanions loop, StartMode mode,
                     String companionName, boolean bookShowsPlacesAndWords) {
        this.companions = companions;
        this.requests = requests;
        this.loop = loop;
        this.mode = mode;
        this.companionName = companionName;
        this.bookShowsPlacesAndWords = bookShowsPlacesAndWords;
    }

    /**
     * Every word a player can type after {@code /companion}, in the order tab completion offers them: the subcommands,
     * then the behaviour commands sorted. Each is on one of {@link TypedWords}' two lists.
     */
    static List<String> words() {
        return Stream.concat(SUBCOMMANDS.stream(), BEHAVIOUR_COMMANDS.keySet().stream().sorted()).toList();
    }

    private static boolean isAWord(String typed) {
        return words().contains(typed.toLowerCase(Locale.ROOT));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Join the server and run this as a player.");
            return true;
        }
        if (keepsTestWordsFrom(player)) {
            Optional<String> refusal = TestWords.refusal(List.of(args));
            if (refusal.isPresent()) {
                // A slip of the keyboard is no test command: it is answered with what there is.
                player.sendMessage(Component.text(isAWord(args[0]) ? refusal.get() : help(mode)));
                return true;
            }
        }
        DemoCompanion companion = companions.of(player.getUniqueId());
        if (args.length > 0 && args[0].equalsIgnoreCase("book")) {
            // First: it is there while they are dead or away too, and if nobody came the book says why.
            loop.tellBook(player.getUniqueId(), companionName,
                    bookShowsPlacesAndWords, player::isOnline,
                    line -> presentLoginOf(player).sendMessage(Component.text(line)));
            return true;
        }
        if (companion == null || args.length == 0) {
            player.sendMessage(Component.text(help(mode)));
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
        if (word.equals(TypedWord.COME.wire())) {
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
        Optional<String> whyNot = companion.whyNoOrderIsTaken();
        if (whyNot.isPresent()) {
            // Told each time, at once, apart from the line told once after 10 seconds away; nothing changes and no
            // version is raised.
            player.sendMessage(Component.text(whyNot.get()));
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
     * Who has this player's UUID by now: after a rejoin another object than the one that asked, which nobody hears any
     * more. With nobody online, the one given.
     */
    private static Player presentLoginOf(Player player) {
        Player online = player.getServer().getPlayer(player.getUniqueId());
        return online == null ? player : online;
    }

    /** In a normal start the test words are for operators; in the demo they are everyone's, as far as each allows. */
    private boolean keepsTestWordsFrom(CommandSender sender) {
        return mode == StartMode.NORMAL && !sender.isOp();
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
        } else if (!word.equals(TypedWord.COME.wire()) || !companions.bringBack(ownerId)) {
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
            case TOO_FAR_AWAY -> companion.unlessRefused(DeathLines.tooFarAwayLine(companion.name()));
            case WAITING_LINE -> companion.unlessRefused(Arrival.waitingLine(companion.name()));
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
        companion.endWorkInDoubt();
        switch (word) {
            case "swing" -> companion.swing();
            case "pose" -> pose(player, companion, argument);
            case "skin" -> skin(player, companion, argument);
            case "kit" -> {
                // A test command like fresh and mob: an operator may give the kit again; the bread only if the pack has none.
                if (player.isOp()) {
                    if (companion.saysItStandsStill() || companion.refusesToMoveItems()) {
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
                        if (companion.pack().moves().inDoubt()) {
                            // It stopped half way, and the owner has just been told: no claim, no rations, no
                            // dressing, and no write (the finally leaves it to the tick).
                            return Optional.empty();
                        }
                        // The owner is told first: nothing after it can keep the answer from them.
                        if (!moved.isEmpty()) {
                            player.sendMessage(Component.text(kitMovedLine(companion.name(), moved)));
                        }
                        companion.pack().giveRations();
                        companion.dress();
                    } finally {
                        // A displaced piece can go to the owner outside the tick: the write is not left to it, and a
                        // kit piece that throws goes on to the caller (section 10.4). With items in doubt nothing is
                        // written here.
                        if (!companion.pack().moves().inDoubt()) {
                            companions.recordNow(player.getUniqueId());
                        }
                    }
                } else {
                    player.sendMessage(Component.text(operatorOnlyKit(mode, companion.name())));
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
            player.sendMessage(Component.text(help(mode)));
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
        // The first word may be half typed: the words offered for it are filtered below.
        if (args.length > 1 && keepsTestWordsFrom(sender) && TestWords.isTest(List.of(args))) {
            return List.of();
        }
        Stream<String> options = switch (args.length) {
            case 1 -> words().stream()
                    .filter(word -> !keepsTestWordsFrom(sender) || !TestWords.isTest(List.of(word)));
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
