package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Which mob a companion turns on and how it fights it. Expectations from the rules as the Paper plugin had them before
 * they moved here: it notices within 10 blocks, strikes from 3 and once in 12 ticks, closes in to 1.5, has its shield
 * up but for the swing, and spares for a pet's sake what {@link Fight#nearestAttacker} says.
 */
class FightTest {
    private static final Position HERE = new Position("world", 0.5, 1.0, 0.5);

    private final List<String> said = new ArrayList<>();
    private int strikesThatHurt;
    private final Fight<Foe> fight = new Fight<>(said::add, () -> strikesThatHurt++);
    private final FakeFightingBody body = new FakeFightingBody(HERE);
    private final FakeSteeredBody legs = new FakeSteeredBody(HERE);
    private final Steering steering = new Steering(legs,
            new FakeGround().with("world", new BlockWorld().floor(-9, -9, 9, 9)), () -> true, WayTurns.unlimited());

    private FakeFoe mobAt(double blocks) {
        return body.sees(new FakeFoe("ZOMBIE", HERE, blocks));
    }

    private void engage(FakeFoe foe, boolean mayCloseIn) {
        legs.lives();
        fight.coolDown();
        fight.engage(body, steering, foe, mayCloseIn);
    }

    /** Catches a companion that attacks whatever stands near it. */
    @Test
    void aMobAfterNobodyItDefendsIsLeftAlone() {
        mobAt(2.0);
        assertEquals(Optional.empty(), fight.nearestAttacker(body));
    }

    @Test
    void oneAfterItselfItsOwnerOrAPetOfItsOwnerIsFought() {
        FakeFoe mob = mobAt(4.0);
        mob.afterTheCompanion = true;
        assertEquals(Optional.of(mob), fight.nearestAttacker(body), "after itself");
        mob.afterTheCompanion = false;
        mob.afterTheOwner = true;
        assertEquals(Optional.of(mob), fight.nearestAttacker(body), "after its owner");
        mob.afterTheOwner = false;
        mob.afterAPet = true;
        assertEquals(Optional.of(mob), fight.nearestAttacker(body), "after a pet");
    }

    @Test
    void theNearestComesFirstWhomeverItIsAfterAndADeadOneNever() {
        mobAt(6.0).afterTheCompanion();
        FakeFoe nearer = mobAt(4.0).afterAPet();
        FakeFoe dead = mobAt(1.0).afterTheCompanion();
        dead.dead = true;
        assertEquals(Optional.of(nearer), fight.nearestAttacker(body));
    }

    @Test
    void itNoticesWithinTenBlocks() {
        FakeFoe mob = mobAt(10.5).afterTheCompanion();
        assertEquals(Optional.empty(), fight.nearestAttacker(body));
        mob.at = HERE.offset(9.5, 0.0, 0.0);
        assertEquals(Optional.of(mob), fight.nearestAttacker(body));
    }

    /** "For a pet's sake alone it spares": the same mob after the companion is fought. */
    @ParameterizedTest
    @ValueSource(strings = {"tamed", "golem", "villager"})
    void whatIsSparedForAPetIsFoughtOnceItIsAfterTheCompanion(String why) {
        FakeFoe mob = mobAt(4.0).afterAPet();
        mob.tamed = why.equals("tamed");
        mob.golem = why.equals("golem");
        mob.villager = why.equals("villager");
        assertEquals(Optional.empty(), fight.nearestAttacker(body), "for a pet's sake");
        mob.afterTheCompanion = true;
        assertEquals(Optional.of(mob), fight.nearestAttacker(body), "for its own");
    }

    @Test
    void pastTheLeashOnlyOneInReachIsFought() {
        FakeFoe mob = mobAt(4.0).afterTheCompanion();
        assertEquals(Optional.empty(), fight.nearestAttackerInReach(body));
        mob.at = HERE.offset(2.5, 0.0, 0.0);
        assertEquals(Optional.of(mob), fight.nearestAttackerInReach(body));
    }

    @Test
    void outOfReachItClosesInWithItsShieldUp() {
        engage(mobAt(6.0), true);
        assertTrue(steering.isWalking());
        assertTrue(body.shieldUp);
        assertEquals(List.of(), said, "no strike");
    }

    /** On hold, or past the leash. */
    @Test
    void notToCloseInItStandsFacingItWithItsShieldUp() {
        engage(mobAt(6.0), false);
        assertFalse(steering.isWalking());
        assertEquals(-90.0F, body.faces, "a mob along +x");
        assertTrue(body.shieldUp);
        assertEquals(List.of(), said, "no strike");
    }

    @Test
    void inReachItStandsAndStrikesWithItsShieldDownForTheSwing() {
        FakeFoe mob = mobAt(2.0);
        engage(mob, true);
        assertFalse(steering.isWalking());
        assertEquals(List.of("lower", "swing"), body.did);
        assertEquals(13.0, mob.health);
        assertEquals(List.of("struck ZOMBIE for 7.0, it has 13.0 left"), said);
        engage(mob, true);
        assertTrue(body.shieldUp, "the tick after");
    }

    @Test
    void itStrikesOnceInTwelveTicksAndANewBodyDoesNotStrikeSooner() {
        FakeFoe mob = mobAt(2.0);
        mob.health = 100.0;
        List<Integer> strikes = new ArrayList<>();
        for (int tick = 1; tick <= 25; tick++) {
            double before = mob.health;
            engage(mob, true);
            if (mob.health < before) {
                strikes.add(tick);
            }
            fight.forgetOpponent();
        }
        assertEquals(List.of(1, 13, 25), strikes);
    }

    /** "As for a player: a strike costs hunger only when it hurt its target." */
    @Test
    void onlyAStrikeThatTookHealthCounts() {
        FakeFoe mob = mobAt(2.0);
        mob.unhurt = true;
        engage(mob, true);
        assertEquals(0, strikesThatHurt);
        mob.unhurt = false;
        for (int tick = 0; tick < 12; tick++) {
            engage(mob, true);
        }
        assertEquals(1, strikesThatHurt);
    }

    @Test
    void aChangeOfOpponentIsSaidOnce() {
        Foe mob = mobAt(4.0);
        fight.noteOpponent(Optional.of(mob));
        fight.noteOpponent(Optional.of(mob));
        assertSame(mob, fight.opponent().orElseThrow());
        fight.noteOpponent(Optional.empty());
        fight.noteOpponent(Optional.empty());
        assertEquals(List.of("opponent ZOMBIE at 4.0 blocks", "no opponent"), said);
    }

    @Test
    void aNewBodyHasNoOpponentAndSaysNothingOfIt() {
        fight.noteOpponent(Optional.of(mobAt(4.0)));
        fight.forgetOpponent();
        fight.noteOpponent(Optional.empty());
        assertEquals(List.of("opponent ZOMBIE at 4.0 blocks"), said);
    }
}
