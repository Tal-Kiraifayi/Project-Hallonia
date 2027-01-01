package dev.hallonia.spike.paper.owner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.junit.jupiter.api.Test;

/** An owner that passes each ask on to whichever owner answers at that moment. */
class PassingOwnerTest {
    /**
     * PassingOwner.java:8, "An owner that passes every ask on to another one, asked for each time". Catches an owner
     * that is read once and kept: after the switch a call would still go to the first owner.
     */
    @Test
    void eachCallGoesToTheOwnerThatAnswersAtThatMoment() {
        Stand a = new Stand(new ArrayList<>(), new Location(null, 1, 100, 1), true, true);
        Stand b = new Stand(new ArrayList<>(), new Location(null, 50, 70, 50), false, false);
        Switching passing = new Switching(a);

        passing.tell("to A");
        assertEquals(1.0, passing.location().getX(), 0.0);
        assertTrue(passing.isSleeping());

        passing.current = b;
        passing.tell("to B");
        assertEquals(50.0, passing.location().getX(), 0.0);
        assertFalse(passing.isSleeping());

        assertEquals(List.of("to A"), a.told());
        assertEquals(List.of("to B"), b.told());
    }

    /**
     * Owner.java, "protectedPlaces ... No default", and PassingOwner.protectedPlaces. Catches a passing owner that
     * answers for itself, or keeps the first owner's answer after the switch: a refusal of the owner now seated is the
     * refusal of the companion's job.
     */
    @Test
    void whatTheOwnerMayDoIsAskedOfTheOwnerThatAnswersAtThatMoment() {
        Stand allowing = new Stand(new ArrayList<>(), new Location(null, 1, 100, 1), false, true);
        Stand refusing = new Stand(new ArrayList<>(), new Location(null, 1, 100, 1), false, false);
        Switching passing = new Switching(allowing);

        assertTrue(passing.protectedPlaces().mayUse(null));

        passing.current = refusing;
        assertFalse(passing.protectedPlaces().mayUse(null));
    }

    /** An owner whose answer can be changed between calls. */
    private static final class Switching extends PassingOwner {
        private Owner current;

        Switching(Owner current) {
            this.current = current;
        }

        @Override
        public Owner owner() {
            return current;
        }
    }

    /** An owner with no world, at one place, asleep or not, whose chat lines are kept. */
    private record Stand(List<String> told, Location place, boolean asleep, boolean allows) implements Owner {
        @Override
        public Location location() {
            return place;
        }

        @Override
        public boolean isSleeping() {
            return asleep;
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
            return Optional.empty();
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
        public ProtectedPlaces protectedPlaces() {
            return new dev.hallonia.spike.paper.ScriptedPlaces(allows);
        }

        @Override
        public void tell(String message) {
            told.add(message);
        }
    }
}
