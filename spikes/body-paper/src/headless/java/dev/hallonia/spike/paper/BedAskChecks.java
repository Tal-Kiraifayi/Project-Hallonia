package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.SleepScene.ON_GUARD;
import static dev.hallonia.spike.paper.SleepScene.bed;
import static dev.hallonia.spike.paper.SleepScene.feetCell;
import static dev.hallonia.spike.paper.SleepScene.isMarked;
import static dev.hallonia.spike.paper.SleepScene.isSamePlace;
import static dev.hallonia.spike.paper.SleepScene.liesOnBed;
import static dev.hallonia.spike.paper.SleepScene.standsAtAPostOf;
import static dev.hallonia.spike.paper.SleepScene.verdict;

import com.destroystokyo.paper.event.player.PlayerSetSpawnEvent;
import dev.hallonia.spike.core.BedSide;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.NightBeds;
import dev.hallonia.spike.core.loop.Standstill;
import dev.hallonia.spike.paper.SleepScene.Scene;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.home.Sleep;
import dev.hallonia.spike.paper.player.AskedPlaces;
import dev.hallonia.spike.paper.world.BlockTerrain;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Pose;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityTeleportEvent;

/**
 * A companion sleeps only in a bed its owner may use (issue 511, decision 14). A stand-in for a protection plugin
 * ({@link JudgesOwnersBeds}) answers for the owner, asked by the right click a player makes on a bed. What each demands
 * comes from the ruling: a refused bed is left as one that is taken, it is asked about once a night, a yes is not kept,
 * and all is looked at again after other plugins' listeners ran inside the question.
 * Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five passes.
 */
final class BedAskChecks {
    /** On guard this long, with no bed to go to, it has looked for one twice and had time for a third. */
    private static final int TWO_LOOKS_AND_MORE = 2 * NightBeds.LOOK_AGAIN_AFTER + 100;

    private BedAskChecks() {
    }

    static List<Check> all() {
        return List.of(new RefusedOnlyBed(), new RefusedBedOnTheNextNight(), new RefusedBedBesideAFreeOne(),
                new AllowedBed(),
                new BedChangedDuringTheAsk("bed_a_listener_breaks_during_the_ask_is_not_slept_in", "breaks the bed",
                        BedAskChecks::takeAway),
                new BedChangedDuringTheAsk("bed_a_listener_turns_during_the_ask_is_not_slept_in",
                        "turns the bed round", SleepWalkChecks::turnRound),
                new BedChangedDuringTheAsk("bed_a_player_takes_during_the_ask_is_left_to_them",
                        "puts a player in the bed", SleepScene::markAsAPlayer),
                new BedMovedDuringTheAsk(), new BodyMovedDuringTheAsk(),
                new SleepEndedDuringTheAsk("bed_is_not_marked_for_a_body_killed_during_the_ask",
                        "kills the companion's body", scene -> scene.body.setHealth(0.0)),
                new SleepEndedDuringTheAsk("bed_is_not_marked_for_a_companion_paused_during_the_ask",
                        "pauses the companion, which gets it up", scene -> scene.sleep.wake(scene.body)),
                new HeldDuringTheAsk(), new OwnerAway(false), new OwnerAway(true), new YesIsNotKept(),
                new HeldInTheNight(), new FrozenThroughTheMorning(), new WokenInsideTheMove(true),
                new WokenInsideTheMove(false), new HeldInsideTheMove(), new RespawnPointKeptDuringTheAsk(),
                new RespawnPointSetAfterTheAsk(), new SleepEndedInsideTheWayBack());
    }

    /** Both halves of a bed that {@link SleepScene#bed} made, gone without a drop. */
    private static void takeAway(Block head) {
        head.getRelative(((Bed) head.getBlockData()).getFacing().getOppositeFace()).setType(Material.AIR, false);
        head.setType(Material.AIR, false);
    }

    private static boolean isAMarkedBed(Block head) {
        return head.getBlockData() instanceof Bed && isMarked(head);
    }

    /** A body, its steering and a sleep whose owner is a player the stand-in plugin judges. */
    private abstract static class AskedScene extends Scene implements Listener {
        StandInPlayer player;
        JudgesOwnersBeds plugin;
        /** How often the body was put on a bed, whether or not it stayed there. */
        int movesOntoABed;
        boolean everAsleep;
        private Consumer<EntityTeleportEvent> duringTheMove = event -> { };

        /** The owner's bed in the middle, and the companion 5 blocks off. */
        final void beginAsked(Arena arena) {
            begin(arena, bed(arena, 0, 1, 0, true), -6, 1);
            player = new StandInPlayer(body.getLocation());
            sleep = new Sleep(arena.beds, () -> new AskedPlaces(player.asPlayer()), () -> true, said::add);
            plugin = new JudgesOwnersBeds(player.id()).listen();
            Checks.listen(this);
        }

