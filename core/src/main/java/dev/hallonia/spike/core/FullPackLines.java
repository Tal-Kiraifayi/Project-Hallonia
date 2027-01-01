package dev.hallonia.spike.core;

/**
 * The lines its owner hears when a full pack has ended an errand: the owner's two lines, in the owner's words as typed,
 * punctuation included (the owner, 2026-12-07; the Epic 0 design's decision 34 and the loop contract's W4, section 11).
 * No other place holds these words. Which of the two is told is {@link FullPackLineRule}'s answer; the companion's name
 * and a colon are put in front where the line is told, not here.
 *
 * <p>Kept apart from {@link DeathLines}: those are the lines around a companion's death and return, and change for
 * other reasons.
 */
public enum FullPackLines {
    /** At most once in {@link FullPackLineRule#LONG_LINE_INTERVAL}. */
    LONG("My inventory is full. I cannot carry anymore. Take some things from me if I need to carry something else."),
    /** Each further full-pack ending in that time. */
    SHORT("Aren't you gonna get that?");

    private final String words;

    FullPackLines(String words) {
        this.words = words;
    }

    /** The line as the owner typed it. */
    public String words() {
        return words;
    }
}
