package dev.hallonia.spike;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A check's answers, each written with whether it is the one expected, so that one run shows every clause that is not:
 * a check judged on its first wrong answer would hide the rest. What was seen but is not judged, and a scene that could
 * not be made, are kept apart from the verdict.
 */
final class CheckAnswers {
    private final List<String> answers = new ArrayList<>();
    private final List<String> notes = new ArrayList<>();
    private final List<String> notStaged = new ArrayList<>();
    private boolean asExpected = true;

    /** Writes one answer, marked if it is not the one expected. */
    void record(String what, boolean expected) {
        answers.add(what + (expected ? "" : " (not as expected)"));
        asExpected &= expected;
    }

    /** Writes what was seen into the detail, outside the verdict: printed only, it proves nothing. */
    void note(String what) {
        notes.add(what);
    }

    /** Notes that the scene is not as it was to be made, and why; the check then fails whatever it answered. */
    void cannotStage(String why) {
        notStaged.add(why);
    }

    boolean staged() {
        return notStaged.isEmpty();
    }

    Check.Outcome outcome() {
        String detail = String.join("; ", answers)
                + (notes.isEmpty() ? "" : "; noted, not judged: " + String.join("; ", notes))
                + (notStaged.isEmpty() ? "" : "; cannot stage: " + String.join("; ", notStaged));
        return asExpected && notStaged.isEmpty() ? Check.Outcome.pass(detail) : Check.Outcome.fail(detail);
    }

    static String fmt(String pattern, Object... args) {
        return String.format(Locale.ROOT, pattern, args);
    }
}
