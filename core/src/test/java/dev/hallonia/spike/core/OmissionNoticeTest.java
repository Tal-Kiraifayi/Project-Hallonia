package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the task of the slice that hands over what is in no record. The owner is told once, by the piece's
 * name; a further piece later is told of too; unchanged ticks say nothing.
 */
class OmissionNoticeTest {
    private static final String BONE = WorkLines.cannotSave("bone");
    private static final String BREAD = WorkLines.cannotSave("bread");

    private final OmissionNotice notice = new OmissionNotice();

    /** The lines the owner is told for this ask, with every send succeeding. */
    private List<String> said(List<String> leftOut) {
        List<String> lines = new ArrayList<>();
        notice.toTell(leftOut, false, lines::add);
        return lines;
    }

    @Test
    void nothingIsSaidWhileTheRecordHoldsAll() {
        assertEquals(List.of(), said(List.of()));
    }

    /** Fails if what was told is not kept: {@code told.replaceWith(List.of())}. */
    @Test
    void aPieceIsToldOfOnceHoweverLongItStays() {
        assertEquals(List.of(BONE), said(List.of("bone")));
        for (int tick = 0; tick < 100; tick++) {
            assertEquals(List.of(), said(List.of("bone")));
        }
    }

    @Test
    void aFurtherPieceIsToldOfOfAnotherNameOrTheSame() {
        said(List.of("bone"));
        assertEquals(List.of(BREAD), said(List.of("bread", "bone")));
        assertEquals(List.of(BONE), said(List.of("bone", "bread", "bone")));
        assertEquals(List.of(), said(List.of("bone", "bone", "bread")));
    }

    @Test
    void twoOfOneNameAtOnceAreOneLine() {
        assertEquals(List.of(BONE, BREAD), said(List.of("bone", "bone", "bread")));
        assertEquals(List.of(), said(List.of("bone", "bone", "bread")));
    }

    /** Fails if what was told is only ever added to. */
    @Test
    void aPieceThatWentAndCameBackIsToldOfAgain() {
        said(List.of("bone", "bone"));
        assertEquals(List.of(), said(List.of("bone")));
        assertEquals(List.of(BONE), said(List.of("bone", "bone")));
        assertEquals(List.of(), said(List.of()));
        assertEquals(List.of(BONE), said(List.of("bone")));
    }

    /** LIM-20. Fails if a piece told of before the doubt is not told of again with the warning. */
    @Test
    void withItemsInDoubtTheLineWarnsOnceAlsoOfAPieceToldOfBefore() {
        said(List.of("bone"));
        List<String> lines = new ArrayList<>();
        notice.toTell(List.of("bone", "bread"), true, lines::add);
        assertEquals(List.of(WorkLines.cannotSaveOrHandBack("bone"), WorkLines.cannotSaveOrHandBack("bread")), lines);
        notice.toTell(List.of("bone", "bread"), true, lines::add);
        assertEquals(2, lines.size());
    }

    /** Counted after the send: fails if a line counts as told before its send has returned. */
    @Test
    void aLineWhoseSendThrewIsTriedAgainAndTheOthersAreSentAllTheSame() {
        List<String> sent = new ArrayList<>();
        assertThrows(IllegalStateException.class, () -> notice.toTell(List.of("bone", "bread"), false, line -> {
            if (line.equals(BONE)) {
                throw new IllegalStateException("not sent");
            }
            sent.add(line);
        }));
        assertEquals(List.of(BREAD), sent);
        assertEquals(List.of(BONE), said(List.of("bone", "bread")));
        assertEquals(List.of(), said(List.of("bone", "bread")));
    }

    /** Fails if the same exception thrown twice is added as suppressed to itself, which itself throws. */
    @Test
    void theSameExceptionThrownTwiceStillSendsTheRest() {
        IllegalStateException same = new IllegalStateException("one object");
        List<String> sent = new ArrayList<>();
        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> notice.toTell(List.of("bone", "bread", "log"), false, line -> {
                    if (line.equals(BONE) || line.equals(BREAD)) {
                        throw same;
                    }
                    sent.add(line);
                }));
        assertEquals(same, thrown);
        assertEquals(List.of(WorkLines.cannotSave("log")), sent);
        assertEquals(List.of(BONE, BREAD), said(List.of("bone", "bread", "log")));
    }

    /** Fails if what was sent before an Error is lost from the count. */
    @Test
    void whatWasSentBeforeAnErrorCountsAsTold() {
        assertThrows(OutOfMemoryError.class, () -> notice.toTell(List.of("bone", "bread"), false, line -> {
            if (line.equals(BREAD)) {
                throw new OutOfMemoryError();
            }
        }));
        assertEquals(List.of(BREAD), said(List.of("bone", "bread")));
    }
}
