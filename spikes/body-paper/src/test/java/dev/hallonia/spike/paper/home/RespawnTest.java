package dev.hallonia.spike.paper.home;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.HungerRules;
import dev.hallonia.spike.core.Respawn;
import dev.hallonia.spike.core.Resurrection;
import dev.hallonia.spike.core.SessionLog;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.owner.RespawnPoint;
import dev.hallonia.spike.paper.world.WorldGround;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.junit.jupiter.api.Test;

/**
 * The lines the owner is told when their companion is killed and comes back. A home needs no world here: only its name is
 * read.
 */
class RespawnTest {
    /** Vanilla {@code SharedConstants.TICKS_PER_SECOND}, written out. */
    private static final int GAME_TICKS_PER_SECOND = 20;
    private static final Pattern SECONDS = Pattern.compile(" in (\\d+) seconds?,");

    @Test
    void theKilledLineReadsInFull() {
        assertEquals("Ranger was killed. They come back at your bed in 5 seconds, once no monster is within 10 blocks there.",
                Respawn.killedLine("Ranger", "your bed"));
    }

    /** The line names the companion by the name it is given, whatever it is. */
    @Test
    void theKilledLineCarriesTheNameGiven() {
        assertEquals("Wren was killed. They come back at your bed in 5 seconds, once no monster is within 10 blocks there.",
                Respawn.killedLine("Wren", "your bed"));
    }

    /**
     * The expected number is taken from the countdown on purpose, unlike every other expected value in these tests: the
     * link between the countdown and the words is what this test checks, so that a change to the countdown cannot leave
     * the line saying the old time. Rounded up, as the death lines' clock rounds.
     */
    @Test
    void theKilledLineSaysTheCountdownInSeconds() {
        Matcher number = SECONDS.matcher(Respawn.killedLine("Ranger", "your bed"));
        assertTrue(number.find(), "the killed line names no seconds");
        int expected = (Resurrection.COUNTDOWN_TICKS + GAME_TICKS_PER_SECOND - 1) / GAME_TICKS_PER_SECOND;
        assertEquals(expected, Integer.parseInt(number.group(1)));
    }

    /**
     * The death and return parts as a companion's {@link Respawn} tells them, with the name it was made with, whatever it
     * is: killed; {@code come} on the first tick dead; the countdown run out with no ground at the bed, the hold told once;
     * {@code come} while held; and the return once there is ground. The owner's bed is a place with no world, so no
     * monster is asked about there; whether there is ground is the test's own answer.
     */
    @Test
    void theDeathAndReturnPartsCarryTheNameGiven() {
        List<String> told = new ArrayList<>();
        boolean[] ground = {false};
        Respawn respawn = respawn("Wren", ownerWithABed(told), new Hunger(), logged -> {
        }, () -> {
        }, () -> ground[0]);
        respawn.tick();
        assertEquals("Wren is dead. Resurrection at your bed in 00:05", respawn.comeLine());
        for (int tick = 0; tick < Resurrection.COUNTDOWN_TICKS; tick++) {
            respawn.tick();
        }
        assertEquals("Wren is dead. Wren cannot manifest here", respawn.comeLine());
        ground[0] = true;
        for (int tick = 0; tick < Resurrection.TRY_EVERY_TICKS && respawn.isUnderway(); tick++) {
            respawn.tick();
        }
        assertEquals(List.of("Wren was killed. They come back at your bed in 5 seconds, once no monster is within 10 blocks"
                + " there.", "Wren cannot manifest here", "Wren is resurrected now at your bed."), told);
    }

    /**
     * Respawn's constructor, "runs once, on the first tick dead, before the death is reported". Catches a letGo that
     * runs after the death is logged, on a later tick, again on later ticks, or never.
     */
    @Test
    void letGoRunsOnceOnTheFirstTickDeadBeforeTheDeathIsReported() {
        int[] letGoCalls = {0};
        List<Integer> letGoCallsWhenLogged = new ArrayList<>();
        boolean[] ground = {false};
        Respawn respawn = respawn("Wren", ownerWithABed(new ArrayList<>()), new Hunger(),
                logged -> letGoCallsWhenLogged.add(letGoCalls[0]), () -> letGoCalls[0]++, () -> ground[0]);
        respawn.tick();
        assertEquals(List.of(1), letGoCallsWhenLogged, "letGo calls so far, at each line logged on the first tick");
        for (int tick = 0; tick < Resurrection.COUNTDOWN_TICKS; tick++) {
            respawn.tick();
        }
        ground[0] = true;
        for (int tick = 0; tick < Resurrection.TRY_EVERY_TICKS && respawn.isUnderway(); tick++) {
            respawn.tick();
        }
        assertEquals(1, letGoCalls[0]);
    }

