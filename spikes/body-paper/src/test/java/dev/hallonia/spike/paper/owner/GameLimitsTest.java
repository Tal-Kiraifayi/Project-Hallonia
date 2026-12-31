package dev.hallonia.spike.paper.owner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.Set;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

/**
 * Which facts of the server the spawn's protection is judged by. Expected values: the game's rule as
 * {@link GameLimits} states it; the square itself is {@code SpawnProtectionTest}'s, in the core. What an item allows in
 * adventure mode needs a server's registries: headless checks.
 */
class GameLimitsTest {
    private static final int RADIUS = 16;
    private static final int SPAWN_X = 200;
    private static final int SPAWN_Z = -300;
    private static final int BORDER_X = 5000;

    private boolean spawnInsideTheBorder = true;
    private boolean operator;
    private Set<OfflinePlayer> operators = Set.of(answering(OfflinePlayer.class, Map.of()));
    private GameMode mode = GameMode.SURVIVAL;
    private final World respawnWorld = respawnWorld();

    /** Nothing of the kind is done there: neither used, nor broken, nor planted. */
    @Test
    void refusesAllThreeInTheSpawnsSquareAndNoneOutsideIt() {
        Block edge = block(respawnWorld, SPAWN_X + RADIUS);
        Block outside = block(respawnWorld, SPAWN_X + RADIUS + 1);
        assertFalse(limits().allowsUse(edge));
        assertFalse(limits().allowsBreak(edge));
        assertFalse(limits().allowsPlanting(edge, null));
        assertTrue(limits().allowsUse(outside));
        assertTrue(limits().allowsBreak(outside));
        assertTrue(limits().allowsPlanting(outside, null));
    }

    @Test
    void refusesNoOperatorAndNobodyOnAServerWithout() {
        Block spawn = block(respawnWorld, SPAWN_X);
        operator = true;
        assertTrue(limits().allowsUse(spawn), "an operator");
        operator = false;
        operators = Set.of();
        assertTrue(limits().allowsUse(spawn), "a server without operators");
    }

    /** The same coordinates in a world nobody respawns in. */
    @Test
    void protectsTheRespawnWorldOnly() {
        assertTrue(limits().allowsUse(block(answering(World.class, Map.of()), SPAWN_X)));
    }

    /** With the spawn outside the world's border the game takes the border's middle for it. */
    @Test
    void protectsTheMiddleOfTheBorderWhileTheSpawnLiesOutsideIt() {
        spawnInsideTheBorder = false;
        assertTrue(limits().allowsUse(block(respawnWorld, SPAWN_X)), "the spawn as it was set");
        assertFalse(limits().allowsUse(block(respawnWorld, BORDER_X)), "the border's middle");
    }

    @Test
    void asksTheModeOfTheMoment() {
        Block outside = block(respawnWorld, SPAWN_X + RADIUS + 1);
        GameLimits limits = limits();
        for (GameMode now : GameMode.values()) {
            mode = now;
            assertEquals(now != GameMode.SPECTATOR, limits.allowsUse(outside), now.name());
            assertEquals(now == GameMode.SPECTATOR, limits.looksOn(), now.name());
        }
    }

    private GameLimits limits() {
        Server server = (Server) Proxy.newProxyInstance(Server.class.getClassLoader(), new Class<?>[] {Server.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getRespawnWorld" -> respawnWorld;
                    case "getSpawnRadius" -> RADIUS;
                    case "getOperators" -> operators;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        return new GameLimits((Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                new Class<?>[] {Player.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getServer" -> server;
                    case "getGameMode" -> mode;
                    case "isOp" -> operator;
                    default -> throw new UnsupportedOperationException(method.getName());
                }));
    }

    private World respawnWorld() {
        WorldBorder border = (WorldBorder) Proxy.newProxyInstance(WorldBorder.class.getClassLoader(),
                new Class<?>[] {WorldBorder.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "isInside" -> spawnInsideTheBorder;
                    case "getCenter" -> new Location(null, BORDER_X + 0.5, 0, SPAWN_Z + 0.5);
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        return answering(World.class, Map.of("getSpawnLocation", new Location(null, SPAWN_X, 70, SPAWN_Z),
                "getWorldBorder", border));
    }

    /** A block in the spawn's own row. */
    private static Block block(World in, int x) {
        return answering(Block.class, Map.of("getWorld", in, "getX", x, "getZ", SPAWN_Z));
    }

    /** One that gives these answers and is equal to itself only; any other question throws. */
    private static <T> T answering(Class<T> type, Map<String, Object> answers) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (proxy, method, args) -> switch (method.getName()) {
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> {
                        if (!answers.containsKey(method.getName())) {
                            throw new UnsupportedOperationException(method.getName());
                        }
                        yield answers.get(method.getName());
                    }
                }));
    }
}
