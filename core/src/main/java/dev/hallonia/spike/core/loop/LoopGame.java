package dev.hallonia.spike.core.loop;

import dev.hallonia.spike.core.KnownError;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;

/**
 * The one interface through which the loop's core reaches the game (Epic 0 design, "What the one interface carries";
 * NeoForge postponed features, rule 2). It speaks only the loop contract's terms. S0.2.1 gives it what waiting needs;
 * later stories add to it: S0.2.2 adds applying an order and telling the owner a line that is not an order's own; S0.2.3
 * reads E-06 row 13's interval by {@link #now}; S0.2.5 adds where the decision log's lines go ({@link #log}). The game,
 * for its part, tells the core when a companion is made or ends ({@link Loop#companionMade}, {@link
 * Loop#companionEnded}) or did not come ({@link Loop#didNotCome}), is a candidate again ({@link Loop#companionIsBack}), is put away or comes back
 * ({@link Loop#companionPutAway}, {@link Loop#companionCameBack}), when its owner asks ({@link Loop#request}), when an
 * order the owner typed raised the version
 * ({@link Loop#typedOrderRaisedVersion}), what the table escalated ({@link Loop#raiseIfDriven}, once
 * {@link Escalation#whoIsAsked} has said the AI is asked), what the events table and the triage table answered
 * ({@link Loop#tableAnswered}, {@link Loop#triaged}) and, once a second, asks whether row 13's interval has run out
 * ({@link Loop#nudgeDue}).
 */
public interface LoopGame {
    /**
     * The keys of the candidate companions now (contract, section 1): those whose owners are online, and of those only
     * the named owner's when the {@code owner} setting names one. Called from the listener's threads, so it must not
     * touch the game.
     */
    List<String> candidates();

    /**
     * A snapshot of this companion now, or empty if the game no longer knows it (it ended meanwhile). Call only on the
     * main server thread (G-08).
     */
    Optional<Snapshot> snapshot(String companionKey);

    /**
     * The known error that keeps this companion's body out of the world now; by default none, for a game that cannot
     * say. Call only on the main server thread (G-08).
     */
    default Optional<KnownError> errorOf(String companionKey) {
        return Optional.empty();
    }

    /**
     * Applies an order to this companion through the typed command's entry point (loop contract, section 3): its
     * arguments are checked there ({@code refused_bad_argument}), then whether the companion's body is away with an
     * unloaded area ({@code refused_unloaded}; the Epic 0 design, decision 37), then whether the companion has arrived
     * ({@code refused_not_arrived}), then whether it stands still ({@link Standstill}), then the word does what the
     * typed word does. For the AI's order a refusal tells the owner nothing (contract N8). {@code NO_CHANGE} meets the
     * same four checks and applies nothing. Call only on the main server thread (G-08).
     *
     * @param arguments the word's own arguments, as the AI gave them
     */
    OrderResult applyOrder(String companionKey, OrderWord word, Map<String, Object> arguments);

    /** Tells this companion's owner a line that is not an order's own, and returns it as told. Main server thread only. */
    String tellOwner(String companionKey, OwnerLine line);

    /**
     * Tells this companion's owner what row 14 asks of them when no AI is attached: the line an order the triage table
     * cannot weigh has always had (open point f2). Here for a {@code no_row_matches} still queued when the AI went away
     * (contract N7). Main server thread only.
     */
    void askOwner(String companionKey, Escalation.Asked.TheOwner asked);

    /**
     * This companion leaves by itself: the game puts them away with their pack, health and hunger, and tells their
     * owner ({@link OwnerLine#AI_NOT_BACK}). They have not ended: the game says when they are put away
     * ({@link Loop#companionPutAway}) and when they come back ({@link Loop#companionCameBack}). Main server thread
     * only.
     *
     * @return false if the game has nobody to put away under this key
     */
    boolean leave(String companionKey);

    /**
     * The AI app talked while this companion was put away by the putting away of this number ({@link
     * Loop#companionPutAway}), and the loop asks for its return. The game brings it back only if that is still the
     * putting away that stands, its owner is online and not waiting for a second login: the same return as
     * {@code /companion come}. Otherwise it does nothing. Main server thread only.
     *
     * @return true if it was brought back; by default false, for a game with no one to put away
     */
    default boolean bringBack(String companionKey, long number) {
        return false;
    }

    /** Hands work to the main server thread (G-08); the future holds its result. */
    <T> Future<T> onMainThread(Callable<T> work);

    /** True if the calling thread is the main server thread (G-08). Any thread may ask. */
    boolean isMainServerThread();

    /** The server's time, in UTC, to the millisecond. Any thread may ask: E-06 row 13's interval is read by it. */
    Instant now();

    /**
     * Where the decision log's lines go (the Epic 0 design, "What the one interface carries": "where the log's files
     * go"; S0.2.5). The core makes each line, with its time from {@link #now}, and hands it on here in the same step
     * that does what it records, holding the loop's one lock, so lines come in the order things happened. The game
     * writes each as one JSON line of the day's file, whole or not at all. Any thread may call it: the main server
     * thread and the listener's.
     */
    void log(LogLine line);
}
