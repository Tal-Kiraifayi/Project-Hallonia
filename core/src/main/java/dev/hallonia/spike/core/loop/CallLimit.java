package dev.hallonia.spike.core.loop;

import java.time.Duration;

/**
 * Contract N16: how many tool calls an AI's loop may make before it is ended. Owner decision of 2027-01-01, "Yes, 300
 * calls (Recommended)": "Same limit for every AI app. A long evening needs a restart of the AI; the number is a
 * setting."
 *
 * <p>A loop has no name of its own in a call, so which calls are one loop is told by what comes between them. A new
 * count starts with the call that attaches the AI, after a {@code stop}, and once no tool call has come for the time
 * after which an AI counts as gone (N3). A loop past the limit that goes on calling has none of these, so it stays
 * ended.
 *
 * <p>Plain arithmetic with no clock and no lock: the {@link Loop} gives the time and holds its own lock.
 */
final class CallLimit {
    private final int calls;
    private final long silenceNanos;
    /** The calls served in this count; never more than {@link #calls}. */
    private int served;
    /** When the last call arrived, or the last one that was not served was answered: the silence counts from it. */
    private long lastCallNanos;

    /**
     * @param calls how many calls one count serves
     * @param silence how long no call must come for the next one to start a new count
     */
    CallLimit(int calls, Duration silence) {
        this.calls = calls;
        this.silenceNanos = silence.toNanos();
    }

    /**
     * A tool call arrived: whether it is served. One that is not breaks the silence all the same.
     *
     * @param nowNanos the time on the loop's monotonic clock, of which only differences count ({@link LoopClock#nanos})
     */
    boolean serves(long nowNanos) {
        if (nowNanos - lastCallNanos >= silenceNanos) {
            served = 0;
        }
        lastCallNanos = nowNanos;
        if (served == calls) {
            return false;
        }
        served++;
        return true;
    }

    /**
     * A call that was not served is answered only now. The time it was held is no silence, so a loop that calls on with
     * short pauses stays ended also where the silence asked for is hardly longer than a held call.
     */
    void answeredUnserved(long nowNanos) {
        lastCallNanos = nowNanos;
    }

    /** The call just served attached the AI: it is the first of a new count. */
    void startsWithThisCall() {
        served = 1;
    }

    /** The loop was ended by a {@code stop}: the next call is the first of a new count. */
    void ends() {
        served = 0;
    }
}
