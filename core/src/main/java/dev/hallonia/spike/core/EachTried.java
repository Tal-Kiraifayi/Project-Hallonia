package dev.hallonia.spike.core;

import java.util.List;

/**
 * Steps that are each tried whatever the ones before them threw, an {@link Error} too: {@link #run} keeps the first
 * throw, with the later ones added to it as suppressed, and {@link #passOn} throws it once all are done. The parts of a
 * companion's tick have {@link TickParts} instead, which lets an Error out at once.
 */
public final class EachTried {
    private Throwable first;

    /** All of these steps, then the first throw. */
    public static void all(List<Runnable> steps) {
        EachTried tried = new EachTried();
        steps.forEach(tried::run);
        tried.passOn();
    }

    public void run(Runnable step) {
        try {
            step.run();
        } catch (RuntimeException | Error threw) {
            if (first == null) {
                first = threw;
            } else if (threw != first) {
                first.addSuppressed(threw);
            }
        }
    }

    /** Throws what the first step that threw has thrown; returns if none did. */
    public void passOn() {
        if (first instanceof Error error) {
            throw error;
        }
        if (first instanceof RuntimeException trouble) {
            throw trouble;
        }
    }
}
