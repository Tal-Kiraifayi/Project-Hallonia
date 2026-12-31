package dev.hallonia.spike.paper.errand;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** What the owner reads when no crop is left to harvest: "no ripe crop" only if none stands ripe (issue 511). */
class HarvestCropsTest {
    @Test
    void withNoRipeCropItSaysThereIsNone() {
        assertEquals("there is no ripe crop within 16 blocks of you", HarvestCrops.noCropLeft(false).forOwner());
    }

    @Test
    void whileARefusedCropStandsRipeItDoesNotSayThereIsNone() {
        assertEquals("there is no ripe crop they can harvest within 16 blocks of you",
                HarvestCrops.noCropLeft(true).forOwner());
    }
}
