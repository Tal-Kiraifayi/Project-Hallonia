package dev.hallonia.spike.paper.work;

import dev.hallonia.spike.core.loop.EventDetail.ReasonCode;
import java.util.Objects;

/**
 * How an errand ended by its own tick: the code an AI reads without the English text, and the words the owner was told
 * for that ending, word for word, apart from the owner's full-pack line, which follows them and is no part of either
 * (the loop contract, section 2, {@code goal_finished}, and W4; the Epic 0 design, decision 34). A gathering errand's
 * {@code reason} is why it stopped and its {@code tally} what it got done; a crafting or smelting refusal has its reason
 * and an empty tally, a success an empty reason and what it did as its tally (the Epic 0 design, S0.2.3).
 *
 * @param code from the one table of stop reasons, {@code dev.hallonia.spike.paper.errand.StopReasons}
 */
public record ErrandEnding(ReasonCode code, String reason, String tally) {
    public ErrandEnding {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(tally, "tally");
    }
}
