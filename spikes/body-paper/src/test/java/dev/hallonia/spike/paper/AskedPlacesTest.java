package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

/**
 * What the server is asked of the owner, and what is answered without asking. The asking itself raises an event, which
 * needs a server (headless checks F1 and F2); the cases that answer before it are here. With no server, a call that
 * got as far as the event would throw: a yes or a no below is therefore one given before it.
 */
class AskedPlacesTest {
    private final World here = world();
    private final World elsewhere = world();

    /** AskedPlaces.java, "offline ... then the answer is no, and no event is raised". Catches an owner taken for present. */
    @Test
    void anOwnerWhoIsOfflineMayUseNothing() {
        assertFalse(new AskedPlaces(player(false, here)).mayUse(block(here, Material.FURNACE)));
    }

    /** The same, "in another world than the block". Catches a Towny rule skipped by asking from elsewhere. */
    @Test
    void anOwnerInAnotherWorldMayUseNothing() {
        assertFalse(new AskedPlaces(player(true, elsewhere)).mayUse(block(here, Material.FURNACE)));
    }

    /** The same, "A crafting table is never asked": yes, and no event, which here would throw for want of a server. */
    @Test
    void aCraftingTableIsNeverAsked() {
        assertTrue(new AskedPlaces(player(true, here)).mayUse(block(here, Material.CRAFTING_TABLE)));
    }

    /** The offline and world rules come before the crafting table: an owner who cannot be asked gets no yes. */
    @Test
    void anOwnerWhoCannotBeAskedMayNotUseACraftingTableEither() {
        assertFalse(new AskedPlaces(player(false, here)).mayUse(block(here, Material.CRAFTING_TABLE)));
        assertFalse(new AskedPlaces(player(true, elsewhere)).mayUse(block(here, Material.CRAFTING_TABLE)));
    }

    /** Control: a furnace of an owner who can be asked does reach the event, which needs a server. */
    @Test
    void aFurnaceOfAnOwnerWhoCanBeAskedIsAskedOfTheServer() {
        AskedPlaces places = new AskedPlaces(player(true, here));
        Block furnace = block(here, Material.FURNACE);
        assertThrows(RuntimeException.class, () -> places.mayUse(furnace));
    }

    private static World world() {
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[] {World.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> null;
                });
    }

    private static Player player(boolean online, World in) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "isOnline" -> online;
                    case "getWorld" -> in;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static Block block(World in, Material type) {
        return (Block) Proxy.newProxyInstance(Block.class.getClassLoader(), new Class<?>[] {Block.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getWorld" -> in;
                    case "getType" -> type;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
