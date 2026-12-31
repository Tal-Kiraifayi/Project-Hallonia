package dev.hallonia.spike.paper.body;

import dev.hallonia.spike.core.HeldBodies;
import java.util.Locale;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;

/**
 * Removes a mannequin with the companion's tag that came back from a save, and logs each one: the owner's rule,
 * "Remove it when found" (#277). The entry rule ({@link BodyEntry}) keeps new ones out; one saved before that rule comes
 * back with its chunk and passes no event that could refuse it.
 *
 * <p>A removal cannot be undone, so two things must both say that the plugin did not make it: its id is not held
 * ({@link HeldBodies}), and it is marked to be saved, which the plugin's maker never leaves on a body
 * ({@link CompanionBody#spawn}). One that is not held but is marked not to be saved cannot be told from the plugin's
 * own: it stays, and that is logged. Mannequins only, as the entry rule: any other type with the tag stays, unsaid.
 *
 * @platform.paper body-entry-saved: EntitiesLoadEvent, called each time a chunk becomes full, with every entity then in
 *     it: those read from the save, and those that stayed in it while it was below full, a live companion among them
 *     (LevelChunk#loadCallback, ChunkEntitySlices#getAllEntities). An entity with setPersistent(false) is never written
 *     to a save (Entity#saveAsPassenger returns before it writes), and one read from a save is persistent unless its
 *     data says otherwise. Read in Paper's 26.3 source. Chunks full before the plugin started had their event already,
 *     so the loaded worlds are looked through once as it starts. Tested headless
 *     (saved_tagged_mannequin_is_removed_and_logged, companion_stays_as_its_chunk_loads_again,
 *     saved_tagged_mannequin_is_removed_at_the_start).
 * @platform.neoforge body-entry-saved: Nothing is removed, as none gets in: the mod's entry rule refuses a tagged entity
 *     as it is read from a save (BodyEntry), and says nothing.
 */
public final class SavedBodies implements Listener {
    private final HeldBodies held;
    private final Consumer<String> log;

    public SavedBodies(HeldBodies held, Consumer<String> log) {
        this.held = held;
        this.log = log;
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        event.getEntities().forEach(this::judge);
    }

    /** The chunks that were full before the plugin started: their entities, once. */
    public void atStart(Iterable<World> worlds) {
        worlds.forEach(world -> world.getEntitiesByClass(Mannequin.class).forEach(this::judge));
    }

    private void judge(Entity entity) {
        if (!(entity instanceof Mannequin) || !Companions.isCompanion(entity) || held.holds(entity.getUniqueId())) {
            return;
        }
        if (!entity.isPersistent()) {
            log.accept("Left a companion that Hallonia cannot tell from its own, " + where(entity.getLocation()));
            return;
        }
        String line = "Removed a saved companion that Hallonia did not make, " + where(entity.getLocation());
        entity.remove();
        log.accept(line);
    }

    private static String where(Location at) {
        return String.format(Locale.ROOT, "in world %s at %d %d %d.", at.getWorld().getName(), at.getBlockX(),
                at.getBlockY(), at.getBlockZ());
    }
}
