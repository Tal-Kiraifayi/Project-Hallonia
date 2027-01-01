package dev.hallonia.spike.paper.world;

import dev.hallonia.spike.core.DoorsOnTheWay;
import dev.hallonia.spike.core.OpenedDoors;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.ServerDoors;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;

/**
 * The core's {@link ServerDoors} over the server's worlds, and a listener for which doors the owners open themselves.
 *
 * @platform.paper owner-opens-a-door: PlayerInteractEvent at the lowest priority, before a plugin that opens the door
 *     itself, for a right click on a block; what came of it is read from the door on the next tick, not from the event.
 *     The question that is asked for a companion is such an event too, and does no harm: a door that a companion opened
 *     is in the list already. Tested headless (GitHub run 53057686986, 5 of 5): a door that its owner opened with a
 *     click and left open is shut behind the companion. With a plugin that opens the door itself on the owner's own
 *     click not run: Hypothesis.
 * @platform.neoforge owner-opens-a-door: PlayerInteractEvent.RightClickBlock, heard first, in the mod's class of this
 *     name. Tested headless on the mod (GitHub run 53077029701).
 */
public final class CompanionDoors implements Listener {
    private final ServerDoors doors = new ServerDoors(WorldDoors.openingNone());

    /** For one companion, for as long as they are there: what they were refused goes with them, not with a body. */
    public DoorsOnTheWay forOneOf(Supplier<ProtectedPlaces> owner) {
        return doors.forOneOf(new WorldDoors(owner));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(PlayerInteractEvent event) {
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            HandDoor.in(event.getClickedBlock()).filter(HandDoor::isShut).ifPresent(door ->
                    doors.clicked(event.getPlayer().getUniqueId(), WorldDoors.placeOf(door.lower())));
        }
    }

    /** Once on every tick ({@link ServerDoors#tick}). */
    public void tick(Map<UUID, Position> owners, List<OpenedDoors.Companion> companions) {
        doors.tick(owners, companions);
    }

    /** The plugin stops: what a companion opened, and is free, is closed at once. */
    public void stop() {
        doors.stop();
    }
}
