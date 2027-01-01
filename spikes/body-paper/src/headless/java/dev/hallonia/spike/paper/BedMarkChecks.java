package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.SleepScene.bed;
import static dev.hallonia.spike.paper.SleepScene.isMarked;
import static dev.hallonia.spike.paper.SleepScene.liesOnBed;

import dev.hallonia.spike.core.BedMark;
import dev.hallonia.spike.core.BodyPresence;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.paper.home.Sleep;
import dev.hallonia.spike.paper.home.WorldBeds;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Pose;
import org.bukkit.entity.Villager;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * No bed a companion marked stays marked when the companion can no longer give it back itself (issue #44,
 * docs/lie-down-in-a-bed-design.md, D8): removed while its area is away, asleep in a second bed while the first is
 * away, or stopped with the server before it could. The unload itself is in {@link SleepWalkChecks}.
 *
 * <p>The first four passed in five full runs of five on 2026-12-26, on 73aae51b (run 51996715669, includes 9623bd4f):
 * Tested. Since then the first asks for a bed slept in too, and the last three are new; all seven are Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five passes.
 */
final class BedMarkChecks {
    private static final String UNLOADED = BodyPresence.UNLOADED_PREFIX;
    private static final int OWNER_TO_BED_AT = 5;
    private static final int ASLEEP_FOR = 5;
    /** The checks' own cap for a companion to walk to a bed on a small floor and lie down. */
    private static final int LIES_WITHIN = 120;

    private BedMarkChecks() {
    }

    /**
     * The look at the start goes through every loaded chunk, and the checks start in the list's order, none before
     * the one before it: so its check comes before the one that stages a mark left in a far chunk, which it would else
     * give back.
     */
    static List<Check> all() {
        return List.of(new LeftByAStopSeenAtTheStart(), new LeftByAStop(), new RemovedWhileItsAreaIsAway(),
                new SecondBedWhileTheFirstIsAway(), new RecordFromAnotherChunk(), new ReplacedAndSleptIn(),
                new CalledWhileAsleep());
    }

    private static WorldBeds beds() {
        return JavaPlugin.getPlugin(SpikePlugin.class).worldBeds();
    }

    private static List<BedMark> recordedBy(Block head) {
        return beds().recordedIn(head.getChunk());
    }

    /** What a hard stop leaves of a sleeper in this marked bed: the record, and nobody who holds the mark. */
    private static void leaveARecordOf(Block head) {
        beds().record(WorldBeds.markOf(head));
    }

    /**
     * A villager asleep in this bed, by the game's own sleep: no check can put a real player in a bed, as none is on
     * the server ({@link SpikeRun}). With no mind of its own it does not get up. The arena takes it away.
     */
    private static Villager sleeperIn(Arena arena, Block head) {
        Villager sleeper = arena.track(arena.world.spawn(head.getLocation().add(0.5, 1.0, 0.5), Villager.class));
        sleeper.setAI(false);
        sleeper.sleep(head.getLocation());
        return sleeper;
    }

    /** The plugin's look at the start, asked again by the check on beds of its own arena. */
    private static final class LeftByAStopSeenAtTheStart implements Check {
        private Block left;
        private Block someoneElses;
        private Block sleptIn;
        private Villager sleeper;

        @Override
        public String id() {
            return "bed_mark_left_by_a_stop_is_undone_at_the_start";
        }

        @Override
        public String claim() {
            return "Looking through the loaded chunks as the plugin does when it starts, a bed that a companion of an "
                    + "earlier run left marked is free again and its record gone; a bed marked by someone else stays "
                    + "marked, and so does one with such a record that someone sleeps in";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
            left = bed(arena, 0, 1, 0, true);
            someoneElses = bed(arena, 0, 1, 3, true);
            sleptIn = bed(arena, 0, 1, -3, false);
            sleeper = sleeperIn(arena, sleptIn);
            leaveARecordOf(left);
            leaveARecordOf(sleptIn);
            boolean staged = isMarked(left) && isMarked(sleptIn) && sleeper.isSleeping()
                    && recordedBy(left).contains(WorldBeds.markOf(left))
                    && recordedBy(sleptIn).contains(WorldBeds.markOf(sleptIn));
            if (!staged) {
                throw new IllegalStateException("cannot stage a bed left marked with its record");
            }
            JavaPlugin.getPlugin(SpikePlugin.class).bedMarkUpkeep().atStart(List.of(arena.world));
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            boolean free = !isMarked(left);
            boolean othersStays = isMarked(someoneElses);
            boolean sleptInStays = isMarked(sleptIn) && sleeper.isSleeping();
            int records = recordedBy(left).size() + recordedBy(sleptIn).size();
            return ScriptedCompanionCheck.verdict(free && othersStays && sleptInStays && records == 0, Checks.fmt("the "
                    + "bed left marked is free: %b; records left: %d (0 asked); someone else's is still marked: %b; "
                    + "the one a villager sleeps in is still marked, and it sleeps on: %b", free, records, othersStays,
                    sleptInStays));
        }
    }

