package dev.hallonia.spike.paper.workload;

import dev.hallonia.spike.core.PartTrouble;
import dev.hallonia.spike.core.Triage;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The one errand a companion has in hand, if any, and its lifecycle: started, paused, set aside, taken up
 * again, ended early or finished, each logged. When it may work, and what is set aside, is decided elsewhere
 * ({@link Workload}); this only carries it out. It also counts how many tries in a row the errand in hand has thrown
 * ({@link PartTrouble}); the count belongs to the errand in hand, so every change of what is in hand forgets it.
 */
final class CurrentErrand {
    private final Consumer<String> say;
    private final PartTrouble trouble = new PartTrouble(PartTrouble.ERRAND_TRIES);
    private Errand errand;

    /** What an errand taken out of hand for good was called and was doing, and what it left unfinished. */
    record Stopped(String name, String doing, Optional<Errand.PartDone> unfinished) {
    }

    CurrentErrand(Consumer<String> say) {
        this.say = say;
    }

    boolean isEmpty() {
        return errand == null;
    }

    Optional<Errand> inHand() {
        return Optional.ofNullable(errand);
    }

    /** What is in hand, as the triage table sees it. */
    Triage.JobInHand jobInHand() {
        if (errand == null) {
            return Triage.JobInHand.NONE;
        }
        return errand.partDone()
                .map(unit -> unit.seedToPlant() ? Triage.JobInHand.HARVESTED_NOT_PLANTED : Triage.JobInHand.MID_UNIT)
                .orElse(Triage.JobInHand.TIDY);
    }

    /** Starts a new errand. Any errand still in hand ends early: the caller sets it aside first if it is to wait. */
    void start(Errand newErrand, Worker worker) {
        endEarly(worker);
        hold(newErrand);
        say.accept("errand started: " + newErrand.name());
    }

    /** Takes up again an errand that was set aside. It carries on from where it was. */
    void takeUp(Errand waiting, Worker worker) {
        endEarly(worker);
        hold(waiting);
        say.accept("errand taken up again: " + waiting.name());
    }

    /**
     * One tick of work. Empty while the errand is still in hand. Once it says it is finished it is dropped, and how it
     * ended is handed back in the loop contract's terms (section 2, {@code goal_finished}): its name as the owner hears
     * it, and its {@link Errand#ending}.
     */
    Optional<EventDetail.GoalFinished> work(Worker worker) {
        return errand.tick(worker) ? Optional.empty() : Optional.of(finished());
    }

    /**
     * The errand in hand has ended, by its own tick or its own stop for a far owner: it is dropped, and how it ended is
     * handed back. Call only then, as its {@link Errand#ending} is asked.
     */
    EventDetail.GoalFinished finished() {
        Errand ended = errand;
        hold(null);
        say.accept("errand finished: " + ended.name());
        ErrandEnding ending = ended.ending();
        return new EventDetail.GoalFinished(ended.name(), ending.code(), ending.reason(), ending.tally());
    }

    void pause(Worker worker) {
        if (errand != null) {
            errand.pause(worker);
        }
    }

    /** Puts the errand in hand down, as it is, and hands it over to wait. Call only with one in hand. */
    Errand setAside(Worker worker) {
        Errand aside = errand;
        aside.pause(worker);
        say.accept("errand shelved: " + aside.name());
        hold(null);
        return aside;
    }

    /** Takes the errand in hand out of hand, if there is one, and no more: whoever asks puts it down. */
    Optional<Errand> takeOut() {
        Optional<Errand> taken = inHand();
        hold(null);
        return taken;
    }

    /** Taken out of hand first, as {@link #stopForGood} does: whatever throws after that, it is not in hand still. */
    void endEarly(Worker worker) {
        if (errand == null) {
            return;
        }
        Errand ended = errand;
        hold(null);
        ended.pause(worker);
        say.accept("errand ended early: " + ended.name());
    }

    /** The errand in hand ran its tick without throwing: its count starts again. Not called if it was not tried. */
    void ranClean() {
        trouble.ranClean();
    }

    /** The errand in hand threw on its tick. True if that was the throw that reaches the limit: it is to be stopped. */
    boolean threw() {
        return errand != null && trouble.threw();
    }

    /**
     * The errand in hand has thrown too often: it is taken out of hand first, so that nothing asked of it after that
     * can leave it in hand. What it is asked after that (name, doing, what it left unfinished, putting down what it
     * holds) may throw too: each such throw is added to {@code original} as suppressed and the stop goes on. Its
     * {@link Errand#ending} is never asked. It is not put on the backlog, and no item is moved: whatever it left in a
     * furnace stays there, as with an errand dropped. Call only with one in hand.
     */
    Stopped stopForGood(Worker worker, RuntimeException original) {
        Errand broken = errand;
        hold(null);
        String name = asked(original, broken::name, "errand");
        String doing = asked(original, broken::doing, null);
        Optional<Errand.PartDone> unfinished = asked(original, broken::partDone, Optional.empty());
        contained(original, () -> broken.pause(worker));
        contained(original, () -> say.accept("errand stopped, it kept throwing: " + name));
        return new Stopped(name, doing, unfinished);
    }

    /** Does one thing of a stop; what it throws is added to {@code original} as suppressed, and the stop goes on. */
    static void contained(RuntimeException original, Runnable step) {
        asked(original, () -> {
            step.run();
            return null;
        }, null);
    }

    private static <T> T asked(RuntimeException original, Supplier<T> ask, T ifItThrows) {
        try {
            return ask.get();
        } catch (RuntimeException alsoBroken) {
            if (alsoBroken != original) {
                original.addSuppressed(alsoBroken);
            }
            return ifItThrows;
        }
    }

    /** The one place the errand in hand is replaced, so that no change of it can leave the old one's count behind. */
    private void hold(Errand now) {
        errand = now;
        trouble.forget();
    }
}