    /**
     * WorldReturn.fedReturn, "full food level, 5 saturation". Catches a return that leaves a hungry companion hungry.
     * The hunger starts at 5 food and no saturation, so the test cannot pass on the starting values.
     */
    @Test
    void aCompanionThatReturnsComesBackWithFullFoodAndFiveSaturation() {
        Hunger hunger = new Hunger();
        hunger.set(5, 0.0F);
        comeBack(ownerWithABed(new ArrayList<>()), hunger, () -> {
        });
        assertEquals(HungerRules.MAX_FOOD, hunger.foodLevel());
        assertEquals(5.0F, hunger.saturation());
    }

    /**
     * Respawn.tick, "Its owner being dead does not hold it back". Catches a return that waits for a dead owner: the
     * owner is told the same three lines as with a living one, and the hunger is restored.
     */
    @Test
    void aDeadOwnerDoesNotHoldTheReturnBack() {
        List<String> told = new ArrayList<>();
        Hunger hunger = new Hunger();
        hunger.set(5, 0.0F);
        comeBack(deadOwner(ownerWithABed(told)), hunger, () -> {
        });
        assertEquals(List.of("Wren was killed. They come back at your bed in 5 seconds, once no monster is within 10"
                + " blocks there.", "Wren cannot manifest here", "Wren is resurrected now at your bed."), told);
        assertEquals(HungerRules.MAX_FOOD, hunger.foodLevel());
    }

    /**
     * Issue 432, making the body throws: it is still dead, so the return is tried again at the next try, with one
     * line for the death and one letGo, and no second wait.
     */
    @Test
    void aReturnThatThrewWhileMakingTheBodyIsTriedAgainWithNoNewLine() {
        List<String> told = new ArrayList<>();
        int[] letGoCalls = {0};
        boolean[] throwNow = {true};
        Respawn respawn = respawn("Wren", ownerWithABed(told), new Hunger(), logged -> {
        }, () -> letGoCalls[0]++, () -> {
            if (throwNow[0]) {
                throw new IllegalStateException("making the new body");
            }
            return true;
        });
        for (int tick = 0; tick < Resurrection.COUNTDOWN_TICKS; tick++) {
            respawn.tick();
        }
        assertThrows(IllegalStateException.class, respawn::tick);
        assertTrue(respawn.isUnderway(), "still dead: the return goes on");
        throwNow[0] = false;
        for (int tick = 0; tick < Resurrection.TRY_EVERY_TICKS - 1; tick++) {
            respawn.tick();
        }
        assertTrue(respawn.isUnderway());
        respawn.tick();
        assertEquals(1, letGoCalls[0]);
        assertEquals(2, told.size(), "killed once, then resurrected: " + told);
        assertEquals("Wren is resurrected now at your bed.", told.get(1));
    }

    /** The plugin's return for this owner ({@link WorldReturn}); where the next body goes is left out here. */
    private static Respawn respawn(String name, Owner owner, Hunger hunger, SessionLog say, Runnable letGo,
            BooleanSupplier newBody) {
        return WorldReturn.fedReturn(name, owner, new WorldGround(), hunger, say, whereTo -> letGo.run(), newBody,
                () -> {
                });
    }

    /** Ticks a companion called Wren through its death, a countdown held for lack of ground, and its return. */
    private static void comeBack(Owner owner, Hunger hunger, Runnable letGo) {
        boolean[] ground = {false};
        Respawn respawn = respawn("Wren", owner, hunger, logged -> {
        }, letGo, () -> ground[0]);
        respawn.tick();
        for (int tick = 0; tick < Resurrection.COUNTDOWN_TICKS; tick++) {
            respawn.tick();
        }
        ground[0] = true;
        for (int tick = 0; tick < Resurrection.TRY_EVERY_TICKS && respawn.isUnderway(); tick++) {
            respawn.tick();
        }
    }

    /** The same owner, but dead. */
    private static Owner deadOwner(Owner living) {
        return new Owner() {
            @Override
            public Location location() {
                return living.location();
            }

            @Override
            public boolean isSleeping() {
                return living.isSleeping();
            }

            @Override
            public boolean isSneaking() {
                return living.isSneaking();
            }

            @Override
            public boolean isDead() {
                return true;
            }

            @Override
            public Optional<RespawnPoint> respawnPoint() {
                return living.respawnPoint();
            }

            @Override
            public boolean hasId(UUID entityId) {
                return living.hasId(entityId);
            }

            @Override
            public boolean isTargetOf(Mob mob) {
                return living.isTargetOf(mob);
            }

            @Override
            public dev.hallonia.spike.paper.owner.ProtectedPlaces protectedPlaces() {
                return dev.hallonia.spike.paper.ScriptedPlaces.OPEN;
            }

            @Override
            public void tell(String message) {
                living.tell(message);
            }
        };
    }

