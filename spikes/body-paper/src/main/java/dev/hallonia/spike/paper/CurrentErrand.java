package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Triage;
import dev.hallonia.spike.core.loop.EventDetail;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * The one errand a companion has in hand, if any, and its lifecycle: started, paused, set aside, taken up
 * again, ended early or finished, each logged. When it may work, and what is set aside, is decided elsewhere
 * ({@link Workload}); this only carries it out.
 */
final class CurrentErrand {
    private final Consumer<String> say;
    private Errand errand;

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
        return errand.partDone().isPresent() ? Triage.JobInHand.MID_UNIT : Triage.JobInHand.TIDY;
    }

    /** Starts a new errand. Any errand still in hand ends early: the caller sets it aside first if it is to wait. */
    void start(Errand newErrand, Worker worker) {
        endEarly(worker);
        errand = newErrand;
        say.accept("errand started: " + newErrand.name());
    }

    /** Takes up again an errand that was set aside. It carries on from where it was. */
    void takeUp(Errand waiting, Worker worker) {
        endEarly(worker);
        errand = waiting;
        say.accept("errand taken up again: " + waiting.name());
    }

    /**
     * One tick of work. Empty while the errand is still in hand. Once it says it is finished it is dropped, and how it
     * ended is handed back in the loop contract's terms (section 2, {@code goal_finished}): its name as the owner hears
     * it, and its {@link Errand#ending}.
     */
    Optional<EventDetail.GoalFinished> work(Worker worker) {
        if (errand.tick(worker)) {
            return Optional.empty();
        }
        Errand ended = errand;
        errand = null;
        say.accept("errand finished: " + ended.name());
        ErrandEnding ending = ended.ending();
        return Optional.of(new EventDetail.GoalFinished(ended.name(), ending.code(), ending.reason(), ending.tally()));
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
        errand = null;
        return aside;
    }

    void endEarly(Worker worker) {
        if (errand == null) {
            return;
        }
        errand.pause(worker);
        say.accept("errand ended early: " + errand.name());
        errand = null;
    }
}
