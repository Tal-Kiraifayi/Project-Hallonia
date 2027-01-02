package dev.hallonia.spike.core.loop;

import dev.hallonia.spike.core.TypedWord;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * How many of one companion's typed orders have a line each in the decision log, which by default keeps every file:
 * {@link #MOST_IN_A_MINUTE} a minute of the words that give no job (Proposed, LIM-36). The newest one over that is held
 * back with a count, and is written before the next line of any kind, whoever that is about, so that the log says what
 * it was told last and its times don't go back. An order with any other word, a job's, is always written, as the log is
 * the companion's diary and no one knows yet whether the job will lead to work; the game's own limit on commands bounds
 * the typed ones (LIM-36). So is every order of the AI's. Used with the loop's lock held.
 */
final class TypedOrderPace {
    /** More than a person gives who means each one; typed at the game's own limit, about one a second, a sixth is left. */
    static final int MOST_IN_A_MINUTE = 10;
    private static final Duration MINUTE = Duration.ofMinutes(1);
    private static final Set<String> NO_JOB = Stream.of(TypedWord.FOLLOW, TypedWord.HOLD, TypedWord.COME,
            TypedWord.RESUME, TypedWord.DROP).map(TypedWord::wire).collect(Collectors.toUnmodifiableSet());

    /** When the minute began: at the first order written in it. */
    private Instant began;
    private int written;
    private LogLine heldBack;
    private int held;

    /** Whether this minute's lines are used up. A clock set back begins a new minute. */
    boolean isUsedUp(Instant now) {
        return written >= MOST_IN_A_MINUTE && !isANewMinute(now);
    }

    /** The order's line if it is to be written now; empty if it is held back and counted. */
    Optional<LogLine> lineFor(Instant now, String companion, TypedOrder order, long version) {
        if (!NO_JOB.contains(order.word())) {
            return Optional.of(DecisionLines.orderTyped(now, companion, order, version, 1));
        }
        if (isUsedUp(now)) {
            held++;
            heldBack = DecisionLines.orderTyped(now, companion, order, version, held);
            return Optional.empty();
        }
        if (isANewMinute(now)) {
            began = now;
            written = 0;
        }
        written++;
        return Optional.of(DecisionLines.orderTyped(now, companion, order, version, 1));
    }

    private boolean isANewMinute(Instant now) {
        return began == null || now.isBefore(began) || !now.isBefore(began.plus(MINUTE));
    }

    /** The newest order held back, with how many it stands for, to be written now; nothing is held back then. */
    Optional<LogLine> takeHeldBack() {
        Optional<LogLine> line = Optional.ofNullable(heldBack);
        heldBack = null;
        held = 0;
        return line;
    }
}
