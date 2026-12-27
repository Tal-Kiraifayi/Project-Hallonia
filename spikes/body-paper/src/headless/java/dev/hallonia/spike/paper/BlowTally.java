package dev.hallonia.spike.paper;

/**
 * The blows of the scene "Fighting", counted by the server's own tick number and only inside the measured range: from
 * the server tick of measured tick 1 to that of the last measured tick, both included. A blow comes in the entity phase
 * of a server tick, after our task of that tick, so counting by the moment of the task would shift the range by one
 * tick at both ends (a hit of the last settling tick counted, one of the last measured tick lost). Pure arithmetic, no
 * game type.
 */
final class BlowTally {
    private final int[] landed;
    private final int[] taken;
    private final int[] attempts;
    private int from = Integer.MAX_VALUE;
    private int to = Integer.MAX_VALUE;

    BlowTally(int members) {
        landed = new int[members];
        taken = new int[members];
        attempts = new int[members];
    }

    /** The server tick of measured tick 1: nothing before it counts, and nothing counts before this is called. */
    void measuredFrom(int serverTick) {
        from = serverTick;
    }

    /** The server tick of the last measured tick: its blows, which come after our task, still count; later ones do not. */
    void measuredTo(int serverTick) {
        to = serverTick;
    }

    private boolean counts(int serverTick) {
        return from != Integer.MAX_VALUE && serverTick >= from && serverTick <= to;
    }

    /** A companion's blow at a zombie; a cancelled one is not a blow landed. */
    void landed(int member, int serverTick, boolean cancelled) {
        if (counts(serverTick) && !cancelled) {
            landed[member]++;
        }
    }

    /** A blow aimed at a companion: an attempt always, a blow taken if not cancelled (a shield-stopped one is not). */
    void aimed(int member, int serverTick, boolean cancelled) {
        if (counts(serverTick)) {
            attempts[member]++;
            if (!cancelled) {
                taken[member]++;
            }
        }
    }

    int landed(int member) {
        return landed[member];
    }

    int taken(int member) {
        return taken[member];
    }

    int attempts(int member) {
        return attempts[member];
    }
}
