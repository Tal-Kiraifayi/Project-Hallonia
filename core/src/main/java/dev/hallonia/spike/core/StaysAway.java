package dev.hallonia.spike.core;

/**
 * Thrown by a maker that makes no companion for this login on purpose, with what its owner is told in place of the line
 * of a join that threw ({@link JoinLines#couldNotJoin}). The session contains it as any throw of a join: one trouble in
 * the log, here with no stack trace, since nothing went wrong in the code.
 */
public final class StaysAway extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final String ownerLine;

    public StaysAway(String ownerLine, String forTheLog) {
        super(forTheLog, null, false, false);
        this.ownerLine = ownerLine;
    }

    public String ownerLine() {
        return ownerLine;
    }
}
