package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The jobs a companion has set aside and not yet gone back to (the owner's "backlog hanging tasks", see
 * {@link Triage}). They are kept in the order they were set aside, and at most {@link #MOST_WAITING} wait.
 * Hallonia's own rule. What a job is, and when one is ready to be taken up again, is the caller's.
 *
 * @param <J> a waiting job
 */
public final class Backlog<J> {
    /** Hallonia's own limit: a list a player could keep in their head. */
    public static final int MOST_WAITING = 8;

    private final List<J> waiting = new ArrayList<>();

    /** True if this many more jobs can be set aside. */
    public boolean hasRoomFor(int jobs) {
        return waiting.size() + jobs <= MOST_WAITING;
    }

    /** Sets a job aside, behind those already waiting. False, and nothing changed, if the backlog is full. */
    public boolean add(J job) {
        if (!hasRoomFor(1)) {
            return false;
        }
        waiting.add(job);
        return true;
    }

    /**
     * A job they were at goes before those waiting, also with no room: it was taken on already, and is not turned away
     * because they died.
     */
    public void putFirst(J job) {
        waiting.addFirst(job);
    }

    /** Takes off the backlog the oldest job that is {@code ready}; empty, and nothing changed, if none is. */
    public Optional<J> takeOldest(Predicate<? super J> ready) {
        for (Iterator<J> jobs = waiting.iterator(); jobs.hasNext(); ) {
            J job = jobs.next();
            if (ready.test(job)) {
                jobs.remove();
                return Optional.of(job);
            }
        }
        return Optional.empty();
    }

    /** The waiting jobs, oldest first. A copy. */
    public List<J> waiting() {
        return List.copyOf(waiting);
    }

    /** Forgets every waiting job, and returns them, oldest first. */
    public List<J> clear() {
        List<J> forgotten = List.copyOf(waiting);
        waiting.clear();
        return forgotten;
    }

    public int size() {
        return waiting.size();
    }

    public boolean isEmpty() {
        return waiting.isEmpty();
    }
}
