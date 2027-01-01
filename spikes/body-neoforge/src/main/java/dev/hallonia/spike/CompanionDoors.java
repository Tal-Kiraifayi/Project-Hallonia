package dev.hallonia.spike;

import dev.hallonia.spike.core.OpenedDoors;
import dev.hallonia.spike.core.Owner;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.ServerDoors;
import dev.hallonia.spike.core.SessionCompanion;
import dev.hallonia.spike.core.SessionListener;
import dev.hallonia.spike.core.SessionLog;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * The core's {@link ServerDoors} over the server's levels: each companion the session tells of is given their part, and
 * {@link #onClick} hears which doors the owners open themselves.
 *
 * @platform.neoforge owner-opens-a-door: PlayerInteractEvent.RightClickBlock at the highest priority, before a mod that
 *     opens the door itself; what came of it is read from the door on the next tick, not from the event. Tested
 *     headless with a
 *     stand-in listener (door_its_owner_left_open_is_shut_behind_the_companion and
 *     follow_goes_through_a_door_a_plugin_opened_itself, GitHub run 53077029701); no real mod's listener was run.
 * @platform.neoforge refusal-clock: MinecraftServer#getTickCount, one count for all levels, for how long a door that
 *     its owner may not open is left alone. Tested headless by follow_leaves_a_cancelled_door_shut (GitHub run
 *     53077029701): a refused door was asked about once in 300 ticks.
 */
final class CompanionDoors implements SessionListener<Owner, SessionCompanion<MannequinBody>> {
    private final Supplier<MinecraftServer> server;
    /** The player with this id, while they are online. */
    private final Function<UUID, Optional<ServerPlayer>> players;
    private final SessionLog log;
    private final ServerDoors doors;
    private final Map<UUID, SessionCompanion<MannequinBody>> companions = new HashMap<>();

    CompanionDoors(Supplier<MinecraftServer> server, Function<UUID, Optional<ServerPlayer>> players, SessionLog log) {
        this.server = server;
        this.players = players;
        this.log = log;
        this.doors = new ServerDoors(LevelDoors.openingNone(server, log));
    }

    @Override
    public void made(UUID ownerId, SessionCompanion<MannequinBody> companion, OwnerSeat<Owner> owner, Made how) {
        companions.put(ownerId, companion);
        companion.opensDoors(doors.forOneOf(new LevelDoors(server, () -> players.apply(ownerId), log)),
                () -> server.get().getTickCount());
    }

    @Override
    public void ended(UUID ownerId, Ended how) {
        companions.remove(ownerId);
    }

    void onClick(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel() instanceof ServerLevel level) {
            HandDoor.in(level, event.getPos()).filter(HandDoor::isShut).ifPresent(door ->
                    doors.clicked(event.getEntity().getUUID(), LevelDoors.placeOf(level, door.lower())));
        }
    }

    /** Once on every tick, after the companions have walked, and also with none ({@link ServerDoors#tick}). */
    void tick() {
        Map<UUID, Position> owners = new HashMap<>();
        List<OpenedDoors.Companion> onTheirWay = new ArrayList<>();
        companions.forEach((ownerId, companion) -> {
            players.apply(ownerId).ifPresent(player -> owners.put(ownerId, LevelDoors.positionOf(player)));
            companion.onTheirWay(ownerId).ifPresent(onTheirWay::add);
        });
        doors.tick(owners, onTheirWay);
    }

    /** The server stops: what a companion opened, and is free, is closed at once. */
    void stop() {
        doors.stop();
    }
}
