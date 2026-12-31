package dev.hallonia.spike.paper.errand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.loop.EventDetail.ReasonCode;
import dev.hallonia.spike.paper.work.ErrandEnding;
import org.junit.jupiter.api.Test;

/**
 * A gathering errand's ending is its stop line's words and nothing else. The owner's full-pack line, which follows a full
 * pack's stop line, is no part of the ending's reason or tally (the loop contract, W4: "the owner's line is no part of an
 * event's reason or tally"; the Epic 0 design, decision 34). The stop line is the one the gathering checks read in full:
 * "Ranger has stopped gathering wood: their pack is full. They picked up 2 logs."
 */
class GatherStopTest {
    private static final String LONG_LINE =
            "My inventory is full. I cannot carry anymore. Take some things from me if I need to carry something else.";
    private static final String SHORT_LINE = "Aren't you gonna get that?";

    @Test
    void aFullPacksEndingIsTheStopLinesReasonAndTallyAndNotTheOwnersFullPackLine() {
        GatherStop stopped = new GatherStop("gather", "gathering wood");
        GatherStop.Reason why = new GatherStop.Reason("pack full", "their pack is full");
        String tally = "They picked up 2 logs.";

        ErrandEnding ending = GatherStop.ending(ReasonCode.PACK_FULL, why, tally);

        assertEquals(new ErrandEnding(ReasonCode.PACK_FULL, "their pack is full", "They picked up 2 logs."), ending);
        assertEquals("Ranger has stopped gathering wood: their pack is full. They picked up 2 logs.", stopped.ownerLine("Ranger", why, tally));
        for (String ownersLine : new String[] {LONG_LINE, SHORT_LINE}) {
            assertFalse(ending.reason().contains(ownersLine), "the reason holds the owner's line");
            assertFalse(ending.tally().contains(ownersLine), "the tally holds the owner's line");
        }
    }

    /** The checks match the stop line by {@link GatherStop#stoppedPrefix}; the line the errand logs starts with it, in today's words. */
    @Test
    void theLoggedStopLineStartsWithTheSharedPrefixForEachLogWord() {
        GatherStop.Reason why = new GatherStop.Reason("pack full", "their pack is full");
        assertEquals("gather stopped", GatherStop.stoppedPrefix(GatherStop.GATHER_WORD));
        assertEquals("harvest stopped", GatherStop.stoppedPrefix(GatherStop.HARVEST_WORD));
        GatherStop gather = new GatherStop(GatherStop.GATHER_WORD, "gathering wood");
        GatherStop harvest = new GatherStop(GatherStop.HARVEST_WORD, "gathering crops");
        assertEquals("gather stopped: pack full; 1 log gathered", gather.logLine(why, "1 log gathered"));
        assertEquals("harvest stopped: pack full; 2 plants harvested", harvest.logLine(why, "2 plants harvested"));
        assertTrue(gather.logLine(why, "x").startsWith(GatherStop.stoppedPrefix(GatherStop.GATHER_WORD)));
        assertTrue(harvest.logLine(why, "x").startsWith(GatherStop.stoppedPrefix(GatherStop.HARVEST_WORD)));
    }

    /** The stop line names the companion by the name it is given, whatever it is. */
    @Test
    void theStopLineCarriesTheNameGiven() {
        GatherStop stopped = new GatherStop("gather", "gathering wood");
        GatherStop.Reason why = new GatherStop.Reason("pack full", "their pack is full");
        assertEquals("Wren has stopped gathering wood: their pack is full. They picked up 2 logs.",
                stopped.ownerLine("Wren", why, "They picked up 2 logs."));
    }

    /** A reason with a sentence after it ("The nearest they can see is ...") is carried whole, as it was said. */
    @Test
    void aReasonWithASentenceAfterItIsCarriedWhole() {
        GatherStop.Reason why = new GatherStop.Reason("no tree in range", "there is no tree they can cut within 16 blocks of you")
                .and("The nearest they can see is an oak 20 blocks to the east");
        assertEquals(new ErrandEnding(ReasonCode.NOTHING_IN_REACH,
                        "there is no tree they can cut within 16 blocks of you. The nearest they can see is an oak 20 blocks to the east",
                        "They picked up 0 logs."),
                GatherStop.ending(ReasonCode.NOTHING_IN_REACH, why, "They picked up 0 logs."));
    }
}