    /** Saved with the mark and its record, unloaded outright and read back, as after a hard stop. */
    private static final class LeftByAStop extends SavedBodyChecks.LoadedAgain {
        private Block left;
        private Block someoneElses;
        private Block replaced;
        private ArmorStand stand;

        LeftByAStop() {
            super(HeldArea.FAR);
        }

        @Override
        public String id() {
            return "bed_mark_left_by_a_stop_is_undone_as_its_area_loads";
        }

        @Override
        public String claim() {
            return "Read back from a save with its chunk, a bed that a companion of an earlier run left marked is free "
                    + "again and the record gone; a bed marked by someone else, and one put there since that points "
                    + "another way than the record says, stay marked";
        }

        @Override
        void put(Arena arena) {
            left = area.bed(0, -3, true);
            someoneElses = area.bed(0, 0, true);
            replaced = area.bed(0, 3, true);
            leaveARecordOf(left);
            beds().record(new BedMark(replaced.getWorld().getName(),
                    new Cell(replaced.getX(), replaced.getY(), replaced.getZ()), -1, 0));
            stand = arena.track(area.place().getWorld().spawn(spot(-3, -3), ArmorStand.class));
        }

        @Override
        String notStaged(Arena arena) {
            int records = recordedBy(left).size();
            return isMarked(left) && isMarked(someoneElses) && isMarked(replaced) && records == 2 ? null
                    : Checks.fmt("put, three beds marked %b, %b, %b, records %d (2)", isMarked(left),
                            isMarked(someoneElses), isMarked(replaced), records);
        }

        /** Unloaded with the chunk, so what is there after the load was read from the save. */
        @Override
        boolean isAway() {
            return stand.isDead();
        }

        @Override
        Outcome judge(Arena arena) {
            boolean free = !isMarked(left);
            boolean othersStay = isMarked(someoneElses) && isMarked(replaced);
            int records = recordedBy(left).size();
            return ScriptedCompanionCheck.verdict(free && othersStay && records == 0, Checks.fmt("after the load the "
                    + "bed left marked is free: %b; records left: %d (0 asked); someone else's is still marked: %b, "
                    + "the one put there since: %b", free, records, isMarked(someoneElses), isMarked(replaced)));
        }
    }

    /**
     * What the two checks below share: the demo companion lies down in bed A, on a held floor beside its owner's bed
     * there, and the floor is let go; {@link #afterItWent} says what comes then.
     */
    private abstract static class AsleepAsItsAreaGoes extends ScriptedCompanionCheck {
        HeldArea area;
        BedAsItsChunkGoesAndComes bedWatch;
        Block ownerBedA;
        Block bedA;
        int goneAt = -1;
        private int asleepAt = -1;
        private boolean markedWhileAsleep;

        /** Called on each tick after the one its body went with the area. */
        abstract Outcome afterItWent(Arena arena, int tick);

        @Override
        public void start(Arena arena) {
            area = HeldArea.besideArena(arena);
            ownerBedA = area.bed(0, -2, false);
            bedA = area.bed(0, 2, false);
            bedWatch = BedAsItsChunkGoesAndComes.watch(bedA);
            startCompanion(area.place());
        }

