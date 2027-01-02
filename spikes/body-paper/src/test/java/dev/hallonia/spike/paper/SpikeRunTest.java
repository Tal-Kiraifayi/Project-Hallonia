package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What the runner writes in a cell of the results file: one line, no tab, and whole characters. */
class SpikeRunTest {
    /** An emoji of two halves, a surrogate pair. */
    private static final String WHOLE = "\ud83d\ude00";

    @TempDir
    private Path folder;

    @Test
    void aCellIsOneLineWithNoTab() {
        assertEquals("one / two / three four", SpikeRun.inOneCell("one\r\ntwo\nthree\tfour"));
        assertEquals("null", SpikeRun.inOneCell(null));
    }

    @Test
    void halfACharacterIsReplacedAndAWholeOneStays() {
        assertEquals("a " + WHOLE + " b?", SpikeRun.inOneCell("a " + WHOLE + " b\ud83d"));
        assertEquals("? c", SpikeRun.inOneCell("\ude00 c"));
    }

    /** Server run 199: the file ended in the row that held half a character, and a later row was missing. */
    @Test
    void theRowsAfterHalfACharacterAreInTheFile() throws IOException {
        Path results = folder.resolve("results.tsv");
        Files.write(results, List.of(SpikeRun.inOneCell("cut \ud800"), "the next row"));
        assertEquals(List.of("cut ?", "the next row"), Files.readAllLines(results));
    }
}
