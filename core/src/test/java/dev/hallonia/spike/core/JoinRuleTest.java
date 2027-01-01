package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.JoinRule.Aim;
import dev.hallonia.spike.core.JoinRule.KeptPlace;
import dev.hallonia.spike.core.JoinRule.Place;
import dev.hallonia.spike.core.JoinRule.Spot;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Expectations from the Epic 0 design, decision 38 (Confirmed by the owner, 2026-12-08: companions appear at login
 * within 1 chunk; a kept place expires, by default after 30 minutes away), and the table of the rule built from it
 * (Proposed beyond the owner's words): "within 1 chunk" is within 16 blocks of the owner, measured across as the work
 * area measures its 16 blocks, exactly 16 counting as within; a time away of exactly the expiry counts as expired.
 * One test for each row of the table and for its last row, then the edges.
 */
class JoinRuleTest {
    private static final Instant JOINED = Instant.parse("2026-12-08T20:00:00Z");
    private static final String WORLD = "world";
    private static final Spot OWNER = new Spot(WORLD, 100.5, -40.5);
    private static final List<Place> NEAR_THE_OWNER = List.of(Place.BESIDE_THE_OWNER,
            Place.WITHIN_A_CHUNK_OF_THE_OWNER);

    private final JoinRule rule = new JoinRule(CompanionSettings.DEFAULTS, InstantSource.fixed(JOINED));

    private static KeptPlace kept(double x, double z, Duration awayFor) {
        return new KeptPlace(new Spot(WORLD, x, z), JOINED.minus(awayFor));
    }

    private Aim aim(KeptPlace kept) {
        return rule.aim(Optional.of(kept), OWNER);
    }

    @Test
    void row1NoPlaceKeptIsNearTheOwner() {
        Aim aim = rule.aim(Optional.empty(), OWNER);
        assertEquals(Aim.NO_KEPT_PLACE, aim);
        assertEquals(NEAR_THE_OWNER, aim.tries());
    }

    @Test
    void row2AKeptPlaceInAnotherWorldIsNearTheOwner() {
        Aim aim = aim(new KeptPlace(new Spot("world_nether", 100.5, -40.5), JOINED.minus(Duration.ofMinutes(1))));
        assertEquals(Aim.OTHER_WORLD, aim);
        assertEquals(NEAR_THE_OWNER, aim.tries());
    }

    @Test
    void row3AKeptPlaceMoreThan16BlocksAwayIsNearTheOwner() {
        Aim aim = aim(kept(120.5, -40.5, Duration.ofMinutes(1)));
        assertEquals(Aim.MORE_THAN_A_CHUNK_AWAY, aim);
        assertEquals(NEAR_THE_OWNER, aim.tries());
    }

    @Test
    void row4AnOwnerAwayLongerThanTheExpiryIsNearTheOwner() {
        Aim aim = aim(kept(105.5, -40.5, Duration.ofMinutes(45)));
        assertEquals(Aim.AWAY_FOR_THE_EXPIRY, aim);
        assertEquals(NEAR_THE_OWNER, aim.tries());
    }

    @Test
    void row5OtherwiseAtTheKeptPlaceThenNearTheOwner() {
        Aim aim = aim(kept(105.5, -40.5, Duration.ofMinutes(10)));
        assertEquals(Aim.AT_THE_KEPT_PLACE, aim);
        assertEquals(List.of(Place.KEPT_PLACE, Place.BESIDE_THE_OWNER, Place.WITHIN_A_CHUNK_OF_THE_OWNER), aim.tries());
    }

    /** The last row: a kept place no row can read, here one whose place across is not a number, is near the owner. */
    @Test
    void anythingElseIsNearTheOwner() {
        Aim aim = aim(kept(Double.NaN, -40.5, Duration.ofMinutes(10)));
        assertEquals(Aim.ANYTHING_ELSE, aim);
        assertEquals(NEAR_THE_OWNER, aim.tries());
    }

    /** "The first row that holds decides": in another world and over 16 blocks across, row 2 decides, not row 3. */
    @Test
    void anotherWorldDecidesBeforeTheBlocksAcross() {
        Aim aim = aim(new KeptPlace(new Spot("world_nether", 120.5, -40.5), JOINED.minus(Duration.ofMinutes(1))));
        assertEquals(Aim.OTHER_WORLD, aim);
    }

    /** "The first row that holds decides": in another world and away past the expiry, row 2 decides, not row 4. */
    @Test
    void anotherWorldDecidesBeforeTheExpiry() {
        Aim aim = aim(new KeptPlace(new Spot("world_nether", 100.5, -40.5), JOINED.minus(Duration.ofMinutes(45))));
        assertEquals(Aim.OTHER_WORLD, aim);
    }

    /** "The first row that holds decides": more than 16 blocks and away past the expiry, row 3 decides, not row 4. */
    @Test
    void moreThanAChunkAwayDecidesBeforeTheExpiry() {
        assertEquals(Aim.MORE_THAN_A_CHUNK_AWAY, aim(kept(120.5, -40.5, Duration.ofMinutes(45))));
    }

    @Test
    void exactly16BlocksAwayCountsAsWithin() {
        assertEquals(Aim.AT_THE_KEPT_PLACE, aim(kept(100.5, -40.5 + 16.0, Duration.ofMinutes(10))));
        assertEquals(Aim.AT_THE_KEPT_PLACE, aim(kept(100.5 - 16.0, -40.5, Duration.ofMinutes(10))));
    }

    @Test
    void aHairMoreThan16BlocksIsMoreThanAChunkAway() {
        assertEquals(Aim.MORE_THAN_A_CHUNK_AWAY, aim(kept(100.5, -40.5 + Math.nextUp(16.0), Duration.ofMinutes(10))));
    }

    /** Across as the crow flies, not along each axis on its own: 12 and 12 is 16.97 blocks. */
    @Test
    void theBlocksAreCountedStraightAcross() {
        assertEquals(Aim.MORE_THAN_A_CHUNK_AWAY, aim(kept(112.5, -28.5, Duration.ofMinutes(10))));
        assertEquals(Aim.AT_THE_KEPT_PLACE, aim(kept(111.5, -29.5, Duration.ofMinutes(10))));
    }

    /** Decision 38's row: a time away of exactly 30 minutes counts as expired (Proposed). */
    @Test
    void exactlyTheExpiryCountsAsExpired() {
        assertEquals(Aim.AWAY_FOR_THE_EXPIRY, aim(kept(105.5, -40.5, Duration.ofMinutes(30))));
    }

    @Test
    void oneSecondLessThanTheExpiryUsesTheKeptPlace() {
        assertEquals(Aim.AT_THE_KEPT_PLACE, aim(kept(105.5, -40.5, Duration.ofMinutes(30).minusSeconds(1))));
    }

    /** The expiry is the setting's: 1 minute set, a minute away is expired and 59 seconds is not. */
    @Test
    void theExpiryIsTheSettings() {
        JoinRule oneMinute = new JoinRule(new CompanionSettings(1), InstantSource.fixed(JOINED));
        assertEquals(Aim.AWAY_FOR_THE_EXPIRY, oneMinute.aim(Optional.of(kept(105.5, -40.5, Duration.ofMinutes(1))),
                OWNER));
        assertEquals(Aim.AT_THE_KEPT_PLACE, oneMinute.aim(Optional.of(kept(105.5, -40.5, Duration.ofSeconds(59))),
                OWNER));
    }

    /** 0 minutes: a kept place is never used, even one kept in this very instant. */
    @Test
    void zeroMinutesNeverUsesAKeptPlace() {
        JoinRule never = new JoinRule(new CompanionSettings(0), InstantSource.fixed(JOINED));
        assertEquals(Aim.AWAY_FOR_THE_EXPIRY, never.aim(Optional.of(kept(100.5, -40.5, Duration.ZERO)), OWNER));
        assertEquals(Aim.AWAY_FOR_THE_EXPIRY, never.aim(Optional.of(kept(100.5, -40.5, Duration.ofSeconds(-5))),
                OWNER));
    }

    /** A clock stepped back: a negative time away is less than the expiry, so row 5 (reading 4, accepted). */
    @Test
    void aNegativeTimeAwayUsesTheKeptPlace() {
        assertEquals(Aim.AT_THE_KEPT_PLACE, aim(kept(105.5, -40.5, Duration.ofSeconds(-90))));
    }

    /**
     * The test the game asks of a place it has found, at each try: in the owner's world and within 16 blocks of where
     * the owner is, by the rule's own measure, so a companion appears within 16 blocks of their owner whichever place
     * is tried (decision 38, as ruled for its build on 2026-12-08).
     */
    @Test
    void aPlaceExactly16BlocksAwayIsWithinAChunk() {
        assertTrue(JoinRule.withinAChunk(new Spot(WORLD, 100.5 + 16.0, -40.5), OWNER));
        assertTrue(JoinRule.withinAChunk(new Spot(WORLD, 100.5 + 9.6, -40.5 - 12.8), OWNER));
    }

    @Test
    void aPlaceAHairMoreThan16BlocksAwayIsNotWithinAChunk() {
        Spot ownerAtTheOrigin = new Spot(WORLD, 0.0, 0.0);
        assertFalse(JoinRule.withinAChunk(new Spot(WORLD, -Math.nextUp(16.0), 0.0), ownerAtTheOrigin));
        assertTrue(JoinRule.withinAChunk(new Spot(WORLD, -16.0, 0.0), ownerAtTheOrigin));
    }

    @Test
    void aPlaceInAnotherWorldIsNotWithinAChunk() {
        assertFalse(JoinRule.withinAChunk(new Spot("world_nether", 100.5, -40.5), OWNER));
    }

    /** What is kept is the place and the time of leaving, read from the clock passed in. */
    @Test
    void keepingNotesTheTimeOfLeavingFromTheClock() {
        Spot stood = new Spot(WORLD, 1.5, 2.5);
        assertEquals(new KeptPlace(stood, JOINED), rule.keep(stood));
    }

    /** Dead, or never put anywhere, a companion stood nowhere this visit: nothing is kept. */
    @Test
    void nothingIsKeptForACompanionThatStoodNowhere() {
        assertEquals(Optional.empty(), rule.keep(Optional.empty()));
    }

    /** What an adapter keeps: the place, facing as the body did, and that place with the time, as the rule reads it. */
    @Test
    void whatIsKeptIsThePlaceItsFacingAndTheTimeOfLeaving() {
        Standing stood = new Standing(new Position(WORLD, 1.5, 64.0, 2.5), new Facing(37.0F, 20.0F));
        JoinRule.Kept kept = rule.keep(Optional.of(stood)).orElseThrow();
        assertEquals(stood, kept.stood());
        assertEquals(new KeptPlace(new Spot(WORLD, 1.5, 2.5), JOINED), kept.forTheRule());
    }

    /** The join's aim from what was kept gives the rule's own answers, the owner read by where they are across. */
    @Test
    void aimOnJoiningReadsTheKeptPlaceAsTheRuleDoes() {
        Position owner = new Position(WORLD, OWNER.x(), 70.0, OWNER.z());
        Facing facing = new Facing(0.0F, 0.0F);
        assertEquals(Aim.NO_KEPT_PLACE, rule.aimOnJoining(Optional.empty(), owner));
        Map<KeptPlace, Aim> expected = Map.of(
                new KeptPlace(new Spot("nether", 110.5, -40.5), JOINED.minus(Duration.ofMinutes(1))), Aim.OTHER_WORLD,
                kept(120.5, -40.5, Duration.ofMinutes(1)), Aim.MORE_THAN_A_CHUNK_AWAY,
                kept(110.5, -40.5, Duration.ofMinutes(30)), Aim.AWAY_FOR_THE_EXPIRY);
        expected.forEach((forTheRule, aim) -> {
            Standing stood = new Standing(new Position(forTheRule.stood().world(), forTheRule.stood().x(), 64.0,
                    forTheRule.stood().z()), facing);
            assertEquals(aim, rule.aimOnJoining(Optional.of(new JoinRule.Kept(stood, forTheRule)), owner));
        });
        assertEquals(Aim.AT_THE_KEPT_PLACE, rule.aimOnJoining(Optional.of(new JoinRule.Kept(
                new Standing(new Position(WORLD, 110.5, 64.0, -40.5), facing),
                kept(110.5, -40.5, Duration.ofMinutes(1)))), owner));
    }
}