        @EventHandler
        public void onTeleport(EntityTeleportEvent event) {
            if (event.getEntity().equals(body) && event.getTo() != null
                    && event.getTo().getBlock().getBlockData() instanceof Bed) {
                movesOntoABed++;
                Consumer<EntityTeleportEvent> work = duringTheMove;
                duringTheMove = same -> { };
                work.accept(event);
            }
        }

        /** What another plugin's listener does inside the next move onto a bed, once. */
        final void duringTheNextMove(Consumer<EntityTeleportEvent> listenersWork) {
            duringTheMove = listenersWork;
        }

        /** Called every tick after the sleep's own. */
        abstract Outcome judge(Arena arena, int tick);

        @Override
        public final Outcome tick(Arena arena, int tick) {
            tickSleep();
            everAsleep |= sleep.isAsleep();
            Outcome outcome = judge(arena, tick);
            if (outcome != null) {
                end();
            }
            return outcome;
        }

        /** Nothing was asked in a wrong way; what differs is in the detail. */
        final Outcome judged(boolean asExpected, String detail) {
            return verdict(asExpected && plugin.strays().isEmpty(), Checks.fmt("%s; beds asked about: %s; wrong"
                    + " questions: %s; put on a bed %d time(s); log: %s", detail, plugin.asked(), plugin.strays(),
                    movesOntoABed, log()));
        }

        final boolean isOnGuard() {
            return !said.isEmpty() && said.getLast().equals(ON_GUARD);
        }

        final boolean isAwakeAtAPost() {
            return !sleep.isAsleep() && body.hasGravity() && standsAtAPostOf(body.getLocation(), ownerBed);
        }

        final boolean liesIn(Block head) {
            return sleep.isAsleep() && liesOnBed(body.getLocation(), head) && isAMarkedBed(head);
        }

        /** Safe to call again. Up first, so that no bed stays marked. */
        private void end() {
            if (plugin != null) {
                plugin.stop();
            }
            HandlerList.unregisterAll(this);
            sleep.wake(body);
        }

        @Override
        public int timeoutTicks() {
            return 500;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            end();
            return Outcome.fail("timed out; beds asked about: " + plugin.asked() + "; log: " + log());
        }

        @Override
        public void onThrow(Arena arena) {
            end();
        }
    }

    /** The same with one empty bed, 3 blocks from the owner's. */
    private abstract static class OneBed extends AskedScene {
        Block emptyBed;

        @Override
        public void start(Arena arena) {
            emptyBed = bed(arena, 0, 1, 3, false);
            beginAsked(arena);
            script(arena);
        }

        /** What the plugin says, and what happens while it is asked. */
        abstract void script(Arena arena);
    }

