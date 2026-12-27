package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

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

    @Test
    void nothingIsSaidWhileTheRecordHoldsAll() {
        assertEquals(List.of(), notice.toTell(List.of()));
    }

    /** Fails if what was told is not kept: {@code told.replaceWith(List.of())}. */
    @Test
    void aPieceIsToldOfOnceHoweverLongItStays() {
        assertEquals(List.of(BONE), notice.toTell(List.of("bone")));
        for (int tick = 0; tick < 100; tick++) {
            assertEquals(List.of(), notice.toTell(List.of("bone")));
        }
    }

    @Test
    void aFurtherPieceIsToldOfOfAnotherNameOrTheSame() {
        notice.toTell(List.of("bone"));
        assertEquals(List.of(BREAD), notice.toTell(List.of("bread", "bone")));
        assertEquals(List.of(BONE), notice.toTell(List.of("bone", "bread", "bone")));
        assertEquals(List.of(), notice.toTell(List.of("bone", "bone", "bread")));
    }

    @Test
    void twoOfOneNameAtOnceAreOneLine() {
        assertEquals(List.of(BONE, BREAD), notice.toTell(List.of("bone", "bone", "bread")));
        assertEquals(List.of(), notice.toTell(List.of("bone", "bone", "bread")));
    }

    /** Fails if what was told is only ever added to. */
    @Test
    void aPieceThatWentAndCameBackIsToldOfAgain() {
        notice.toTell(List.of("bone", "bone"));
        assertEquals(List.of(), notice.toTell(List.of("bone")));
        assertEquals(List.of(BONE), notice.toTell(List.of("bone", "bone")));
        assertEquals(List.of(), notice.toTell(List.of()));
        assertEquals(List.of(BONE), notice.toTell(List.of("bone")));
    }
}
