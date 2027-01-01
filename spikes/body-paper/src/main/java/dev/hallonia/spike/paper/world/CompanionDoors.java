package dev.hallonia.spike.paper.world;

import dev.hallonia.spike.core.DoorsOnTheWay;
import dev.hallonia.spike.core.OpenedDoors;
import dev.hallonia.spike.core.OwnerPassages;
import dev.hallonia.spike.core.Position;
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
 * The doors and gates of one server's companions: each companion's own way of opening them, and the one list of those
 * that are to be closed again. A companion that was not given its part opens none. A listener too, for which doors the
 * owners open themselves.
 *
 * @platform.paper owner-opens-a-door: PlayerInteractEvent at the lowest priority, before a plugin that opens the door
 *     itself, for a right click on a block; what came of it is read from the door on the next tick, not from the event.
 *     The question that is asked for a companion is such an event too, and does no harm: a door that a companion opened
 *     is in the list already. Not run yet: Hypothesis.
 * @platform.neoforge owner-opens-a-door: PlayerInteractEvent.RightClickBlock. Not built.
 */
public final class CompanionDoors implements Listener {
    private final WorldDoors doors = WorldDoors.openingNone();
    private final OpenedDoors opened = new OpenedDoors(doors);
    private final OwnerPassages passages = new OwnerPassages(doors, opened);

    /** For one companion, for as long as they are there: what they were refused goes with them, not with a body. */
    public DoorsOnTheWay forOneOf(Supplier<ProtectedPlaces> owner) {
        return new DoorsOnTheWay(new WorldDoors(owner), opened);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(PlayerInteractEvent event) {
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            HandDoor.in(event.getClickedBlock()).filter(HandDoor::isShut).ifPresent(door ->
                    passages.clicked(event.getPlayer().getUniqueId(), WorldDoors.placeOf(door.lower())));
        }
    }

    /**
     * Once on every tick, with or without companions, after they have walked: where each owner is, and every companion
     * with a body in the world, also one that did not move.
     */
    public void tick(Map<UUID, Position> owners, List<OpenedDoors.Companion> companions) {
        passages.tick(owners);
        opened.tick(companions);
    }

    /** The plugin stops: what a companion opened, and is free, is closed at once. */
    public void stop() {
        opened.stop();
    }
}