    /** The demo companion, whose owner is a player the stand-in plugin judges, with one empty bed in reach. */
    private abstract static class AskedCompanion extends ScriptedCompanionCheck {
        private static final int OWNER_TO_BED_AT = 5;
        Block ownerBed;
        Block emptyBed;
        JudgesOwnersBeds plugin;
        /** How often the empty bed went from free to marked, seen after each tick of the companion. */
        int timesMarked;
        boolean everAsleep;
        private boolean wasMarked;

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, -1, 1, 0, true);
            emptyBed = bed(arena, 4, 1, 3, false);
            startCompanion(arena, -6, 0);
            StandInPlayer player = new StandInPlayer(owner.location());
            owner.asksAs(player.asPlayer());
            plugin = new JudgesOwnersBeds(player.id()).listen();
            script();
        }

        abstract void script();

        abstract Outcome judge(int tick);

        @Override
        final Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBed);
            }
            boolean marked = isMarked(emptyBed);
            timesMarked += marked && !wasMarked ? 1 : 0;
            wasMarked = marked;
            everAsleep |= has(Pose.SLEEPING) || timesSaid("asleep in a bed") > 0;
            Outcome outcome = judge(tick);
            if (outcome != null) {
                stopListening();
            }
            return outcome;
        }

        void stopListening() {
            if (plugin != null) {
                plugin.stop();
            }
        }

        /** It never lay in the bed, which was asked about once, and its owner was told nothing of beds. */
        final Outcome leftAlone(boolean asExpected, String detail) {
            boolean toldOfABed = owner.told().stream()
                    .anyMatch(line -> line.matches(".*\\bbeds?\\b.*") || line.contains("may not"));
            return verdict(asExpected && plugin.asked().equals(List.of(emptyBed)) && plugin.strays().isEmpty()
                    && timesMarked == 0 && !everAsleep && !toldOfABed, Checks.fmt("%s; beds asked about: %s, 1 question"
                    + " asked; wrong questions: %s; the bed was marked %d time(s), 0 asked; ever asleep: %b; owner"
                    + " told: %s; log: %s", detail, plugin.asked(), plugin.strays(), timesMarked, everAsleep,
                    owner.told(), log()));
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            stopListening();
            return Outcome.fail("timed out; beds asked about: " + plugin.asked() + "; log: " + log());
        }

        @Override
        public void onThrow(Arena arena) {
            stopListening();
        }
    }

    private static final class RefusedOnlyBed extends AskedCompanion {
        private int onGuardAt = -1;

        @Override
        public String id() {
            return "refused_only_bed_is_asked_about_once_a_night_and_left";
        }

        @Override
        public String claim() {
            return "Where a plugin refuses its owner's right click on the only empty bed, the demo companion asks once,"
                    + " stands guard at a post by its owner's bed, awake, for as long as two looks for a bed and more,"
                    + " never marks the bed, and its owner is told nothing of it";
        }

        @Override
        void script() {
            plugin.refuses(head -> true);
        }

        @Override
        Outcome judge(int tick) {
            if (onGuardAt < 0) {
                onGuardAt = timesSaid(ON_GUARD) > 0 ? tick : -1;
                return null;
            }
            if (tick < onGuardAt + TWO_LOOKS_AND_MORE) {
                return null;
            }
            boolean atAPost = standsAtAPostOf(body().getLocation(), ownerBed);
            return leftAlone(atAPost, Checks.fmt("on guard at tick %d, and %d ticks on at a post by its owner's bed:"
                    + " %b",
                    onGuardAt, TWO_LOOKS_AND_MORE, atAPost));
        }
    }

    /** The owner gets up and lies down again, and meanwhile was given the right to the bed. */
    private static final class RefusedBedOnTheNextNight extends OneBed {
        private int nextNightAt = -1;

        @Override
        public String id() {
            return "refused_bed_is_asked_about_again_the_next_night";
        }

        @Override
        public String claim() {
            return "A bed refused on one night, and allowed once its owner has got up: on the next night the companion"
                    + " asks about it again and lies in it";
        }

        @Override
        void script(Arena arena) {
            plugin.refuses(head -> true);
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (nextNightAt < 0) {
                if (isOnGuard()) {
                    nextNightAt = tick;
                    plugin.refuses(head -> false);
                    sleep.ownerInBed(false);
                    sleep.leave(body, steering);
                }
                return null;
            }
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean inIt = liesIn(emptyBed);
            return judged(inIt && plugin.asked().equals(List.of(emptyBed, emptyBed)), Checks.fmt("the next night began"
                    + " at tick %d; lay down at tick %d in the bed, marked: %b", nextNightAt, tick, inIt));
        }
    }

    private static final class RefusedBedBesideAFreeOne extends AskedScene {
        private Block refusedBed;
        private Block freeBed;
        private boolean refusedIsNearer;
        private boolean refusedEverMarked;

        @Override
        public String id() {
            return "refused_bed_is_left_for_the_free_one";
        }

        @Override
        public String claim() {
            return "Where a plugin refuses its owner the nearest empty bed and allows the next, the companion asks once"
                    + " about each, never marks the first, does not go on guard, and lies in the second";
        }

        @Override
        public void start(Arena arena) {
            refusedBed = bed(arena, 0, 1, 3, false);
            freeBed = bed(arena, 0, 1, -3, false);
            beginAsked(arena);
            refusedIsNearer = refusedBed.equals(Sleep.nearestEmptyBed(body.getLocation(), ownerBed));
            plugin.refuses(refusedBed::equals);
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            refusedEverMarked |= isMarked(refusedBed);
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean inTheFree = liesIn(freeBed);
            return judged(refusedIsNearer && inTheFree && !refusedEverMarked && movesOntoABed == 1
                    && !said.contains(ON_GUARD) && plugin.asked().equals(List.of(refusedBed, freeBed)),
                    Checks.fmt("the refused bed is the nearer: %b; lay down at tick %d in the free one, marked: %b; the"
                            + " refused one was ever marked: %b", refusedIsNearer, tick, inTheFree, refusedEverMarked));
        }
    }

    private static final class AllowedBed extends OneBed {
        private static final int ASLEEP_FOR = 40;
        private boolean besideIt;
        private boolean markedDuringTheAsk;
        private boolean asleepDuringTheAsk;
        private int asleepAt = -1;

        @Override
        public String id() {
            return "allowed_bed_is_asked_about_once_from_beside_it_and_slept_in";
        }

        @Override
        public String claim() {
            return "Where a plugin allows its owner the bed, the companion asks once, with a right click on the bed's"
                    + " head and no event that says its owner goes to bed, as it stands beside the bed and before the"
                    + " bed is marked; it lies in it, and asks nothing more while it sleeps";
        }

        @Override
        void script(Arena arena) {
            plugin.duringTheNextAsk(head -> {
                besideIt = BedSide.isBeside(new BlockTerrain(arena.world),
                        new Cell(head.getX(), head.getY(), head.getZ()), 1, 0, feetCell(body.getLocation()));
                markedDuringTheAsk = isMarked(head);
                asleepDuringTheAsk = sleep.isAsleep();
            });
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (asleepAt < 0) {
                asleepAt = sleep.isAsleep() ? tick : -1;
                return null;
            }
            if (tick < asleepAt + ASLEEP_FOR) {
                return null;
            }
            boolean inIt = liesIn(emptyBed);
            return judged(besideIt && !markedDuringTheAsk && !asleepDuringTheAsk && inIt
                    && plugin.asked().equals(List.of(emptyBed)), Checks.fmt("as it asked it stood beside the bed: %b,"
                    + " the bed was marked: %b, it was asleep: %b; lay down at tick %d and %d ticks on lies in it,"
                    + " marked: %b", besideIt, markedDuringTheAsk, asleepDuringTheAsk, asleepAt, ASLEEP_FOR, inIt));
        }
    }

    /**
     * The plugin allows it, and the bed is another by then. The body is not even put on it: the look after the move
     * onto a bed is another check's ({@code sleep_bed_turned_in_the_move}).
     */
    private static final class BedChangedDuringTheAsk extends OneBed {
        private final String id;
        private final String what;
        private final Consumer<Block> listenersWork;
        private BlockData asTheListenerLeftIt;

        BedChangedDuringTheAsk(String id, String what, Consumer<Block> listenersWork) {
            this.id = id;
            this.what = what;
            this.listenersWork = listenersWork;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "Where a listener " + what + " inside the question and allows it, the companion is not put on the"
                    + " bed, leaves the block as the listener left it, and stands guard at a post by its owner's bed";
        }

        @Override
        void script(Arena arena) {
            plugin.duringTheNextAsk(head -> {
                listenersWork.accept(head);
                asTheListenerLeftIt = head.getBlockData();
            });
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (!isOnGuard()) {
                return null;
            }
            boolean untouched = emptyBed.getBlockData().equals(asTheListenerLeftIt);
            boolean atAPost = isAwakeAtAPost();
            return judged(untouched && atAPost && !everAsleep && movesOntoABed == 0
                    && plugin.asked().equals(List.of(emptyBed)), Checks.fmt("the block is as the listener left it: %b;"
                    + " on guard at tick %d at a post, awake: %b; ever asleep: %b", untouched, tick, atAPost,
                    everAsleep));
        }
    }

    /** The bed stands elsewhere after the question: that is another bed, with a question of its own. */
    private static final class BedMovedDuringTheAsk extends OneBed {
        private Block movedTo;

        @Override
        public String id() {
            return "bed_a_listener_moves_during_the_ask_is_asked_about_where_it_stands";
        }

        @Override
        public String claim() {
            return "Where a listener moves the bed to the other side of its owner's inside the question and allows it,"
                    + " the companion is not put where the bed was; it asks about the bed where it stands now and lies"
                    + " in it there";
        }

        @Override
        void script(Arena arena) {
            plugin.duringTheNextAsk(head -> {
                takeAway(head);
                movedTo = bed(arena, 0, 1, -3, false);
            });
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean inIt = movedTo != null && liesIn(movedTo);
            boolean oldPlaceIsBare = emptyBed.getType() == Material.AIR;
            return judged(inIt && oldPlaceIsBare && movesOntoABed == 1
                    && plugin.asked().equals(List.of(emptyBed, movedTo)), Checks.fmt("lay down at tick %d in the bed"
                    + " where it stands now, marked: %b; the old place is bare: %b", tick, inIt, oldPlaceIsBare));
        }
    }

    /** Else it would be put on the bed from across the room. */
    private static final class BodyMovedDuringTheAsk extends OneBed {
        private Location elsewhere;

        @Override
        public String id() {
            return "body_a_listener_moves_during_the_ask_is_not_put_on_the_bed";
        }

        @Override
        public String claim() {
            return "Where a listener moves the companion's body away inside the question and allows it, the companion"
                    + " is where the listener put it at the end of that tick, awake, and the bed is not marked";
        }

        @Override
        void script(Arena arena) {
            elsewhere = arena.at(-10, -4, Arena.FACING_PLUS_X);
            plugin.duringTheNextAsk(head -> body.teleport(elsewhere));
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (plugin.asked().isEmpty()) {
                return null;
            }
            boolean whereItWasPut = isSamePlace(body.getLocation(), elsewhere);
            return judged(whereItWasPut && !everAsleep && !isMarked(emptyBed) && body.hasGravity()
                    && movesOntoABed == 0, Checks.fmt("asked at tick %d, after which it is where the listener put it:"
                    + " %b; asleep: %b; the bed is marked: %b", tick, whereItWasPut, everAsleep, isMarked(emptyBed)));
        }
    }

    /** What ends a sleep from outside while the question is open: the answer is then for nobody. */
    private static final class SleepEndedDuringTheAsk extends OneBed {
        private final String id;
        private final String what;
        private final Consumer<Scene> listenersWork;

        SleepEndedDuringTheAsk(String id, String what, Consumer<Scene> listenersWork) {
            this.id = id;
            this.what = what;
            this.listenersWork = listenersWork;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String claim() {
            return "Where a listener " + what + " inside the question and allows it, at the end of that tick the"
                    + " companion is not asleep, was not put on the bed, and the bed is not marked";
        }

        @Override
        void script(Arena arena) {
            plugin.duringTheNextAsk(head -> listenersWork.accept(this));
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (plugin.asked().isEmpty()) {
                return null;
            }
            boolean marked = isMarked(emptyBed);
            return judged(!everAsleep && !marked && movesOntoABed == 0 && plugin.asked().size() == 1,
                    Checks.fmt("asked at tick %d, after which it is asleep: %b; the bed is marked: %b", tick,
                            everAsleep, marked));
        }
    }

    /** The order is obeyed inside the question; the sleep itself hears of it on the next tick only. */
    private static final class HeldDuringTheAsk extends AskedCompanion {
        private static final int HOLDS_FOR = 40;
        private int askedAt = -1;

        @Override
        public String id() {
            return "bed_is_not_slept_in_when_its_owner_says_hold_during_the_ask";
        }

        @Override
        public String claim() {
            return "Where a listener has the demo companion told to hold inside the question and allows it, the"
                    + " companion never lies down and holds, awake, and the bed is never marked";
        }

        @Override
        void script() {
            plugin.duringTheNextAsk(head -> companion.order(Stance.Order.HOLD));
        }

        @Override
        Outcome judge(int tick) {
            if (askedAt < 0) {
                askedAt = plugin.asked().isEmpty() ? -1 : tick;
                return null;
            }
            return tick < askedAt + HOLDS_FOR ? null
                    : leftAlone(timesSaid(ON_GUARD) == 0, Checks.fmt("told to hold at tick %d; went on guard %d time(s)"
                            + " in the %d ticks after", askedAt, timesSaid(ON_GUARD), HOLDS_FOR));
        }
    }

    /**
     * Away before the companion asks, or taken away by a listener inside the question that then allows. It is a no, and
     * no refusal: with the player back, the next look for a bed asks again.
     */
    private static final class OwnerAway extends OneBed {
        private final boolean duringTheAsk;
        private Location here;
        private World elsewhere;
        private int onGuardAt = -1;
        private int askedWhileAway;
        private boolean leftAlone;

        OwnerAway(boolean duringTheAsk) {
            this.duringTheAsk = duringTheAsk;
        }

        @Override
        public String id() {
            return duringTheAsk ? "bed_of_an_owner_moved_away_during_the_ask_is_left_for_the_round"
                    : "bed_of_an_owner_who_cannot_be_asked_is_left_for_the_round";
        }

        @Override
        public String claim() {
            return (duringTheAsk ? "A listener moves the player whose rights are asked to another world inside the"
                    + " question and allows it:" : "The player whose rights are asked is in another world as the"
                    + " companion gets to the bed: no event is raised,") + " the companion goes on guard and the bed is"
                    + " not marked; with the player back it asks at a later look and lies in the bed";
        }

        @Override
        public int timeoutTicks() {
            return 900;
        }

        @Override
        void script(Arena arena) {
            here = body.getLocation();
            elsewhere = Bukkit.getWorlds().stream().filter(world -> !world.equals(arena.world)).findFirst()
                    .orElse(null);
            if (elsewhere != null && duringTheAsk) {
                plugin.duringTheNextAsk(head -> player.moveTo(elsewhere.getSpawnLocation()));
            } else if (elsewhere != null) {
                player.moveTo(elsewhere.getSpawnLocation());
            }
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (onGuardAt < 0) {
                if (isOnGuard()) {
                    onGuardAt = tick;
                    askedWhileAway = plugin.asked().size();
                    leftAlone = isAwakeAtAPost() && !everAsleep && !isMarked(emptyBed) && movesOntoABed == 0;
                    player.moveTo(here);
                }
                return everAsleep ? judged(false, "it lay down at tick " + tick + " with the player away") : null;
            }
            if (!sleep.isAsleep()) {
                return null;
            }
            int expectedWhileAway = duringTheAsk ? 1 : 0;
            boolean inIt = liesIn(emptyBed);
            return judged(elsewhere != null && leftAlone && askedWhileAway == expectedWhileAway && inIt
                    && plugin.asked().size() == expectedWhileAway + 1, Checks.fmt("another world: %s; on guard at tick"
                    + " %d, awake, the bed left alone: %b, questions by then: %d, %d asked; the player back, it lay"
                    + " down at tick %d in the bed, marked: %b", elsewhere, onGuardAt, leftAlone, askedWhileAway,
                    expectedWhileAway, tick, inIt));
        }
    }

    /** It gets up, as for a fight, which leaves it away from the bed; the place was claimed while it slept. */
    private static final class YesIsNotKept extends OneBed {
        private Location start;
        private int upAt = -1;
        private boolean sleptInIt;

        @Override
        public String id() {
            return "allowed_bed_is_asked_about_again_after_a_fight";
        }

        @Override
        public String claim() {
            return "Asleep in a bed the plugin allowed, then up as for a fight, and the bed refused from then on: the"
                    + " companion goes back to it, asks again, does not lie in it, and stands guard";
        }

        @Override
        void script(Arena arena) {
            start = body.getLocation();
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (upAt < 0) {
                if (sleep.isAsleep()) {
                    upAt = tick;
                    sleptInIt = liesIn(emptyBed);
                    plugin.refuses(head -> true);
                    sleep.wake(body);
                    steering.putAt(start);
                }
                return null;
            }
            if (sleep.isAsleep()) {
                return judged(false, "it lay down again at tick " + tick + " in a bed that is refused");
            }
            if (!isOnGuard()) {
                return null;
            }
            boolean atAPost = isAwakeAtAPost();
            boolean marked = isMarked(emptyBed);
            return judged(sleptInIt && atAPost && !marked && movesOntoABed == 1
                    && plugin.asked().equals(List.of(emptyBed, emptyBed)), Checks.fmt("it slept in the bed: %b, and was"
                    + " got up at tick %d; on guard at tick %d at a post, awake: %b; the bed is marked: %b", sleptInIt,
                    upAt, tick, atAPost, marked));
        }
    }

    /** A hold is no morning: the owner lies in bed all the while, and the plugin would allow the bed by then. */
    private static final class HeldInTheNight extends AskedCompanion {
        private static final int HELD_FOR = 5;
        private int heldAt = -1;

        @Override
        public String id() {
            return "refused_bed_stays_refused_through_a_hold_in_the_same_night";
        }

        @Override
        public String claim() {
            return "The only empty bed refused, then the demo companion told to hold for 5 ticks and to follow again"
                    + " with its owner in bed all the while, and the bed allowed from the hold on: for two looks for a"
                    + " bed and more it asks no second time, never marks the bed, and stands guard again";
        }

        @Override
        void script() {
            plugin.refuses(head -> true);
        }

        @Override
        Outcome judge(int tick) {
            if (heldAt < 0) {
                if (timesSaid(ON_GUARD) > 0) {
                    heldAt = tick;
                    plugin.refuses(head -> false);
                    companion.order(Stance.Order.HOLD);
                }
                return null;
            }
            if (tick == heldAt + HELD_FOR) {
                companion.order(Stance.Order.FOLLOW);
            }
            if (tick < heldAt + HELD_FOR + TWO_LOOKS_AND_MORE) {
                return null;
            }
            boolean atAPost = standsAtAPostOf(body().getLocation(), ownerBed);
            return leftAlone(atAPost && timesSaid(ON_GUARD) == 2, Checks.fmt("held at tick %d for %d ticks; went on"
                    + " guard %d time(s), 2 asked, and %d ticks on at a post by its owner's bed: %b", heldAt, HELD_FOR,
                    timesSaid(ON_GUARD), TWO_LOOKS_AND_MORE, atAPost));
        }
    }

    /** The morning passes while the companion stands still, as it does when its pack cannot be saved. */
    private static final class FrozenThroughTheMorning extends AskedCompanion {
        private static final int STEP = 5;
        private static final int ASLEEP_FOR = 20;
        private int frozenAt = -1;
        private boolean frozen;
        private int askedBeforeTheThaw;
        private int asleepAt = -1;

        @Override
        public String id() {
            return "refused_bed_is_asked_about_again_after_a_morning_spent_frozen";
        }

        @Override
        public String claim() {
            return "The only empty bed refused, then the demo companion stands still while its owner gets up, is"
                    + " allowed the bed and lies down again: once it moves again it asks one more time, marks the bed"
                    + " once and lies in it";
        }

        @Override
        void script() {
            plugin.refuses(head -> true);
            companion.pack().standsStillWhile(() -> frozen ? Optional.of(Standstill.packNotSaved()) : Optional.empty());
        }

        @Override
        Outcome judge(int tick) {
            if (frozenAt < 0) {
                if (timesSaid(ON_GUARD) > 0) {
                    frozenAt = tick;
                    frozen = true;
                }
                return null;
            }
            if (tick == frozenAt + STEP) {
                owner.moveTo(owner.location());
                plugin.refuses(head -> false);
            } else if (tick == frozenAt + 2 * STEP) {
                owner.lieIn(ownerBed);
            } else if (tick == frozenAt + 3 * STEP) {
                askedBeforeTheThaw = plugin.asked().size();
                frozen = false;
            }
            if (asleepAt < 0) {
                asleepAt = has(Pose.SLEEPING) ? tick : -1;
                return null;
            }
            if (tick < asleepAt + ASLEEP_FOR) {
                return null;
            }
            boolean inIt = has(Pose.SLEEPING) && liesOnBed(body().getLocation(), emptyBed) && isAMarkedBed(emptyBed);
            return verdict(inIt && timesMarked == 1 && askedBeforeTheThaw == 1 && plugin.strays().isEmpty()
                    && plugin.asked().equals(List.of(emptyBed, emptyBed)), Checks.fmt("stood still from tick %d for %d"
                    + " ticks, questions by then: %d, 1 asked; asleep at tick %d, and %d ticks on in the bed: %b; beds"
                    + " asked about: %s, 2 questions asked; the bed was marked %d time(s), 1 asked; wrong questions:"
                    + " %s; log: %s", frozenAt, 3 * STEP, askedBeforeTheThaw, asleepAt, ASLEEP_FOR, inIt,
                    plugin.asked(), timesMarked, plugin.strays(), log()));
        }
    }

    /** What putting the companion away does to its sleep, by a listener of the move, which is allowed or cancelled. */
    private static final class WokenInsideTheMove extends OneBed {
        private final boolean allowed;
        private Location start;
        private int movedAt = -1;
        private boolean leftAlone;

        WokenInsideTheMove(boolean allowed) {
            this.allowed = allowed;
        }

        @Override
        public String id() {
            return allowed ? "bed_is_left_alone_by_a_sleep_ended_inside_an_allowed_move_onto_it"
                    : "bed_is_left_alone_by_a_sleep_ended_inside_a_cancelled_move_onto_it";
        }

        @Override
        public String claim() {
            return "Where a listener ends the companion's sleep inside the move onto the bed and "
                    + (allowed ? "allows" : "cancels") + " the move, nothing throws, at the end of that tick it is"
                    + " awake with its gravity and the bed is not marked; the bed is not closed either: sent there"
                    + " again it asks a second time and lies in it";
        }

        @Override
        void script(Arena arena) {
            start = body.getLocation();
            duringTheNextMove(event -> {
                event.setCancelled(!allowed);
                sleep.ownerInBed(false);
                sleep.wake(body);
            });
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (movedAt < 0) {
                if (movesOntoABed > 0) {
                    movedAt = tick;
                    leftAlone = !sleep.isAsleep() && !isMarked(emptyBed) && body.hasGravity();
                    steering.putAt(start);
                }
                return null;
            }
            if (!sleep.isAsleep()) {
                return null;
            }
            boolean inIt = liesIn(emptyBed);
            return judged(leftAlone && inIt && movesOntoABed == 2
                    && plugin.asked().equals(List.of(emptyBed, emptyBed)), Checks.fmt("the sleep ended inside the move"
                    + " at tick %d, after which it was awake, with its gravity, and the bed free: %b; lay down at tick"
                    + " %d in the bed, marked: %b", movedAt, leftAlone, tick, inIt));
        }
    }

    /** The order is obeyed inside the move; the sleep itself hears of it on the next tick only. */
    private static final class HeldInsideTheMove extends AskedCompanion implements Listener {
        private static final int HOLDS_FOR = 40;
        private boolean told;
        private int heldAt = -1;

        @Override
        public String id() {
            return "bed_is_not_marked_when_its_owner_says_hold_inside_the_move_onto_it";
        }

        @Override
        public String claim() {
            return "Where a listener has the demo companion told to hold inside the move onto the bed, the companion"
                    + " holds, awake, and the bed is not marked at the end of any tick";
        }

        @Override
        void script() {
            Checks.listen(this);
        }

        @EventHandler
        public void onTeleport(EntityTeleportEvent event) {
            if (!told && event.getEntity().equals(body()) && event.getTo() != null
                    && event.getTo().getBlock().getBlockData() instanceof Bed) {
                told = true;
                companion.order(Stance.Order.HOLD);
            }
        }

        @Override
        void stopListening() {
            super.stopListening();
            HandlerList.unregisterAll(this);
        }

        @Override
        Outcome judge(int tick) {
            if (heldAt < 0) {
                heldAt = told ? tick : -1;
                return null;
            }
            return tick < heldAt + HOLDS_FOR ? null
                    : leftAlone(timesSaid(ON_GUARD) == 0, Checks.fmt("told to hold inside the move at tick %d; went on"
                            + " guard %d time(s) in the %d ticks after", heldAt, timesSaid(ON_GUARD), HOLDS_FOR));
        }
    }

    /** A new respawn point for the owner or another player, as a plugin sets one: the event is raised and read back. */
    private static PlayerSetSpawnEvent setsRespawnPoint(StandInPlayer who, Location at) {
        PlayerSetSpawnEvent set = new PlayerSetSpawnEvent(who.asPlayer(), PlayerSetSpawnEvent.Cause.PLUGIN, at, false,
                false, Component.empty());
        set.callEvent();
        return set;
    }

    /** Exactly the owner's respawn points the check itself raised are strays: {@code raised} of them, no other. */
    private static boolean areOnlySpawnPointsSet(JudgesOwnersBeds plugin, int raised) {
        return plugin.strays().equals(Collections.nCopies(raised, "PlayerSetSpawnEvent in the owner's name"));
    }

    /** What EssentialsX does with the click: a respawn point for the owner, and one for a player who is not. */
    private static final class RespawnPointKeptDuringTheAsk extends OneBed {
        private PlayerSetSpawnEvent ownersSet;
        private PlayerSetSpawnEvent othersSet;

        @Override
        public String id() {
            return "respawn_point_a_plugin_sets_during_the_ask_stays";
        }

        @Override
        public String claim() {
            return "Where a listener of the click sets the owner's respawn point inside the question, that is"
                    + " cancelled, while one it sets for another player at the same time is not";
        }

        @Override
        void script(Arena arena) {
            plugin.duringTheNextAsk(head -> {
                ownersSet = setsRespawnPoint(player, body.getLocation());
                othersSet = setsRespawnPoint(new StandInPlayer(body.getLocation()), body.getLocation());
            });
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (plugin.asked().isEmpty()) {
                return null;
            }
            boolean ownersKept = ownersSet != null && ownersSet.isCancelled();
            boolean othersLeft = othersSet != null && !othersSet.isCancelled();
            return verdict(ownersKept && othersLeft && areOnlySpawnPointsSet(plugin, 1)
                    && plugin.asked().equals(List.of(emptyBed)), Checks.fmt("asked at tick %d; the owner's respawn"
                    + " point set inside the question was cancelled: %b; another player's was left alone: %b; beds"
                    + " asked about: %s; wrong questions: %s; log: %s", tick, ownersKept, othersLeft, plugin.asked(),
                    plugin.strays(), log()));
        }
    }

    /** The owner's own respawn point, set when no question is open, is theirs to set. */
    private static final class RespawnPointSetAfterTheAsk extends OneBed {
        private int askedAt = -1;

        @Override
        public String id() {
            return "respawn_point_set_after_the_ask_is_not_touched";
        }

        @Override
        public String claim() {
            return "A respawn point set for the owner on a tick after the question is not cancelled";
        }

        @Override
        void script(Arena arena) {
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (askedAt < 0) {
                askedAt = plugin.asked().isEmpty() ? -1 : tick;
                return null;
            }
            if (tick == askedAt) {
                return null;
            }
            PlayerSetSpawnEvent set = setsRespawnPoint(player, body.getLocation());
            return verdict(!set.isCancelled() && areOnlySpawnPointsSet(plugin, 1)
                    && plugin.asked().equals(List.of(emptyBed)), Checks.fmt("asked at tick %d; the owner's respawn"
                    + " point set at tick %d was cancelled: %b; beds asked about: %s; wrong questions: %s; log: %s",
                    askedAt, tick, set.isCancelled(), plugin.asked(), plugin.strays(), log()));
        }
    }

    /** The bed is turned round during the move onto it, so the body is put back, and the sleep ends in that move. */
    private static final class SleepEndedInsideTheWayBack extends OneBed {
        private boolean endedInTheWayBack;

        @Override
        public String id() {
            return "bed_is_not_marked_when_the_sleep_ends_inside_the_way_back";
        }

        @Override
        public String claim() {
            return "Where a listener turns the bed round inside the move onto it and allows it, and ends the"
                    + " companion's sleep inside the move back to the floor, nothing throws, at the end of that tick"
                    + " it is awake with its gravity and the bed is not marked";
        }

        @Override
        void script(Arena arena) {
            duringTheNextMove(event -> SleepWalkChecks.turnRound(emptyBed));
        }

        @EventHandler
        public void onTeleportBack(EntityTeleportEvent event) {
            if (movesOntoABed > 0 && !endedInTheWayBack && event.getEntity().equals(body) && event.getTo() != null
                    && !(event.getTo().getBlock().getBlockData() instanceof Bed)) {
                endedInTheWayBack = true;
                sleep.ownerInBed(false);
                sleep.wake(body);
            }
        }

        @Override
        Outcome judge(Arena arena, int tick) {
            if (!endedInTheWayBack) {
                return null;
            }
            boolean marked = isMarked(emptyBed);
            boolean awake = !sleep.isAsleep() && !everAsleep;
            return judged(awake && body.hasGravity() && !marked && movesOntoABed == 1
                    && plugin.asked().equals(List.of(emptyBed)), Checks.fmt("the sleep ended inside the way back at"
                    + " tick %d; awake: %b; gravity: %b; the bed is marked: %b", tick, awake, body.hasGravity(),
                    marked));
        }
    }
}