        @Override
        final Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (goneAt >= 0) {
                return afterItWent(arena, tick);
            }
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBedA);
            }
            if (asleepAt < 0 && liesIn(bedA)) {
                asleepAt = tick;
                markedWhileAsleep = isMarked(bedA);
            }
            if (asleepAt >= 0 && tick == asleepAt + ASLEEP_FOR) {
                area.letGo();
            }
            if (fresh.stream().anyMatch(line -> line.startsWith(UNLOADED))) {
                goneAt = tick;
            }
            return null;
        }

        /** Asked only of a bed in a chunk that is loaded. */
        final boolean liesIn(Block head) {
            return body() != null && has(Pose.SLEEPING) && liesOnBed(body().getLocation(), head);
        }

        final boolean wasInBedA() {
            return markedWhileAsleep;
        }

        final String scene() {
            return Checks.fmt("asleep in bed A at tick %d, marked: %b; its body went with the area at tick %d; %s; ",
                    asleepAt, markedWhileAsleep, goneAt, bedWatch);
        }

        final Outcome finish(Outcome outcome) {
            companion.remove();
            putBack();
            return outcome;
        }

        private void putBack() {
            if (bedWatch != null) {
                bedWatch.stop();
            }
            if (area != null) {
                area.putBack();
            }
        }

        @Override
        public final Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; " + scene() + "log: " + log()));
        }

        @Override
        public final void onThrow(Arena arena) {
            putBack();
        }
    }

    /**
     * Removed, as by {@code /companion fresh}, its owner's leaving or the plugin's stop, while its area is away: there
     * is then no body and no sleep to give the bed back. Written to fail on the code that kept the mark in the
     * companion.
     */
    private static final class RemovedWhileItsAreaIsAway extends AsleepAsItsAreaGoes {
        private static final int REMOVED_AFTER = 5;
        private static final int HELD_AFTER = 40;

        @Override
        public String id() {
            return "sleep_removed_while_its_area_is_away_leaves_the_bed_free";
        }

        @Override
        public String claim() {
            return "A demo companion that slept in a bed when its area unloaded, and is removed while the area is "
                    + "away, leaves the bed free as the area comes back, and its removal does not load the area";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_TO_BED_AT + LIES_WITHIN + ASLEEP_FOR + HeldArea.UNLOAD_WITHIN + HELD_AFTER + 20;
        }

        @Override
        Outcome afterItWent(Arena arena, int tick) {
            if (tick == goneAt + REMOVED_AFTER) {
                companion.remove();
            }
            if (tick < goneAt + HELD_AFTER) {
                return null;
            }
            int loadsBefore = bedWatch.loads();
            int bodies = timesSaid("body spawned");
            // The load is done when this returns, so the verdict is given before the check's next tick of the
            // companion.
            area.hold();
            boolean free = !isMarked(bedA);
            return finish(verdict(wasInBedA() && loadsBefore == 0 && bodies == 1 && bedWatch.wentAndCameFreeOnce()
                    && free, Checks.fmt("%sremoved %d ticks later; loads of the area until it was held again at tick "
                    + "%d: %d (0 asked), bodies made: %d (1 asked); the bed then free: %b; log: %s", scene(),
                    REMOVED_AFTER, tick, loadsBefore, bodies, free, log())));
        }
    }

    /**
     * Asleep in bed A as its area goes; called to its owner elsewhere, it sleeps in bed B while bed A is away; bed A's
     * area comes back, its owner gets up, calls it there and lies down, and it sleeps in bed A again. Written to fail
     * on the code that kept one mark to give back, which bed B's took the place of.
     */
    private static final class SecondBedWhileTheFirstIsAway extends AsleepAsItsAreaGoes {
        private static final int CALLED_AFTER = 5;
        private Block ownerBedB;
        private Block bedB;
        private boolean broughtToB;
        private int inBedBAt = -1;
        private int loadsUntilHeld = -1;
        private boolean markedB;
        private boolean freeAThen;
        private boolean freeBOnceUp;
        private boolean broughtToA;

        @Override
        public String id() {
            return "sleep_second_bed_while_the_first_is_away";
        }

        @Override
        public String claim() {
            return "A demo companion that slept in bed A when its area unloaded, and sleeps in bed B elsewhere while "
                    + "it is away, leaves bed A free as its area comes back; bed B is free once it gets up, and it can "
                    + "sleep in bed A again";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_TO_BED_AT + 3 * LIES_WITHIN + HeldArea.UNLOAD_WITHIN + 100;
        }

        @Override
        public void start(Arena arena) {
            ownerBedB = bed(arena, 0, 1, 0, false);
            bedB = bed(arena, 0, 1, 3, false);
            super.start(arena);
        }

        @Override
        Outcome afterItWent(Arena arena, int tick) {
            if (tick == goneAt + CALLED_AFTER) {
                owner.moveTo(arena.at(-4, 1, Arena.FACING_PLUS_X));
                broughtToB = companion.comeToOwner();
                owner.lieIn(ownerBedB);
                return null;
            }
            if (inBedBAt < 0) {
                inBedBAt = liesIn(bedB) ? tick : -1;
                return null;
            }
            if (tick == inBedBAt + ASLEEP_FOR) {
                markedB = isMarked(bedB);
                loadsUntilHeld = bedWatch.loads();
                area.hold();
                freeAThen = !isMarked(bedA);
                owner.moveTo(area.place());
                return null;
            }
            if (tick == inBedBAt + ASLEEP_FOR + 1) {
                // Its owner was up on this tick, so it is too.
                freeBOnceUp = !isMarked(bedB);
                broughtToA = companion.comeToOwner();
                owner.lieIn(ownerBedA);
                return null;
            }
            return tick > inBedBAt + ASLEEP_FOR && liesIn(bedA) ? finish(judge(tick)) : null;
        }

        private Outcome judge(int tick) {
            boolean markedAAgain = isMarked(bedA);
            boolean freeB = freeBOnceUp && !isMarked(bedB);
            String detail = Checks.fmt("%sbrought to bed B: %b, asleep in it at tick %d, marked: %b; loads of bed A's "
                    + "area until then: %d (0 asked); bed A free as its area was held again: %b; bed B free once up: "
                    + "%b; brought to bed A: %b, asleep in it again at tick %d, marked: %b; log: %s", scene(),
                    broughtToB, inBedBAt, markedB, loadsUntilHeld, freeAThen, freeB, broughtToA, tick, markedAAgain,
                    log());
            return verdict(wasInBedA() && broughtToB && markedB && loadsUntilHeld == 0 && bedWatch.wentAndCameFreeOnce()
                    && freeAThen && freeB && broughtToA && markedAAgain, detail);
        }
    }

    /**
     * A chunk copied or moved from elsewhere brings its record: here the arena's chunk has the record of a bed that
     * stands, marked, in an area that is let go. Written to fail on the code that took each record as its own chunk's,
     * which loaded that area and freed the bed. The look is the one the plugin takes at each load and at its start.
     */
    private static final class RecordFromAnotherChunk implements Check {
        private HeldArea area;
        private BedAsItsChunkGoesAndComes bedWatch;
        private Block elsewhere;
        private int[] record;

        @Override
        public String id() {
            return "bed_mark_record_from_another_chunk_is_dropped";
        }

        @Override
        public String claim() {
            return "A chunk whose record names a marked bed in another chunk, as a copied chunk's does, loses that "
                    + "record; the other chunk is not loaded for it and the bed there stays marked";
        }

        @Override
        public int timeoutTicks() {
            return HeldArea.UNLOAD_WITHIN;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.besideArena(arena);
            elsewhere = area.bed(0, 0, true);
            record = BedMark.toNumbers(List.of(WorldBeds.markOf(elsewhere)));
            bedWatch = BedAsItsChunkGoesAndComes.watch(elsewhere);
            area.letGo();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (area.isFull()) {
                return null;
            }
            Chunk copied = arena.at(0, 0, Arena.FACING_PLUS_X).getChunk();
            copied.getPersistentDataContainer().set(WorldBeds.RECORD, PersistentDataType.INTEGER_ARRAY, record);
            JavaPlugin.getPlugin(SpikePlugin.class).bedMarkUpkeep().undoWhatIsLeftIn(copied);
            int loads = bedWatch.loads();
            boolean dropped = !copied.getPersistentDataContainer().has(WorldBeds.RECORD);
            area.hold();
            boolean stays = isMarked(elsewhere);
            putBack();
            return ScriptedCompanionCheck.verdict(loads == 0 && dropped && stays, Checks.fmt("the other chunk let go "
                    + "by tick %d; its loads by the look: %d (0 asked); the record dropped: %b; the bed there still "
                    + "marked: %b", tick, loads, dropped, stays));
        }

        private void putBack() {
            if (bedWatch != null) {
                bedWatch.stop();
            }
            if (area != null) {
                area.putBack();
            }
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            putBack();
            return Outcome.fail("timed out: the other chunk was never let go");
        }

        @Override
        public void onThrow(Arena arena) {
            putBack();
        }
    }

    /**
     * Between two looks of a sleeping companion its bed is broken, one is put back the same way round, and someone goes
     * to sleep in it: by the block alone nothing has changed. Written to fail on the code that looked at the block
     * alone, which slept on, and freed the bed as it woke.
     */
    private static final class ReplacedAndSleptIn implements Check {
        private final List<String> said = new ArrayList<>();
        private Mannequin body;
        private FollowSteering steering;
        private Sleep sleep;
        private Block ownerBed;
        private Block emptyBed;
        private Villager sleeper;
        private int asleepAt = -1;
        private boolean staged;

        @Override
        public String id() {
            return "sleep_bed_replaced_and_slept_in_is_left_to_the_sleeper";
        }

        @Override
        public String claim() {
            return "When the bed it sleeps in is replaced by one the same way round and someone else sleeps in that, "
                    + "all between two of its looks, the companion gets up and the bed stays marked";
        }

        @Override
        public int timeoutTicks() {
            return LIES_WITHIN + ASLEEP_FOR + 20;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, 0, 1, 0, true);
            emptyBed = bed(arena, 0, 1, 3, false);
            body = arena.mannequin(-2, 1);
            steering = new FollowSteering(body);
            sleep = SleepScene.whereEveryBedIsAllowed(arena.beds, said::add);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            sleep.ownerInBed(true);
            sleep.tick(body, steering, ownerBed);
            if (asleepAt < 0) {
                asleepAt = sleep.isAsleep() ? tick : -1;
                return null;
            }
            if (tick == asleepAt + ASLEEP_FOR) {
                boolean inIt = liesOnBed(body.getLocation(), emptyBed) && isMarked(emptyBed);
                arena.block(0, 1, 3, Material.AIR);
                arena.block(1, 1, 3, Material.AIR);
                emptyBed = bed(arena, 0, 1, 3, false);
                sleeper = sleeperIn(arena, emptyBed);
                staged = inIt && sleeper.isSleeping() && isMarked(emptyBed) && recordedBy(emptyBed).size() == 1;
                return null;
            }
            if (tick <= asleepAt + ASLEEP_FOR) {
                return null;
            }
            boolean up = said.contains("woke up");
            boolean stays = isMarked(emptyBed) && sleeper.isSleeping();
            int records = recordedBy(emptyBed).size();
            sleep.wake(body);
            return ScriptedCompanionCheck.verdict(staged && up && stays && records == 0, Checks.fmt("asleep at tick "
                    + "%d; its bed replaced and slept in by a villager at tick %d, as asked: %b; on the next tick it "
                    + "was up: %b, the bed marked and the villager asleep: %b, records left: %d (0 asked); log: %s",
                    asleepAt, asleepAt + ASLEEP_FOR, staged, up, stays, records, String.join(" / ", said)));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("never lay down; log: " + String.join(" / ", said));
        }
    }

    /**
     * Its owner, in bed, calls it while it sleeps in another bed: {@code /companion come}. Written to fail on the code
     * that looked at the bed alone, which left the bed marked with nobody in it and the body asleep in the air.
     */
    private static final class CalledWhileAsleep extends ScriptedCompanionCheck {
        private Block ownerBed;
        private Block emptyBed;
        private int calledAt = -1;
        private int asleepAt = -1;
        private boolean markedWhileAsleep;
        private boolean brought;
        private boolean freeOnceCalled;
        private boolean upOnceCalled;

        @Override
        public String id() {
            return "sleep_called_while_asleep_gives_the_bed_back";
        }

        @Override
        public String claim() {
            return "Brought to its owner's side while it sleeps, its owner still in bed, the companion is up and its "
                    + "bed free on the next tick; then it walks back and lies in the bed again";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_TO_BED_AT + 2 * LIES_WITHIN + ASLEEP_FOR + 20;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, 0, 1, -3, false);
            emptyBed = bed(arena, 0, 1, 3, false);
            startCompanion(arena, -4, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBed);
            }
            boolean inTheBed = has(Pose.SLEEPING) && liesOnBed(body().getLocation(), emptyBed);
            if (asleepAt < 0) {
                asleepAt = inTheBed ? tick : -1;
                return null;
            }
            if (tick == asleepAt + ASLEEP_FOR) {
                markedWhileAsleep = isMarked(emptyBed);
                brought = companion.comeToOwner() && !liesOnBed(body().getLocation(), emptyBed);
                calledAt = tick;
                return null;
            }
            if (calledAt >= 0 && tick == calledAt + 1) {
                freeOnceCalled = !isMarked(emptyBed);
                upOnceCalled = !has(Pose.SLEEPING);
                return null;
            }
            if (calledAt < 0 || !inTheBed) {
                return null;
            }
            boolean markedAgain = isMarked(emptyBed);
            return verdict(markedWhileAsleep && brought && freeOnceCalled && upOnceCalled && markedAgain, scene()
                    + Checks.fmt("in the bed again at tick %d, marked: %b; log: %s", tick, markedAgain, log()));
        }

        private String scene() {
            return Checks.fmt("asleep in the bed at tick %d, marked: %b; called at tick %d and brought: %b; on the "
                    + "next tick the bed free: %b, the companion up: %b; ", asleepAt, markedWhileAsleep, calledAt,
                    brought, freeOnceCalled, upOnceCalled);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("timed out; " + scene() + "log: " + log());
        }
    }
}
