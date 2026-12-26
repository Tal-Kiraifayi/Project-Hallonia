package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class StandingPlaceTest {
    private static final String WORLD = "world";
    /** Yaw 0 faces +Z, which the game calls south; pitch 30 looks down. */
    private static final Facing SOUTH_LOOKING_DOWN = new Facing(0.0F, 30.0F);

    private static Position at(double x, double y, double z) {
        return new Position(WORLD, x, y, z);
    }

    private static Standing standing(double x, double y, double z, Facing facing) {
        return new Standing(at(x, y, z), facing);
    }

    private static FakeGround groundOf(BlockWorld blocks) {
        return new FakeGround().with(WORLD, blocks);
    }

    @Test
    void theUsualSpotIsTwoBlocksInFrontOfTheOwnerFacingThem() {
        Standing spot = StandingPlace.usualSpot(at(0.5, 1.0, 0.5), SOUTH_LOOKING_DOWN);
        assertEquals(at(0.5, 1.0, 2.5), spot.at());
        assertEquals(new Facing(180.0F, 0.0F), spot.facing());
        assertEquals(2.0, StandingPlace.IN_FRONT);
    }

    @Test
    void theUsualSpotTurnsWithTheOwnerToTheLastBit() {
        Standing spot = StandingPlace.usualSpot(at(0.5, 64.0, 0.5), new Facing(90.0F, -15.0F));
        assertEquals(-1.5, spot.at().x());
        assertEquals(64.0, spot.at().y());
        assertEquals(0.5000000000000001, spot.at().z());
        assertEquals(new Facing(270.0F, 0.0F), spot.facing());
    }

    @Test
    void besideTheOwnerIsTheGroundUnderTheUsualSpotInTheMiddleOfItsBlock() {
        FakeOwner owner = new FakeOwner(at(0.3, 1.0, 0.3), SOUTH_LOOKING_DOWN);
        Optional<Standing> place = StandingPlace.besideOwner(groundOf(new BlockWorld().floor(-5, -5, 5, 5)), owner);
        assertEquals(Optional.of(standing(0.5, 1.0, 2.5, new Facing(180.0F, 0.0F))), place);
    }

    @Test
    void withAWallInTheUsualSpotItIsTheGroundUnderTheOwnerFacingAsTheUsualSpot() {
        FakeOwner owner = new FakeOwner(at(0.3, 1.0, 0.3), SOUTH_LOOKING_DOWN);
        BlockWorld blocks = new BlockWorld().floor(-5, -5, 5, 5).wall(0, 2, 0, 2);
        assertEquals(Optional.of(standing(0.5, 1.0, 0.5, new Facing(180.0F, 0.0F))),
                StandingPlace.besideOwner(groundOf(blocks), owner));
    }

    @Test
    void ofTheTwoPlacesTheOneNearerTheUsualSpotIsTaken() {
        FakeOwner owner = new FakeOwner(at(0.5, 1.0, 0.5), SOUTH_LOOKING_DOWN);
        Facing facingThem = new Facing(180.0F, 0.0F);
        BlockWorld level = new BlockWorld().floor(-5, -5, 5, 5);
        assertEquals(Optional.of(standing(0.5, 1.0, 2.5, facingThem)),
                StandingPlace.besideOwner(groundOf(level), owner), "both on the floor: the usual column");
        BlockWorld ledge = new BlockWorld().solid(0, 0, 0).solid(0, -10, 2);
        assertEquals(Optional.of(standing(0.5, 1.0, 0.5, facingThem)),
                StandingPlace.besideOwner(groundOf(ledge), owner), "the usual column's ground 10 down: the owner's");
    }

    @Test
    void anOwnerInTheAirIsPutOnTheGroundBelow() {
        FakeOwner owner = new FakeOwner(at(0.5, 21.0, 0.5), SOUTH_LOOKING_DOWN);
        assertEquals(Optional.of(standing(0.5, 1.0, 2.5, new Facing(180.0F, 0.0F))),
                StandingPlace.besideOwner(groundOf(new BlockWorld().floor(-5, -5, 5, 5)), owner));
    }

    @Test
    void anOwnerInAWorldWithNoTerrainHasNoPlaceBesideThem() {
        FakeOwner owner = new FakeOwner(new Position("elsewhere", 0.5, 1.0, 0.5), SOUTH_LOOKING_DOWN);
        assertEquals(Optional.empty(),
                StandingPlace.besideOwner(groundOf(new BlockWorld().floor(-5, -5, 5, 5)), owner));
    }

    @Test
    void besideAnOwnerWhoseUsualSpotIsInAChunkNotLoadedItStandsUnderThemAndLoadsNothing() {
        FakeOwner owner = new FakeOwner(at(0.5, 1.0, 14.5), SOUTH_LOOKING_DOWN);
        FakeGround ground = groundOf(new BlockWorld().floor(-5, 10, 5, 20)).notLoaded(WORLD, 0, 1).refusingLoads();
        assertEquals(Optional.of(standing(0.5, 1.0, 14.5, new Facing(180.0F, 0.0F))),
                StandingPlace.besideOwner(ground, owner));
        assertEquals(List.of(), ground.loads());
        assertFalse(ground.isLoaded(WORLD, 0, 1));
    }

    /**
     * The usual column's ground a block below the owner's feet, in a chunk that is not loaded: the look beside the owner
     * loads nothing, so it stands under them. With that chunk loaded, the lower ground in the usual column is the place.
     */
    @Test
    void withTheUsualColumnsLowerGroundInAChunkNotLoadedItStandsUnderTheOwnerAndLoadsNothing() {
        FakeOwner owner = new FakeOwner(at(0.5, 1.0, 14.5), SOUTH_LOOKING_DOWN);
        Facing facingThem = new Facing(180.0F, 0.0F);
        BlockWorld blocks = new BlockWorld().solid(0, 0, 14).solid(0, -1, 16);
        FakeGround notLoaded = groundOf(blocks).notLoaded(WORLD, 0, 1).refusingLoads();
        assertEquals(Optional.of(standing(0.5, 1.0, 14.5, facingThem)), StandingPlace.besideOwner(notLoaded, owner));
        assertEquals(List.of(), notLoaded.loads());
        assertFalse(notLoaded.isLoaded(WORLD, 0, 1));
        assertEquals(Optional.of(standing(0.5, 0.0, 16.5, facingThem)), StandingPlace.besideOwner(groundOf(blocks), owner),
                "loaded, the usual column's ground a block lower is the place");
    }

    @Test
    void aSpotInsideABlockHasNoGroundBelow() {
        BlockWorld blocks = new BlockWorld().floor(-5, -5, 5, 5).solid(0, 5, 0);
        assertEquals(Optional.empty(), StandingPlace.groundBelow(blocks, standing(0.5, 5.2, 0.5, SOUTH_LOOKING_DOWN)));
    }

    @Test
    void lookingDownStopsAtSomethingHarmful() {
        BlockWorld blocks = new BlockWorld().floor(-5, -5, 5, 5).harmful(0, 3, 0);
        assertEquals(Optional.empty(), StandingPlace.groundBelow(blocks, standing(0.5, 5.0, 0.5, SOUTH_LOOKING_DOWN)));
    }

    @Test
    void waterUnderItsSurfaceIsFloatedInHalfABlockUp() {
        BlockWorld blocks = new BlockWorld().floor(-5, -5, 5, 5).water(0, 1, 0).water(0, 2, 0).water(0, 3, 0);
        assertEquals(Optional.of(standing(0.5, 2.5, 0.5, SOUTH_LOOKING_DOWN)),
                StandingPlace.groundBelow(blocks, standing(0.5, 2.0, 0.5, SOUTH_LOOKING_DOWN)),
                "a block under the surface, as an owner swimming there");
    }

    @Test
    void waterUnderARoofLowerThanTheBodyIsNotStoodIn() {
        BlockWorld open = new BlockWorld().harmful(0, 0, 0).water(0, 1, 0).water(0, 2, 0);
        Standing underTheSurface = standing(0.5, 1.0, 0.5, SOUTH_LOOKING_DOWN);
        assertEquals(Optional.of(standing(0.5, 1.5, 0.5, SOUTH_LOOKING_DOWN)),
                StandingPlace.groundBelow(open, underTheSurface), "with no roof it floats");
        assertEquals(Optional.empty(), StandingPlace.groundBelow(open.solid(0, 3, 0), underTheSurface));
    }

    @Test
    void nothingIsLookedForBelowTheLowestHeight() {
        BlockWorld blocks = new BlockWorld().lowest(-3);
        assertEquals(Optional.empty(), StandingPlace.groundBelow(blocks, standing(0.5, 5.0, 0.5, SOUTH_LOOKING_DOWN)));
        assertEquals(List.of(), blocks.askedAtOrBelow(-4));
        assertFalse(blocks.askedAtOrBelow(-3).isEmpty(), "it looked as far as the lowest height");
    }

    @Test
    void theNearestIsTheSpotsOwnBlockThenTheBlocksRoundIt() {
        BlockWorld blocks = new BlockWorld().floor(-5, -5, 5, 5);
        Standing spot = standing(0.5, 1.0, 0.5, SOUTH_LOOKING_DOWN);
        assertEquals(Optional.of(spot), StandingPlace.nearest(groundOf(blocks), spot), "its own block");
        blocks.fill(0, 1, 0, 0, 4, 0);
        assertEquals(Optional.of(standing(-0.5, 1.0, 0.5, SOUTH_LOOKING_DOWN)),
                StandingPlace.nearest(groundOf(blocks), spot), "built over, its column too: the first round it, level, the lower x");
    }

    @Test
    void theNearestLoadsTheChunkBeforeItLooks() {
        FakeGround ground = groundOf(new BlockWorld().floor(-5, -5, 5, 5)).notLoaded(WORLD, 0, 0);
        Standing spot = standing(0.5, 1.0, 0.5, SOUTH_LOOKING_DOWN);
        assertEquals(Optional.of(spot), StandingPlace.nearest(ground, spot));
        assertEquals(List.of("load world 0 0"), ground.loads());
        assertEquals("load world 0 0", ground.asked().get(0), "loaded before the first question");
    }

    @Test
    void aSpotInAWorldNotLoadedHasNoNearestAndLoadsNothing() {
        FakeGround ground = groundOf(new BlockWorld().floor(-5, -5, 5, 5));
        Standing spot = new Standing(new Position("gone", 0.5, 1.0, 0.5), SOUTH_LOOKING_DOWN);
        assertEquals(Optional.empty(), StandingPlace.nearest(ground, spot));
        assertEquals(List.of(), ground.asked());
    }

    @Test
    void aPlaceFoundFacesAsTheSpotDoes() {
        Facing stoodLooking = new Facing(37.0F, 20.0F);
        Optional<Standing> place = StandingPlace.nearest(groundOf(new BlockWorld().floor(-5, -5, 5, 5)),
                standing(2.7, 1.0, -3.2, stoodLooking));
        assertEquals(Optional.of(standing(2.5, 1.0, -3.5, stoodLooking)), place);
    }

    @Test
    void withinAChunkOfLoadsNothing() {
        FakeGround ground = groundOf(new BlockWorld().floor(16, 0, 20, 2)).notLoaded(WORLD, 1, 0).refusingLoads();
        assertEquals(Optional.empty(), StandingPlace.withinAChunkOf(ground, standing(10.5, 1.0, 0.5,
                SOUTH_LOOKING_DOWN)), "the only ground is in a chunk not loaded");
        assertEquals(List.of(), ground.loads());
        assertTrue(ground.asked().size() > 1, "it looked");
    }

    @Test
    void withinAChunkOfAnOwnerInAWorldWithNoTerrainIsNoneAndAsksNothing() {
        FakeGround ground = groundOf(new BlockWorld().floor(-5, -5, 5, 5)).refusingLoads();
        assertEquals(Optional.empty(), StandingPlace.withinAChunkOf(ground,
                new Standing(new Position("gone", 0.5, 1.0, 0.5), SOUTH_LOOKING_DOWN)));
        assertEquals(List.of(), ground.asked());
    }

    @Test
    void withinAChunkOfFacesAsTheOwnerDoes() {
        Facing ownerLooks = new Facing(-60.0F, 30.0F);
        Optional<Standing> place = StandingPlace.withinAChunkOf(groundOf(new BlockWorld().floor(5, 0, 6, 0)),
                standing(0.5, 1.0, 0.5, ownerLooks));
        assertEquals(Optional.of(standing(5.5, 1.0, 0.5, ownerLooks)), place);
    }

    @Test
    void theFirstAmongIsTheFirstStandingPlaceThatFits() {
        BlockWorld blocks = new BlockWorld().floor(-5, -5, 5, 5);
        List<Cell> cells = List.of(new Cell(0, 5, 0), new Cell(1, 1, 0), new Cell(2, 1, 0));
        assertEquals(Optional.of(new Cell(1, 1, 0)), StandingPlace.firstAmong(blocks, cells, (cell, floor) -> true));
        assertEquals(Optional.of(new Cell(2, 1, 0)),
                StandingPlace.firstAmong(blocks, cells, (cell, floor) -> cell.x() > 1));
        assertEquals(Optional.empty(), StandingPlace.firstAmong(blocks, cells, (cell, floor) -> floor > 1.0));
    }

    /**
     * StandingPlace.java:48-49: besideOwner takes the ground under the usual spot or under the owner, "whichever is nearer
     * the usual spot; the usual spot's when they are as near". The owner's ground is 2 blocks across from the usual
     * spot and level with it (squared distance 4); the usual column's ground is 2 blocks below it (also 4). It catches
     * a comparison that lets the owner's place win a tie.
     */
    @Test
    void whenTheTwoPlacesAreAsNearTheUsualSpotsIsTaken() {
        FakeOwner owner = new FakeOwner(at(0.5, 1.0, 0.5), SOUTH_LOOKING_DOWN);
        BlockWorld tie = new BlockWorld().solid(0, 0, 0).solid(0, -2, 2);
        assertEquals(Optional.of(standing(0.5, -1.0, 2.5, new Facing(180.0F, 0.0F))),
                StandingPlace.besideOwner(groundOf(tie), owner));
    }

    /**
     * StandingPlace.java:103-104: nearest looks "as far as 3 blocks across and 2 up or down ({@link NearbyCells});
     * empty if none within that is one". A lone floor block 3 across, or 2 up, from the spot's block is found; one 4
     * across, or 3 up, is not. It catches a reach wider or narrower than those numbers.
     */
    @Test
    void theNearestLooksAsFarAsThreeAcrossAndTwoUpAndNoFurther() {
        Standing spot = standing(0.5, 1.0, 0.5, SOUTH_LOOKING_DOWN);
        assertEquals(Optional.of(standing(3.5, 1.0, 0.5, SOUTH_LOOKING_DOWN)),
                StandingPlace.nearest(groundOf(new BlockWorld().solid(3, 0, 0)), spot), "3 across");
        assertEquals(Optional.empty(), StandingPlace.nearest(groundOf(new BlockWorld().solid(4, 0, 0)), spot),
                "4 across");
        assertEquals(Optional.of(standing(0.5, 3.0, 0.5, SOUTH_LOOKING_DOWN)),
                StandingPlace.nearest(groundOf(new BlockWorld().solid(0, 2, 0)), spot), "2 up");
        assertEquals(Optional.empty(), StandingPlace.nearest(groundOf(new BlockWorld().solid(0, 3, 0)), spot),
                "3 up");
    }
}
