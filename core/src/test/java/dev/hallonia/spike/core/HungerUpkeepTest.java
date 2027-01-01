package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

/** Numbers as a player's (HungerRules, HungerExertion); the lines as Paper's companion says them. */
class HungerUpkeepTest {
    private static final float EXACT = 0.0001F;

    private final Hunger hunger = new Hunger();
    private final List<String> said = new ArrayList<>();
    private final List<String> told = new ArrayList<>();
    private final HungerUpkeep upkeep = new HungerUpkeep("Wren", hunger, said::add, told::add);
    private final FakeHungryBody body = new FakeHungryBody();
    /** It stands still: neither sprinting nor jumping. */
    private final Steering steering = new Steering(new FakeBody("Wren",
            new Standing(body.at, new Facing(0.0F, 0.0F)), new ArrayList<>()),
            new FakeGround().with("world", new BlockWorld().floor(-5, -5, 5, 5)), () -> true, WayTurns.unlimited());

    private void tickMoved(double dx, double dy) {
        body.at = body.at.offset(dx, dy, 0.0);
        upkeep.tick(body, steering);
    }

    @Test
    void walkingIsFreeAndWaterCostsByTheWay() {
        tickMoved(0.0, 0.0);
        tickMoved(3.0, 0.0);
        assertEquals(0.0F, hunger.exhaustion(), EXACT, "on the ground, not sprinting");
        body.inWater = true;
        tickMoved(3.0, 4.0);
        assertEquals(0.03F, hunger.exhaustion(), EXACT, "its head out: 3 blocks along the ground");
        body.underWater = true;
        tickMoved(3.0, 4.0);
        assertEquals(0.08F, hunger.exhaustion(), EXACT, "under water: all 5 blocks");
    }

    @Test
    void beingPutSomewhereCostsNothing() {
        body.inWater = true;
        tickMoved(0.0, 0.0);
        upkeep.forgetMovement();
        tickMoved(50.0, 0.0);
        assertEquals(0.0F, hunger.exhaustion(), EXACT);
        body.at = new Position("elsewhere", 0.0, 1.0, 0.0);
        upkeep.tick(body, steering);
        assertEquals(0.0F, hunger.exhaustion(), EXACT, "another world");
    }

    @Test
    void theHungerEffectCostsByItsLevel() {
        body.hungerEffect = OptionalInt.of(1);
        upkeep.tick(body, steering);
        assertEquals(0.01F, hunger.exhaustion(), EXACT);
    }

    @Test
    void wellFedItHeals() {
        body.health = 10.0;
        for (int tick = 0; tick < HungerRules.SATURATED_HEALTH_TICKS; tick++) {
            upkeep.tick(body, steering);
        }
        assertEquals(10.0 + 5.0 / 6.0, body.health, EXACT);
        assertEquals("hunger: healing fast from saturation", said.getFirst());
    }

    @Test
    void starvingOnNormalStopsAtOne() {
        hunger.set(0, 0.0F);
        body.health = 2.0;
        for (int tick = 0; tick < 3 * HungerRules.HEALTH_TICKS; tick++) {
            upkeep.tick(body, steering);
        }
        assertEquals(1.0, body.health, EXACT);
    }

    @Test
    void itsOwnerIsToldOnceThatItIsTooHungryToSprint() {
        upkeep.tick(body, steering);
        hunger.set(6, 0.0F);
        upkeep.tick(body, steering);
        hunger.set(5, 0.0F);
        upkeep.tick(body, steering);
        assertEquals(List.of("Wren is too hungry to sprint. They eat food from their pack by themselves."), told);
    }

    @Test
    void whatWasRestoredIsNoNews() {
        hunger.restore(4, 1.0);
        upkeep.restored();
        upkeep.tick(body, steering);
        assertEquals(List.of(), told);
        assertEquals(List.of(), said);
    }

    @Test
    void backFromADeathItIsFed() {
        hunger.set(3, 0.0F);
        HungerUpkeep.cameBack(hunger, said::add);
        assertEquals(List.of("returned fed: food 20 of 20, saturation 5.0"), said);
    }

    @Test
    void theWatchChargesAHitAndNotAHeal() {
        HealthWatch watch = new HealthWatch(said::add);
        int[] hits = {0};
        watch.watch(20.0);
        watch.noteDamageTaken(18.0, () -> hits[0]++);
        watch.noteHealing(19.0);
        watch.noteDamageTaken(18.5, () -> hits[0]++);
        watch.noteDamageTaken(18.5, () -> hits[0]++);
        assertEquals(2, hits[0]);
        assertEquals(List.of("took 2.0 damage, 18.0 left", "took 0.5 damage, 18.5 left"), said);
    }
}
