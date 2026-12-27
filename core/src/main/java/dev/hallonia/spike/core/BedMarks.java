package dev.hallonia.spike.core;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.IntSupplier;

/**
 * The beds that companions of this server have marked as taken and not yet given back: one set for the whole server,
 * apart from any companion and any body, so that a mark is given back also when its sleeper is gone.
 *
 * <table>
 *   <caption>The rule</caption>
 *   <tr><th>When</th><th>What is done</th></tr>
 *   <tr><td>A companion lies down</td><td>1. The mark into the record in the bed's chunk. 2. The bed marked</td></tr>
 *   <tr><td>It gets up, dies or is removed; its chunk unloads (asked while the chunk is still loaded); the plugin
 *       stops</td><td>1. The bed unmarked, if it is still that bed, marked, and nobody else sleeps in it. 2. The mark
 *       out of the record</td></tr>
 *   <tr><td>A chunk loads, or was loaded before the plugin started, with a mark in its record that nobody holds</td>
 *       <td>The same: a server that was stopped hard saved it so</td></tr>
 * </table>
 *
 * <p>As the bed is given back before its chunk is gone, no mark waits for a chunk and no chunk is loaded for a bed. The
 * record is only for the stop in which nothing runs, as for the operator rights ({@link VisitOperatorRights}).
 *
 * <p>A mark is held by its object, not by its value: a companion whose mark was given back must not free the same bed
 * when another companion has marked it since. A bed there that a player sleeps in is theirs, whatever the mark says: it
 * was broken and put back, and only the record is put right. Asked and changed on the server thread only.
 */
public final class BedMarks {
    private final MarkedBeds beds;
    private final Set<BedMark> held = Collections.newSetFromMap(new IdentityHashMap<>());
    /** Where companions stand guard by a bed, kept with the beds: the same server-wide lifetime, the same night. */
    private final GuardPosts posts = new GuardPosts();
    /** Who may scan the beds' range on this tick: one companion. */
    private final SearchTurns scans;
    /** Who may start a search for a way on this tick: five at most, in the order they asked. */
    private final WayTurns wayTurns;

    /** {@code serverTick} answers with the number of the server's tick now, for the turns at the scan. */
    public BedMarks(MarkedBeds beds, IntSupplier serverTick) {
        this.beds = beds;
        this.scans = new SearchTurns(serverTick);
        this.wayTurns = new WayTurns(serverTick);
    }

    /** The turns at the scan of the beds' range. */
    public SearchTurns scans() {
        return scans;
    }

    /** The turns at the search for a way, for every companion of the server ({@link WayTurns}). */
    public WayTurns wayTurns() {
        return wayTurns;
    }

    /** The posts where companions stand guard by their owners' beds. */
    public GuardPosts posts() {
        return posts;
    }

    /**
     * Marks an empty bed, in a chunk that is loaded, as taken. It is held from the start, so that what a throw leaves
     * half done is given back too. A mark still held for the same bed is dropped: the bed was empty, so it had been
     * replaced, and it is this companion's now.
     */
    public void take(BedMark mark) {
        if (held.removeIf(mark::equals)) {
            beds.forget(mark);
        }
        held.add(mark);
        beds.record(mark);
        beds.setTaken(mark, true);
    }

    /**
     * True while this mark is held, the bed is as it was marked and nobody else sleeps in it. False once its chunk is
     * not loaded.
     */
    public boolean stands(BedMark mark) {
        return held.contains(mark) && beds.isLoaded(mark) && isOurs(mark);
    }

    /**
     * Gives the bed back, if this mark is still held; else nothing. After a throw it is held still, and can be given
     * back again. A chunk that is not loaded is not loaded for it: the record there is then undone as it loads.
     */
    public void giveBack(BedMark mark) {
        if (!held.contains(mark)) {
            return;
        }
        if (beds.isLoaded(mark)) {
            undo(mark);
        }
        held.remove(mark);
    }

    /**
     * A chunk is about to unload and is still loaded: every mark in it is given back, and none is held afterwards. One
     * that threw stays in the record.
     */
    public void unloading(String world, int chunkX, int chunkZ) {
        TickParts parts = new TickParts();
        for (BedMark mark : List.copyOf(held)) {
            if (mark.isIn(world, chunkX, chunkZ)) {
                parts.run(() -> giveBack(mark));
                held.remove(mark);
            }
        }
        parts.finish();
    }

    /** A chunk has loaded with these marks in its record: each that nobody holds is undone. */
    public void loaded(List<BedMark> recorded) {
        TickParts parts = new TickParts();
        for (BedMark mark : recorded) {
            if (held.stream().noneMatch(mark::equals)) {
                parts.run(() -> undo(mark));
            }
        }
        parts.finish();
    }

    /** The plugin stops: every mark still held is given back, each on its own. */
    public void giveAllBack() {
        TickParts parts = new TickParts();
        for (BedMark mark : List.copyOf(held)) {
            parts.run(() -> giveBack(mark));
        }
        parts.finish();
    }

    private boolean isOurs(BedMark mark) {
        return beds.isTaken(mark) && !beds.isSleptIn(mark);
    }

    private void undo(BedMark mark) {
        if (isOurs(mark)) {
            beds.setTaken(mark, false);
        }
        beds.forget(mark);
    }
}
