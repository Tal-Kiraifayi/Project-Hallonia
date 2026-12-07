package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.Effect;
import dev.hallonia.spike.core.loop.Outcome;
import java.util.List;

/**
 * What an order did to a companion's work, in the loop contract's words (section 3): one outcome, and the effects on the
 * work in hand in the order they happened. The typed command's outcomes are the contract's, so the work speaks them.
 */
record WorkOutcome(Outcome outcome, List<Effect> effects) {
    WorkOutcome {
        effects = List.copyOf(effects);
    }

    static WorkOutcome of(Outcome outcome) {
        return new WorkOutcome(outcome, List.of());
    }

    boolean carriedOut() {
        return !outcome.isRefusal();
    }
}
