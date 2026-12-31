package dev.hallonia.spike.paper.body;

import dev.hallonia.spike.core.HeldBodies;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;

/**
 * Lets a mannequin with the companion's tag into a world only if the plugin's maker added it: its id must be held
 * ({@link CompanionBody#spawn} holds it before the add). Any other entity, a mannequin without the tag included, is
 * left alone. It reads only the entity's type, its tag and its id, changes nothing in the world, and says nothing: the
 * refusal is silent. Registered in every mode ({@link CompanionPlugin}).
 *
 * @platform.paper body-entry: A CreatureSpawnEvent listener at EventPriority.HIGHEST cancels the event for a mannequin
 *     with the companion's tag whose id HeldBodies does not hold. A summon, a spawn egg and a plugin's World#spawn all
 *     come through ServerLevel#addEntity, which calls the event for a living entity before the add and drops the entity
 *     if it is cancelled (CraftEventFactory#doEntityAddEventCalling, 26.3). Paper's Javadoc for EventPriority: "LOWEST
 *     -> LOW -> NORMAL -> HIGH -> HIGHEST -> MONITOR" is the order listeners are called in, and HIGHEST is for an event
 *     call that "is critical and must have the final say in what happens to the event"; MONITOR may not change it. So
 *     the rule runs after every plugin that may change the outcome, and it only ever cancels. The mod's HIGH is not
 *     copied: NeoForge's bus runs HIGH first. Tested headless for a tagged mannequin added by code with an id not held,
 *     the summon command from the console, and a tagged armour stand, which enters; and that a body taken out is no
 *     longer held (tagged_mannequin_added_by_code_does_not_enter, tagged_mannequin_summoned_does_not_enter,
 *     tagged_armour_stand_enters, body_taken_out_is_not_held). That the maker's own body is held before its add is
 *     shown by every check that makes one and passes with the rule on. Nothing comes back from a save to refuse: a body
 *     is never saved (not-saved), and an entity read from a save calls no spawn event (ServerLevel#addEntity calls it
 *     only with a spawn reason), so a tagged mannequin saved before this rule comes back with its area: SavedBodies
 *     removes it (body-entry-saved). A body moved to another dimension calls no spawn event either
 *     (Entity#teleportCrossDimension adds it with no reason), so the rule does not see it: Read (26.3), not run.
 * @platform.neoforge body-entry: The mod refuses at EntityJoinLevelEvent, which a body moved to another dimension also
 *     passes: it re-enters and is admitted by its held id. Read, not run. The mod's own note is on its BodyEntry.
 */
public final class BodyEntry implements Listener {
    private final HeldBodies held;

    public BodyEntry(HeldBodies held) {
        this.held = held;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawn(CreatureSpawnEvent event) {
        if (refuses(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    /** The one place the type is tested: mannequins only. Another type with the tag enters; widening it is the owner's. */
    private boolean refuses(Entity entity) {
        return entity instanceof Mannequin && Companions.isCompanion(entity) && !held.holds(entity.getUniqueId());
    }
}