    /** An owner who slept in a bed, at a place with no world, and whose lines are kept. */
    private static Owner ownerWithABed(List<String> told) {
        Location bed = new Location(null, 0.5, 100.0, 0.5);
        return new Owner() {
            @Override
            public Location location() {
                return bed.clone();
            }

            @Override
            public boolean isSleeping() {
                return false;
            }

            @Override
            public boolean isSneaking() {
                return false;
            }

            @Override
            public boolean isDead() {
                return false;
            }

            @Override
            public Optional<RespawnPoint> respawnPoint() {
                return Optional.of(new RespawnPoint(bed, RespawnPoint.BED));
            }

            @Override
            public boolean hasId(UUID entityId) {
                return false;
            }

            @Override
            public boolean isTargetOf(Mob mob) {
                return false;
            }

            @Override
            public dev.hallonia.spike.paper.owner.ProtectedPlaces protectedPlaces() {
                return dev.hallonia.spike.paper.ScriptedPlaces.OPEN;
            }

            @Override
            public void tell(String message) {
                told.add(message);
            }
        };
    }

    /**
     * Known issue #413: a companion that cannot come back yet asked for its home, which can load the chunk of a far
     * bed, on every tick. Over 1000 ticks of waiting for ground there are 50 tries, each reading the respawn point once
     * for the home of that try (this test's newBody is a stub, which leaves out the arrival, which reads the same
     * answer); the line told when the hold begins reads that answer too, and one read is for the line told when it is
     * killed. A {@code /companion come} during the hold names no place and reads nothing; during the countdown it
     * names one and reads once.
     */
    @Test
    void aReturnHeldForGroundAsksForItsHomeOnceInTheWait() {
        int[] asked = {0};
        Owner counting = countingRespawnPoint(ownerWithABed(new ArrayList<>()), asked);
        Respawn respawn = respawn("Wren", counting, new Hunger(), logged -> {
        }, () -> {
        }, () -> false);
        respawn.tick();
        int ticks = 1000;
        for (int tick = 0; tick < Resurrection.COUNTDOWN_TICKS - 1 + ticks; tick++) {
            respawn.tick();
        }
        int readForTheKilledLine = 1;
        int readInTheWait = ticks / Resurrection.TRY_EVERY_TICKS;
        assertEquals(readForTheKilledLine + readInTheWait, asked[0]);
        int before = asked[0];
        respawn.comeLine();
        respawn.comeLine();
        assertEquals(before, asked[0], "a hold's lines name no place: nothing is looked up");
    }

    @Test
    void aComeInTheCountdownNamesTheHomeAndReadsItOnce() {
        int[] asked = {0};
        Respawn respawn = respawn("Wren", countingRespawnPoint(ownerWithABed(new ArrayList<>()), asked), new Hunger(),
                logged -> {
                }, () -> {
                }, () -> false);
        respawn.tick();
        int before = asked[0];
        assertEquals("Wren is dead. Resurrection at your bed in 00:05", respawn.comeLine());
        assertEquals(before + 1, asked[0]);
    }

    /** The same owner, counting each time its respawn point is read. */
    private static Owner countingRespawnPoint(Owner living, int[] reads) {
        return new Owner() {
            @Override
            public Location location() {
                return living.location();
            }

            @Override
            public boolean isSleeping() {
                return living.isSleeping();
            }

            @Override
            public boolean isSneaking() {
                return living.isSneaking();
            }

            @Override
            public boolean isDead() {
                return living.isDead();
            }

            @Override
            public Optional<RespawnPoint> respawnPoint() {
                reads[0]++;
                return living.respawnPoint();
            }

            @Override
            public boolean hasId(UUID entityId) {
                return living.hasId(entityId);
            }

            @Override
            public boolean isTargetOf(Mob mob) {
                return living.isTargetOf(mob);
            }

            @Override
            public dev.hallonia.spike.paper.owner.ProtectedPlaces protectedPlaces() {
                return dev.hallonia.spike.paper.ScriptedPlaces.OPEN;
            }

            @Override
            public void tell(String message) {
                living.tell(message);
            }
        };
    }
}
