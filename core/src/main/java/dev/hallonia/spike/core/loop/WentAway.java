package dev.hallonia.spike.core.loop;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * One change from attached to gone (loop contract, section 4), with what the decision log needs to write its lines
 * (section 5; S0.2.5): why it went, the companion the AI drove as it went, and the events N7 dropped. A
 * {@code no_row_matches} still queued is not among them: it went to row 14's no-AI path instead (section 6).
 *
 * @param companion the key of the companion the AI drove as it went; empty if it drove none
 * @param dropped the events dropped from the queues, oldest first for each companion
 */
public record WentAway(Why why, Optional<String> companion, List<QueuedEvent> dropped) {
    /** The {@code why} of the log's {@code gone} line (section 5). */
    public enum Why {
        /** The AI called {@code stop}. */
        STOP,
        /** No wait call was open and none had arrived for {@code ai-loop.gone-after-seconds}. */
        NO_CALL,
        /** Its loop had made {@code ai-loop.calls-per-loop} tool calls and made one more (N16). */
        CALL_LIMIT
    }

    public WentAway {
        Objects.requireNonNull(why, "why");
        Objects.requireNonNull(companion, "companion");
        dropped = List.copyOf(dropped);
    }
}
