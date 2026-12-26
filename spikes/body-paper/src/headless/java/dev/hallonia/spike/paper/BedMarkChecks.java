package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.SleepScene.bed;
import static dev.hallonia.spike.paper.SleepScene.isMarked;
import static dev.hallonia.spike.paper.SleepScene.liesOnBed;

import dev.hallonia.spike.core.BedMark;
import dev.hallonia.spike.core.Cell;
import java.util.List;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Pose;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * No bed a companion marked stays marked when the companion can no longer give it back itself (issue #44,
 * docs/lie-down-in-a-bed-design.md, D8): removed while its area is away, asleep in a second bed while the first is
 * away, or stopped with the server before it could. The unload itself is in {@link SleepWalkChecks}. None has run on a
 * server yet: Hypothesis.
 */
final class BedMarkChecks {
    private static final String UNLOADED = "unloaded with its chunk";
    private static final int OWNER_TO_BED_AT = 5;
    private static final int ASLEEP_FOR = 5;
    /** The checks' own cap for a companion to walk to a bed on a small floor and lie down. */
    private static final int LIES_WITHIN = 120;

    private BedMarkChecks() {
    }

    /**
     * The look at the start goes through every loaded chunk, and the checks all start on one tick in the list's order:
     * so its check comes before the one that stages a mark left in a far chunk, which it would else give back.
     */
    static List<Check> all() {
        return List.of(new LeftByAStopSeenAtTheStart(), new LeftByAStop(), new RemovedWhileItsAreaIsAway(),
                new SecondBedWhileTheFirstIsAway());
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

    /** The plugin's look at the start, asked again by the check on beds of its own arena. */
    private static final class LeftByAStopSeenAtTheStart implements Check {
        private Block left;
        private Block someoneElses;

        @Override
        public String id() {
            return "bed_mark_left_by_a_stop_is_undone_at_the_start";
        }

        @Override
        public String claim() {
            return "Looking through the loaded chunks as the plugin does when it starts, a bed that a companion of an "
                    + "earlier run left marked is free again and its record gone; a bed marked by someone else stays "
                    + "marked";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
            left = bed(arena, 0, 1, 0, true);
            someoneElses = bed(arena, 0, 1, 3, true);
            leaveARecordOf(left);
            boolean staged = isMarked(left) && recordedBy(left).size() == 1;
            if (!staged) {
                throw new IllegalStateException("cannot stage a bed left marked with its record");
            }
            JavaPlugin.getPlugin(SpikePlugin.class).bedMarkUpkeep().atStart(List.of(arena.world));
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            boolean free = !isMarked(left);
            boolean othersStays = isMarked(someoneElses);
            int records = recordedBy(left).size();
            return ScriptedCompanionCheck.verdict(free && othersStays && records == 0, Checks.fmt("the bed left marked "
                    + "is free: %b; records left: %d (0 asked); someone else's is still marked: %b", free, records,
                    othersStays));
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
}
