package dev.hallonia.spike.paper.body;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.HeldBodies;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Mannequin;
import org.junit.jupiter.api.Test;

/**
 * What {@link CompanionBody#spawn} leaves behind for a body that is dead as the world gives it back (HAL-DEF-34). The
 * world is a stand-in that gives back the mannequin it is told to and does not run the set-up of a fresh one, so its id
 * is held here beforehand.
 */
class CompanionBodyTest {
    private final UUID id = UUID.randomUUID();
    private final HeldBodies held = new HeldBodies();
    /** The removals asked of the mannequin. */
    private final List<String> removals = new ArrayList<>();
    /** Kept here, as a {@link Location} holds its world only weakly. */
    private World world;

    @Test
    void aBodyDeadAsItIsGivenBackIsTakenOutAndNotHeld() {
        assertTrue(CompanionBody.wasRefused(spawned(true)));
        assertEquals(List.of("remove"), removals);
        assertFalse(held.holds(id));
    }

    @Test
    void aBodyThatLivesStaysAndIsHeld() {
        assertFalse(CompanionBody.wasRefused(spawned(false)));
        assertEquals(List.of(), removals);
        assertTrue(held.holds(id));
    }

    private Mannequin spawned(boolean dead) {
        held.add(id);
        Mannequin mannequin = standIn(Mannequin.class, (self, method, arguments) -> switch (method.getName()) {
            case "isDead" -> dead;
            case "getUniqueId" -> id;
            case "remove" -> {
                removals.add("remove");
                yield null;
            }
            default -> throw new UnsupportedOperationException(method.toString());
        });
        world = standIn(World.class, (self, method, arguments) -> {
            if (method.getName().equals("spawn")) {
                return mannequin;
            }
            throw new UnsupportedOperationException(method.toString());
        });
        return CompanionBody.spawn(held, "Ranger", new Location(world, 0.5, 64.0, 0.5), null);
    }

    private static <T> T standIn(Class<T> type, InvocationHandler answers) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, answers));
    }
}
