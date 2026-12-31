package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BedMarks;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.GuardPosts;
import dev.hallonia.spike.paper.home.Sleep;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Mannequin;

/**
 * What the checks of lying down in a bed share (issue #44, docs/lie-down-in-a-bed-design.md, section 5): the beds and
 * walls they build, the questions they ask of where a body lies, and the scene of a body, its steering and a
 * {@link Sleep}. {@link SleepWalkChecks} and {@link SleepPlaceChecks} use it, and {@link BedMarkChecks} its beds.
 */
final class SleepScene {
    static final double SAME_PLACE = 0.05;
    static final String SET_OFF_FOR_A_BED = "going to an empty bed";
    /** Said once a night, or once since it last slept: it has no bed to go to and goes to stand guard. */
    static final String TO_THE_POST = "going to stand guard by its owner's bed";
    /** Said each time it has reached its post, or the place it stands at for want of one. */
    static final String ON_GUARD = "on guard";

    private SleepScene() {
    }

    /** A bed with its foot at (dx, dz) and its head one block on along +X, at height dy (1 is where a body stands). */
    static Block bed(Arena arena, int dx, int dy, int dz, boolean occupied) {
        Block head = null;
        for (Bed.Part part : Bed.Part.values()) {
            Bed data = (Bed) Material.RED_BED.createBlockData();
            data.setFacing(BlockFace.EAST);
            data.setPart(part);
            data.setOccupied(occupied);
            Block block = arena.blockWithoutUpdates(part == Bed.Part.HEAD ? dx + 1 : dx, dy, dz, data);
            head = part == Bed.Part.HEAD ? block : head;
        }
        return head;
    }

    /** A wall two blocks tall round the rectangle's edge, not to be walked through or jumped. */
    static void wallRound(Arena arena, int dx1, int dz1, int dx2, int dz2) {
        for (int dx = dx1; dx <= dx2; dx++) {
            for (int dz = dz1; dz <= dz2; dz++) {
                if (dx == dx1 || dx == dx2 || dz == dz1 || dz == dz2) {
                    arena.block(dx, 1, dz, Material.STONE);
                    arena.block(dx, 2, dz, Material.STONE);
                }
            }
        }
    }

    /** A sleep whose owner may use every bed, for a check that is about something else. */
    static Sleep whereEveryBedIsAllowed(BedMarks beds, Consumer<String> say) {
        return new Sleep(beds, () -> ScriptedPlaces.OPEN, () -> true, say);
    }

    static Check.Outcome verdict(boolean pass, String detail) {
        return ScriptedCompanionCheck.verdict(pass, detail);
    }

    static boolean isMarked(Block head) {
        return ((Bed) head.getBlockData()).isOccupied();
    }

    /** What a player's lying down does to the bed, as far as the sleep reads it: the head block is marked. */
    static void markAsAPlayer(Block head) {
        setOccupied(head, true);
    }

    /** What a player's getting up does to it. */
    static void leaveAsAPlayer(Block head) {
        setOccupied(head, false);
    }

    private static void setOccupied(Block head, boolean occupied) {
        Bed data = (Bed) head.getBlockData();
        data.setOccupied(occupied);
        head.setBlockData(data, false);
    }

    static boolean isSamePlace(Location a, Location b) {
        return a.distanceSquared(b) < SAME_PLACE * SAME_PLACE;
    }

    /** True if the point is within 0.05 of where a body lies in the bed whose head this is. */
    static boolean liesOnBed(Location at, Block head) {
        return Math.abs(at.getX() - (head.getX() + 0.5)) < SAME_PLACE
                && Math.abs(at.getZ() - (head.getZ() + 0.5)) < SAME_PLACE
                && Math.abs(at.getY() - (head.getY() + 0.6875)) < SAME_PLACE;
    }

    /**
     * True if the point is in a cell two blocks from the owner's bed, where a guard stands: the ring the core's rule
     * gives ({@link GuardPosts#cellsAround}), which leaves the cells beside the bed free for the owner to get up.
     */
    static boolean standsAtAPostOf(Location at, Block ownerBed) {
        BlockFace facing = ((Bed) ownerBed.getBlockData()).getFacing();
        Cell head = new Cell(ownerBed.getX(), ownerBed.getY(), ownerBed.getZ());
        return GuardPosts.cellsAround(head, facing.getModX(), facing.getModZ()).contains(feetCell(at));
    }

    static Cell feetCell(Location at) {
        return new Cell(at.getBlockX(), at.getBlockY(), at.getBlockZ());
    }

    /** A body, its steering and a sleep, ticked with its owner's bed as the owner's block. */
    abstract static class Scene implements Check {
        final List<String> said = new ArrayList<>();
        Mannequin body;
        FollowSteering steering;
        Sleep sleep;
        Block ownerBed;

        void begin(Arena arena, Block owners, double bodyDx, double bodyDz) {
            ownerBed = owners;
            body = arena.mannequin(bodyDx, bodyDz);
            steering = new FollowSteering(body);
            sleep = whereEveryBedIsAllowed(arena.beds, said::add);
        }

        void tickSleep() {
            sleep.ownerInBed(true);
            sleep.tick(body, steering, ownerBed);
        }

        boolean setOffForABed() {
            return said.contains(SET_OFF_FOR_A_BED);
        }

        String log() {
            return String.join(" / ", said);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("never lay down; log: " + log());
        }
    }
}
