package dev.hallonia.spike.core.loop;

import dev.hallonia.spike.core.KnownError;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Something that happened to a companion, in play or in its making, as the decision log keeps it for the Book of Life
 * (its design, section 3): the kind of its line and the kind's own fields, in the order of the loop contract's
 * section 5. None of them holds text a player wrote or a player's name.
 */
public record LifeEvent(LogLine.Kind kind, Map<String, Object> fields) {
    public LifeEvent {
        Objects.requireNonNull(kind, "kind");
    }

    /** A job ended: by itself, or stopped with no place left on the backlog. */
    public static LifeEvent jobEnded(EventDetail.GoalFinished how) {
        return new LifeEvent(LogLine.Kind.JOB_ENDED, how.fields());
    }

    /**
     * @param at where it died
     * @param cause the kind of damage, for example {@code minecraft:fall}; {@code null} if the game names none
     * @param by the kind of who did it, for example {@code minecraft:creeper}; {@code null} if nobody did
     * @param job the job in hand; {@code null} with none
     */
    public static LifeEvent died(Snapshot.Place at, String cause, String by, Snapshot.Job job) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("at", at.toMap());
        fields.put("cause", cause == null ? null : TextCut.game(cause, TextCut.NAME));
        fields.put("by", by == null ? null : TextCut.game(by, TextCut.NAME));
        fields.put("job", job == null ? null : job.toMap());
        return new LifeEvent(LogLine.Kind.COMPANION_DIED, fields);
    }

    /** It came back after a death, with its new body here. */
    public static LifeEvent returned(Snapshot.Place at) {
        return new LifeEvent(LogLine.Kind.COMPANION_RETURNED, Map.of("at", at.toMap()));
    }

    public static LifeEvent error(KnownError error) {
        return new LifeEvent(LogLine.Kind.ERROR, Map.of("code", error.code()));
    }
}
