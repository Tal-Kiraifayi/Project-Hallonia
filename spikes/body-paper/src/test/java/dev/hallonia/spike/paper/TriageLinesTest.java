package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.loop.EventDetail;
import java.util.List;
import java.util.Optional;
import org.bukkit.Location;
import org.junit.jupiter.api.Test;

/** Triage lines no check reaches, written out in full. */
class TriageLinesTest {
    /** A place with no world: these lines read only its coordinates. */
    private static final Location AT_THE_OAK = new Location(null, 3, 101, 8);
    /** 20 blocks to the west of the oak, so the oak is 20 blocks to the east of its owner. */
    private static final Location OWNER_WEST_OF_THE_OAK = new Location(null, -17, 101, 8);

    /** The backlog's next line is a message of its own, so it names the companion first. */
    @Test
    void theNextLineNamesTheCompanion() {
        Errand.PartDone unit = new Errand.PartDone("the oak at 3 101 8", "is part cut", null);
        assertEquals("Ranger will gather crops once they have finished the oak at 3 101 8.",
                TriageLines.nextAfterUnit("Ranger", errand("gather crops", "", null), unit));
    }

    /**
     * Each line names the companion by the name it is given, whatever it is, in the place the name always had. The lines
     * are written out in full, with another name than the demo gives its companion.
     */
    @Test
    void everyLineCarriesTheNameGiven() {
        Errand.PartDone unit = new Errand.PartDone("the oak at 3 101 8", "is part cut", AT_THE_OAK);
        Errand wood = errand("gather wood", "3 of 8 logs", unit);
        Errand crops = errand("gather crops", "", null);
        WaitingJob waiting = new WaitingJob(wood, AT_THE_OAK);
        assertEquals("Nothing waits: Wren has no jobs set aside.", TriageLines.nothingWaits("Wren"));
        assertEquals("Wren will finish the oak at 3 101 8 first, then gather crops.",
                TriageLines.finishUnitFirst("Wren", unit, crops));
        assertEquals("Wren has put gathering wood aside with 3 of 8 logs. They go back to it afterwards.",
                TriageLines.setAsideForAnErrand("Wren", wood));
        assertEquals("Wren has put gathering wood aside: the oak at 3 101 8 is part cut. /companion resume sends them back,"
                + " /companion drop forgets it.", TriageLines.setAsideForAnOrder("Wren", wood));
        assertEquals("Wren has put gathering wood aside: you are more than 16 blocks away, and the oak at 3 101 8 is part cut."
                + " /companion resume sends them back, /companion drop forgets it.", TriageLines.setAsideOwnerFar("Wren", wood));
        assertEquals("Wren already has 8 jobs waiting, so they have stopped gathering wood for good: nothing will finish the"
                + " oak at 3 101 8, which is part cut.", TriageLines.stoppedForGood("Wren", wood));
        assertEquals("Wren already has 8 jobs waiting, so they will not take on another. /companion backlog lists them,"
                + " /companion drop forgets them.", TriageLines.backlogFull("Wren"));
        assertEquals("Wren does not know how urgent or important \"hold\" is against their other work, so they have done"
                + " nothing about it.", TriageLines.cannotWeigh("Wren", "hold"));
        assertEquals("Wren is back to gathering wood.", TriageLines.backTo("Wren", wood));
        assertEquals("Wren has gathering wood waiting 20 blocks to the east of you, at the oak at 3 101 8. They go back to it"
                + " when you are within 16 blocks of it.", TriageLines.waitsOutOfRange("Wren", waiting, OWNER_WEST_OF_THE_OAK));
        assertEquals("Wren is busy gathering wood. They go back to their waiting jobs when that is done.",
                TriageLines.busyWith("Wren", wood));
        assertEquals(List.of("Wren has 1 job waiting, oldest first:",
                        "1. Gathering wood, with 3 of 8 logs, and the oak at 3 101 8 is part cut."),
                TriageLines.backlog("Wren", List.of(waiting)));
        assertEquals("Wren will gather crops once they have finished the oak at 3 101 8.",
                TriageLines.nextAfterUnit("Wren", crops, unit));
        assertEquals("Wren has forgotten 1 waiting job. Nothing will finish the oak at 3 101 8, which is part cut.",
                TriageLines.dropped("Wren", List.of(waiting)));
    }

    /** A stand-in errand: its name ("gather wood", doing "gathering wood"), its progress and the piece part done, if any. */
    private static Errand errand(String name, String progress, Errand.PartDone partDone) {
        return new Errand() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String doing() {
                return name.replace("gather ", "gathering ");
            }

            @Override
            public String progress() {
                return progress;
            }

            @Override
            public Optional<PartDone> partDone() {
                return Optional.ofNullable(partDone);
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
    }
}
