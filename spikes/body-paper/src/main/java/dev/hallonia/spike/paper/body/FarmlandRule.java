package dev.hallonia.spike.paper.body;

import org.bukkit.Material;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityChangeBlockEvent;

/**
 * A companion never turns farmland to dirt by jumping or dropping onto it, whoever owns the field and whatever it is
 * doing. A player, a mob and a mannequin that is no companion trample as the game has it. The companion's own work on a
 * field does not pass here: it is asked and done in its owner's name.
 *
 * @platform.paper farmland-trample: EntityChangeBlockEvent, cancelled when a companion's body would change farmland.
 *     The game asks the block a body lands on (FarmlandBlock#fallOn); for any living entity but a player the server
 *     calls EntityInteractEvent, then this one, and changes the block only if neither is cancelled. The first is called
 *     for pressure plates too, so the second is the one listened to. Read (Paper 26.3 build 273, the server's own
 *     classes); in a run: Hypothesis until farmland_is_trampled_by_a_mannequin_that_is_no_companion and
 *     farmland_and_crop_stay_when_a_companion_drops_on_them have run.
 */
public final class FarmlandRule implements Listener {
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockChange(EntityChangeBlockEvent event) {
        if (event.getBlock().getType() == Material.FARMLAND
                && event.getEntity() instanceof Mannequin body && Companions.isCompanion(body)) {
            event.setCancelled(true);
        }
    }
}
