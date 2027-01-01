package dev.hallonia.spike;

import dev.hallonia.spike.core.Doors;
import dev.hallonia.spike.core.Ground;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.ReturnWorld;
import dev.hallonia.spike.core.SessionLog;
import dev.hallonia.spike.core.Terrain;
import dev.hallonia.spike.core.WayTurns;
import java.util.Optional;
import java.util.Set;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * The play start's ports, for a server that does not exist yet when the mod loads: each finds the running server when
 * it is asked, which is always on the server thread while it runs.
 *
 * @platform.neoforge running-server: ServerLifecycleHooks.getCurrentServer, set before the server starts and cleared
 *     after it has stopped (NeoForge source), asked at each use, so the session made as the mod loads needs no server.
 *     A use with no server running is refused with an IllegalStateException. Not tested headless: the checks hand the
 *     session their own server's ports.
 */
final class RunningServer {
    private RunningServer() {
    }

    static MannequinMaker makerFor(String name, HeldBodies held) {
        return new MannequinMaker(server(), name, Skins.DEFAULT_BUILT_IN, held);
    }

    static Ground ground() {
        return new Ground() {
            @Override
            public Optional<Terrain> terrainOf(String world) {
                return new LevelGround(server()).terrainOf(world);
            }

            @Override
            public Optional<Terrain> terrainAsIfOpened(String world, Set<Doors.Place> asTheyStand) {
                return new LevelGround(server()).terrainAsIfOpened(world, asTheyStand);
            }

            @Override
            public boolean isChunkLoadedAt(Position at) {
                return new LevelGround(server()).isChunkLoadedAt(at);
            }

            @Override
            public void loadChunkAt(Position at) {
                new LevelGround(server()).loadChunkAt(at);
            }
        };
    }

    /** What the return of this owner's dead companion asks; made as their companion is, with the server running. */
    static ReturnWorld returnFor(OwnerSeat<ModOwner> owner) {
        return new LevelReturn(server(), owner);
    }

    /**
     * The turns at the search for a way, shared by every companion of the play start.
     *
     * @platform.neoforge way-turn: MinecraftServer#getTickCount, one number for all worlds. Hypothesis: the checks give
     *     each session turns of its own.
     */
    static WayTurns turns() {
        return new WayTurns(() -> server().getTickCount());
    }

    /** The play start's doors: an owner is the player with their id on the server's list. */
    static CompanionDoors doors(SessionLog log) {
        return new CompanionDoors(RunningServer::server,
                id -> Optional.ofNullable(server().getPlayerList().getPlayer(id)), log);
    }

    private static MinecraftServer server() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            throw new IllegalStateException("No server is running");
        }
        return server;
    }
}
