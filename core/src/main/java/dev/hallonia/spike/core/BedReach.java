package dev.hallonia.spike.core;

/**
 * How far from its owner's bed a companion looks for a free bed at night, and how far it may go to reach it (owner,
 * 2026-12-26: "If there is a bed that is empty and untaken within 30 blocks, they can go seek out that bed ...").
 *
 * <p>Reading (ours): the 30 blocks are measured across, from the owner's bed to the other bed's head, in a straight
 * line, and the bed may be up to {@link #HEIGHT} blocks above or below, as the search was before. The 30 blocks are
 * where a bed is looked for, not how long the way to it may be: a detour round a wall or a pond is allowed. The
 * 16-block leash ({@code WorkArea.LEASH}) keeps work and fights near the owner, and for the walk to bed only it
 * yields; the bound on the walk is the way-finding's own ({@code WayFinder.MOST_EXPANDED} cells a search, and the
 * owner getting up).
 */
public final class BedReach {
    /** The owner's word: a free bed within 30 blocks of the owner's bed. */
    public static final int RANGE = 30;
    /** How far up or down from the owner's bed a bed is looked for: as before issue 417. */
    public static final int HEIGHT = 2;

    private BedReach() {
    }

    /** True if a bed this far from the owner's, across and along, is in range: the one rule of the 30 blocks. */
    public static boolean isWithinAcross(double across, double along) {
        return across * across + along * along <= (double) RANGE * RANGE;
    }

    /** True if the bed whose head is here is within reach of the owner's bed. */
    public static boolean isWithin(Cell ownerBed, Cell bed) {
        return isWithinAcross((double) bed.x() - ownerBed.x(), (double) bed.z() - ownerBed.z())
                && Math.abs(bed.y() - ownerBed.y()) <= HEIGHT;
    }
}
