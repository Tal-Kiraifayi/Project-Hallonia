package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.loop.EventDetail;
import org.junit.jupiter.api.Test;

/** Triage lines no check reaches, written out in full. */
class TriageLinesTest {
    /** The backlog's next line is a message of its own, so it names the companion first. */
    @Test
    void theNextLineNamesTheCompanion() {
        Errand next = new Errand() {
            @Override
            public String name() {
                return "gather crops";
            }

            @Override
            public String orderWord() {
                return "gather";
            }

            @Override
            public boolean tick(Worker worker) {
                return false;
            }

            @Override
            public ErrandEnding ending() {
                return new ErrandEnding(EventDetail.ReasonCode.COUNT_REACHED, "", "");
            }
        };
        Errand.PartDone unit = new Errand.PartDone("the oak at 3 101 8", "is part cut", null);
        assertEquals("Ranger will gather crops once they have finished the oak at 3 101 8.",
                TriageLines.nextAfterUnit(next, unit));
    }
}
