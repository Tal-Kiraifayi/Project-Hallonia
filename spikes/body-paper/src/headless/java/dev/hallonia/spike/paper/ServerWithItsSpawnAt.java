package dev.hallonia.spike.paper;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;

/**
 * The server as one stand-in player sees it ({@link StandInPlayer#isOn}): its spawn, the radius that is protected round
 * it and its one operator are a check's own, and all else is the real server's. The checks run side by side, and the
 * real server's spawn, radius and operators are everybody's: this changes none of them, so nothing is to be put back.
 */
final class ServerWithItsSpawnAt {
    private ServerWithItsSpawnAt() {
    }

    /** Protects the columns up to {@code radius} from this block's, from everyone but an operator nobody plays. */
    static Server protecting(Block spawn, int radius) {
        Server real = Bukkit.getServer();
        OfflinePlayer operator = Bukkit.getOfflinePlayer(UUID.randomUUID());
        World world = spawnWorld(spawn);
        return (Server) Proxy.newProxyInstance(Server.class.getClassLoader(), new Class<?>[] {Server.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getRespawnWorld" -> world;
                    case "getSpawnRadius" -> radius;
                    case "getOperators" -> Set.of(operator);
                    default -> passOn(real, method, args);
                });
    }

    /** The block's own world, equal to it, with its spawn there. */
    private static World spawnWorld(Block spawn) {
        Location at = spawn.getLocation();
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[] {World.class},
                (proxy, method, args) -> method.getName().equals("getSpawnLocation") ? at.clone()
                        : passOn(spawn.getWorld(), method, args));
    }

    private static Object passOn(Object real, Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(real, args);
        } catch (InvocationTargetException thrown) {
            throw thrown.getCause();
        }
    }
}
