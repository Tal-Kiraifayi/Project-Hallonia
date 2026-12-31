package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.RefusedDeeds.Deed;
import dev.hallonia.spike.paper.errand.GatherStop;
import dev.hallonia.spike.paper.errand.RefusedWork;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The words a gathering job's owner reads of refusals, once, in the line that it has stopped (issue 511, the owner's
 * ruling of 2026-12-29; the form is that of part 1's sentence).
 */
class RefusedWorkTest {
    private static final Deed CUT = new Deed("cut", "trees");
    private static final Deed PLANT = new Deed("plant", "saplings");
    private final RefusedWork work = new RefusedWork();

    @Test
    void aJobWithNothingRefusedSaysNothingOfIt() {
        assertEquals(Optional.empty(), work.note());
        assertFalse(work.isTooMuch());
    }

    @Test
    void aJobThatEndsForAnotherReasonAddsOneSentence() {
        work.refused(CUT);
        work.refused(PLANT);
        assertFalse(work.isTooMuch());
        assertEquals(Optional.of("They may not cut 1 of the trees or plant 1 of the saplings here: this place is"
                + " protected, or you may not build here."), work.note());
    }

    @Test
    void theThirdRefusalIsTheReasonTheJobStops() {
        for (int time = 0; time < 3; time++) {
            work.refused(CUT);
        }
        assertTrue(work.isTooMuch());
        assertEquals("Ranger has stopped gathering wood: they may not cut 3 of the trees here: this place is protected,"
                + " or you may not build here. They picked up 0 logs.", new GatherStop("gather", "gathering wood")
                .ownerLine("Ranger", work.tooMany(), "They picked up 0 logs."));
        assertEquals("refused 3 times", work.tooMany().forLog());
    }

    /** "After three refusals in one job": a job set aside and taken up again is the same job. */
    @Test
    void settingTheJobAsideKeepsTheCountAndLooksForTheOwnerAfresh() {
        work.refused(CUT);
        work.refused(CUT);
        work.ownerIsAway();
        assertTrue(work.isOwnerAway());
        work.pause();
        assertFalse(work.isOwnerAway());
        work.refused(CUT);
        assertTrue(work.isTooMuch());
    }

    /** The owner's rule of 2026-12-27: what is not supported is said, with why. */
    @Test
    void whatAnotherPluginKeepsChangingIsLeftWithAReason() {
        assertEquals("They left the oak at 1 2 3 standing: another plugin changed it each time they were about to break"
                + " it.", RefusedWork.keptChanging("the oak at 1 2 3"));
    }

    /** "An owner who can't be asked ... gets its own sentence, not the one for a protected place." */
    @Test
    void anOwnerWhoCannotBeAskedReadsASentenceOfItsOwn() {
        String away = " here while you are away: what you may do here can only be asked while you are in this world";
        assertEquals("they may not cut trees" + away, reasonOf(GatherWood.Stop.OWNER_AWAY));
        assertEquals("they may not harvest crops" + away, reasonOf(HarvestCrops.Stop.OWNER_AWAY));
    }

    /** The owner's wording of 2026-12-30, word for word: three refused items end the job as three trees do. */
    @Test
    void theThirdRefusedItemIsTheReasonTheJobStops() {
        for (int time = 0; time < 3; time++) {
            work.refused(RefusedWork.PICK_UP);
        }
        assertTrue(work.isTooMuch());
        assertEquals("Ranger has stopped gathering wood: they may not pick up 3 of the items here: this place is"
                + " protected, or you may not build here.", new GatherStop("gather", "gathering wood")
                .ownerLine("Ranger", work.tooMany(), "").strip());
    }

    /** "Count each item entity once": the ones that come after the limit are not told, so the line says 3. */
    @Test
    void itemsAfterTheLimitAreNotCounted() {
        for (int time = 0; time < 5; time++) {
            work.refused(RefusedWork.PICK_UP);
        }
        assertEquals(Optional.of("They may not pick up 3 of the items here: this place is protected, or you may not"
                + " build here."), work.note());
    }

    /** Items count toward the same three, but a planting is still asked after them: no replant is lost. */
    @Test
    void refusedItemsCountToTheLimitButNotToThatOfBlocks() {
        work.refused(CUT);
        work.refused(CUT);
        assertFalse(work.isTooMuch());
        work.refused(RefusedWork.PICK_UP);
        assertTrue(work.isTooMuch());
        assertFalse(work.blocksAreTooMuch());
        assertEquals("they may not cut 2 of the trees or pick up 1 of the items here: this place is protected, or you"
                + " may not build here", work.tooMany().forOwner());
    }

    /** The owner's wording of 2026-12-30 for an owner who cannot be asked about an item. */
    @Test
    void anOwnerWhoCannotBeAskedAboutAnItemReadsASentenceOfItsOwn() {
        assertEquals("they may not pick up items here while you are away: what you may do here can only be asked while"
                + " you are in this world", RefusedWork.ITEMS_AWAY.forOwner());
        work.ownerIsAwayForItems();
        assertTrue(work.isOwnerAwayForItems());
        work.pause();
        assertFalse(work.isOwnerAwayForItems());
    }

    private static String reasonOf(GatherWood.Stop stop) {
        return stop.reason().forOwner();
    }

    private static String reasonOf(HarvestCrops.Stop stop) {
        return stop.reason().forOwner();
    }
}
