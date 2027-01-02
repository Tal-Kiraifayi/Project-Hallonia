package dev.hallonia.spike.paper.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.AskedOnce.Answer;
import dev.hallonia.spike.paper.owner.ProtectedPlaces.BreakAnswer;
import dev.hallonia.spike.paper.owner.ProtectedPlaces.PlantAnswer;
import java.lang.reflect.Proxy;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

/**
 * What the server is asked of the owner, and what is answered without asking. The asking itself raises an event, which
 * needs a server (headless checks F1 and F2); the cases that answer before it are here. With no server, a call that
 * got as far as the event would throw: a yes or a no below is therefore one given before it.
 */
class AskedPlacesTest {
    /** A server whose spawn, and so its protection, is in none of the worlds here ({@code GameLimitsTest} has one). */
    private static final Server SPAWN_IS_IN_ANOTHER_WORLD = (Server) Proxy.newProxyInstance(
            Server.class.getClassLoader(), new Class<?>[] {Server.class}, (proxy, method, args) -> {
                if (method.getName().equals("getRespawnWorld")) {
                    return world();
                }
                throw new UnsupportedOperationException(method.getName());
            });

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

    /** The answer is no and no event is raised: here an event would throw for want of a server. */
    @Test
    void anOwnerWhoCannotBeAskedMayNeitherBreakNorPlant() {
        Block spot = block(here, Material.AIR);
        for (Player away : new Player[] {player(false, here), player(true, elsewhere)}) {
            AskedPlaces places = new AskedPlaces(away);
            assertFalse(places.canBeAskedAbout(spot));
            assertEquals(BreakAnswer.NO, places.mayBreak(block(here, Material.OAK_LOG)));
            assertEquals(PlantAnswer.NO, places.mayPlant(spot, data(Material.OAK_SAPLING), null));
        }
    }

    /**
     * HAL-DEF-38: an errand waits for a dead owner who is here, and for nobody else. One who is offline or in another
     * world is away, dead or not, and the rule for an owner who is away holds.
     */
    @Test
    void aQuestionWaitsOnlyForADeadOwnerWhoIsHere() {
        Block log = block(here, Material.OAK_LOG);
        assertTrue(new AskedPlaces(player(true, here, true)).mustWaitToAskAbout(log), "dead and here");
        assertFalse(new AskedPlaces(player(true, here, false)).mustWaitToAskAbout(log), "alive and here");
        assertFalse(new AskedPlaces(player(true, elsewhere, true)).mustWaitToAskAbout(log), "dead in another world");
        assertFalse(new AskedPlaces(player(false, here, true)).mustWaitToAskAbout(log), "dead and offline");
    }

    /** Control: a break by an owner who can be asked does reach the event. */
    @Test
    void aBreakOfAnOwnerWhoCanBeAskedIsAskedOfTheServer() {
        AskedPlaces places = new AskedPlaces(player(true, here));
        assertTrue(places.canBeAskedAbout(block(here, Material.OAK_LOG)));
        assertThrows(RuntimeException.class, () -> places.mayBreak(block(here, Material.OAK_LOG)));
    }

    /**
     * "Nothing may be lost or doubled on any path": the plant set for the question is gone again also when the asking
     * throws, as it does here for want of a server.
     */
    @Test
    void thePlantIsTakenBackAlsoWhenTheAskingThrows() {
        BlockData ground = data(Material.AIR);
        BlockData sapling = data(Material.OAK_SAPLING);
        Spot spot = new Spot(here, ground);
        assertThrows(RuntimeException.class,
                () -> new AskedPlaces(player(true, here)).mayPlant(spot.asBlock(), sapling, null));
        assertSame(sapling, spot.firstSet, "the plant stood there for the question");
        assertSame(ground, spot.standing, "and is gone after it");
    }

    /** The plant stood untouched while the plugins were asked: it is taken back, and its seed with it. */
    @Test
    void anUntouchedPlantIsTakenBackAndItsSeedIsNotSpent() {
        BlockData ground = data(Material.AIR);
        for (boolean allowed : new boolean[] {true, false}) {
            Spot spot = new Spot(here, ground);
            assertEquals(new PlantAnswer(allowed, false),
                    AskedPlaces.onTrial(spot.asBlock(), data(Material.OAK_SAPLING), () -> allowed));
            assertSame(ground, spot.standing);
        }
    }

    /**
     * "One plant in the world costs one item from the pack, and no item appears from nothing": a listener broke the
     * plant, which dropped it, or grew it into a tree. Whatever it answers then, the seed went with the plant, and
     * what the listener left there stays.
     */
    @Test
    void aPlantAListenerBrokeOrGrewHasSpentItsSeed() {
        for (Material left : new Material[] {Material.AIR, Material.OAK_LOG}) {
            for (boolean allowed : new boolean[] {true, false}) {
                Spot spot = new Spot(here, data(Material.AIR));
                BlockData listeners = data(left);
                assertEquals(new PlantAnswer(allowed, true),
                        AskedPlaces.onTrial(spot.asBlock(), data(Material.OAK_SAPLING), () -> {
                            spot.standing = listeners;
                            return allowed;
                        }));
                assertSame(listeners, spot.standing);
            }
        }
    }

