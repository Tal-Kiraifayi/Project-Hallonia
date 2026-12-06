package dev.hallonia.spike.core;

import java.util.Locale;

/** One step of a route, from a cell to the next: what a body that got stuck was stuck on. */
public record Step(Cell from, Cell to) {
    /** "x y z to x y z", for a log line. */
    public String describe() {
        return String.format(Locale.ROOT, "%d %d %d to %d %d %d", from.x(), from.y(), from.z(), to.x(), to.y(), to.z());
    }
}