    /** A listener that moves the owner to another world, or off the server, makes a later yes one about elsewhere. */
    @Test
    void aYesIsWorthNothingOnceTheOwnerHasGone() {
        World[] ownersWorld = {here};
        AskedPlaces places = new AskedPlaces(playerIn(ownersWorld));
        Block furnace = block(here, Material.FURNACE);
        assertEquals(BreakAnswer.YES, places.whileHere(furnace, BreakAnswer.NO, () -> BreakAnswer.YES), "control");
        assertEquals(BreakAnswer.NO, places.whileHere(furnace, BreakAnswer.NO, () -> {
            ownersWorld[0] = elsewhere;
            return BreakAnswer.YES;
        }));
    }

    /** Pickup, "the owner can't be asked: no": no yes for an item then, and no event is raised. */
    @Test
    void anOwnerWhoCannotBeAskedMayTakeNothing() {
        Item lying = item(here);
        assertEquals(Answer.NO_ANSWER, new AskedPlaces(player(false, here)).mayTake(lying));
        assertEquals(Answer.NO_ANSWER, new AskedPlaces(player(true, elsewhere)).mayTake(lying));
    }

    /** Control: an item of an owner who can be asked does reach the event, which needs a server. */
    @Test
    void anItemOfAnOwnerWhoCanBeAskedIsAskedOfTheServer() {
        AskedPlaces places = new AskedPlaces(player(true, here));
        assertThrows(RuntimeException.class, () -> places.mayTake(item(here)));
    }

    /** A listener that moves the owner away inside the question makes a later yes one about elsewhere. */
    @Test
    void aYesToATakeIsWorthNothingOnceTheOwnerHasGone() {
        World[] ownersWorld = {here};
        AskedPlaces places = new AskedPlaces(playerIn(ownersWorld));
        assertEquals(Answer.YES, places.taken(here, () -> true), "control");
        assertEquals(Answer.NO, places.taken(here, () -> false), "a real no");
        assertEquals(Answer.NO_ANSWER, places.taken(here, () -> {
            ownersWorld[0] = elsewhere;
            return false;
        }), "gone inside the question: no answer, not a refusal");
    }

    /**
     * The owner's answer of 2026-12-31, "the same limits as players": a spectator may do nothing, and as the game asks
     * no plugin then, no event is raised, which here would throw for want of a server. A real no, not a "cannot be
     * asked".
     */
    @Test
    void anOwnerWhoOnlyLooksOnMayDoNothingAndNoEventIsRaised() {
        AskedPlaces places = new AskedPlaces(player(true, here, GameMode.SPECTATOR));
        Block table = block(here, Material.CRAFTING_TABLE);
        assertTrue(places.canBeAskedAbout(table));
        assertFalse(places.mayUse(table));
        assertFalse(places.mayGoOnUsing(table), "a yes from before ends");
        assertEquals(BreakAnswer.NO, places.mayBreak(block(here, Material.OAK_LOG)));
        assertEquals(PlantAnswer.NO, places.mayPlant(block(here, Material.AIR), data(Material.OAK_SAPLING), null));
        assertEquals(Answer.NO, places.mayTake(item(here)));
    }

    /** In adventure mode a player uses blocks as ever, so a table's yes needs no event and a yes held goes on. */
    @Test
    void anOwnerInAdventureModeMayUse() {
        AskedPlaces places = new AskedPlaces(player(true, here, GameMode.ADVENTURE));
        Block table = block(here, Material.CRAFTING_TABLE);
        assertTrue(places.mayUse(table));
        assertTrue(places.mayGoOnUsing(table));
    }

    /** A yes held over a stay is not taken back by the owner going away: that rule is as it was. */
    @Test
    void aHeldYesIsNotEndedByAnOwnerWhoCannotBeAsked() {
        assertTrue(new AskedPlaces(player(true, elsewhere, GameMode.SPECTATOR))
                .mayGoOnUsing(block(here, Material.FURNACE)));
    }

    /** A block whose data can be set, as far as a planting asks. */
    private static final class Spot {
        private final World in;
        private BlockData standing;
        private BlockData firstSet;

        Spot(World in, BlockData standing) {
            this.in = in;
            this.standing = standing;
        }

        Block asBlock() {
            return (Block) Proxy.newProxyInstance(Block.class.getClassLoader(), new Class<?>[] {Block.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "getWorld" -> in;
                        case "getType" -> standing.getMaterial();
                        case "getBlockData" -> standing;
                        case "getState" -> null;
                        case "getRelative" -> proxy;
                        case "setBlockData" -> {
                            standing = (BlockData) args[0];
                            firstSet = firstSet == null ? standing : firstSet;
                            yield null;
                        }
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }
    }

    private static BlockData data(Material type) {
        return (BlockData) Proxy.newProxyInstance(BlockData.class.getClassLoader(), new Class<?>[] {BlockData.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getMaterial" -> type;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> type.name();
                    default -> throw new UnsupportedOperationException(method.getName());
                });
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
        return player(online, in, GameMode.SURVIVAL);
    }

    private static Player player(boolean online, World in, boolean dead) {
        return player(online, in, GameMode.SURVIVAL, dead);
    }

    private static Player player(boolean online, World in, GameMode mode) {
        return player(online, in, mode, false);
    }

    private static Player player(boolean online, World in, GameMode mode, boolean dead) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "isOnline" -> online;
                    case "getWorld" -> in;
                    case "getGameMode" -> mode;
                    case "isDead" -> dead;
                    case "getServer" -> SPAWN_IS_IN_ANOTHER_WORLD;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    /** A player online whose world changes with the array's one element. */
    private static Player playerIn(World[] in) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "isOnline" -> true;
                    case "getWorld" -> in[0];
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

    private static Item item(World in) {
        return (Item) Proxy.newProxyInstance(Item.class.getClassLoader(), new Class<?>[] {Item.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getWorld" -> in;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
