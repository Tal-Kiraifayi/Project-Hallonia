package dev.hallonia.spike;

import dev.hallonia.spike.core.HeldBodies;

import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * Lets an entity with the companion's tag into a level only if the mod's maker added it: an entity with the tag does
 * not enter if it comes from a save, or if its id is not held. A copy read back from a save carries the id of the body
 * it was saved from, so the id alone cannot tell the two apart; a body the maker adds is fresh and its id is held
 * before it is added ({@link MannequinMaker#make}), so it enters. It reads only the entity's tag, its id and the
 * event's from-a-save flag, and changes nothing in the world: the event can come before the entity's chunk is full
 * (NeoForge's EntityJoinLevelEvent Javadoc). Registered in both modes ({@link SpikeMod}).
 *
 * <p>It is registered at {@code EventPriority.HIGH}, so that it runs before the listeners at the default priority
 * whatever the order of registration: a cancelled event is not handed to a listener that did not ask for cancelled
 * events (Read (NeoForge's event bus), not run), so a refused entity never reaches the checks' pass-through
 * ({@link SpikeRun#entityJoined}), which then sees only the entities that entered.
 *
 * @platform.neoforge body-entry: An EntityJoinLevelEvent listener at EventPriority.HIGH cancels the event for an
 *     entity with the companion's tag that comes from a save (EntityJoinLevelEvent#loadedFromDisk) or whose id
 *     HeldBodies does not hold. A cancelled entity is not added: PersistentEntitySectionManager#addEntity returns
 *     before the id is recorded (26.3 source, NeoForge 26.3.0.119); the copy is in no section, so the next save of its
 *     chunk does not write it back: Read (26.3 source), not run. So a body saved with its chunk does not come back when
 *     the chunk is full again; nor after a crash, which posts no server-stopping event and leaves bodies saved with
 *     their chunks: Read (26.3 source), not run. The type is not read. Tried with the command before summon-refusal
 *     came: it said it summoned a tagged mannequin, and none appeared (LIM-12). An armor stand summoned with the tag
 *     gets "Summoned new Armor Stand" and none is at its spot: tested headless
 *     (summon_of_a_tagged_mannequin_is_refused_before_it_runs); another type, or the tag on a passenger: Read, not
 *     tried. Tested headless for a tagged mannequin added by code with an id not held, a body's saved copy, and a body
 *     the maker adds (session_tagged_mannequin_does_not_enter_unless_the_maker_added_it).
 */
final class BodyEntry {
    private final HeldBodies held;

    BodyEntry(HeldBodies held) {
        this.held = held;
    }

    void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (refuses(event.getEntity(), event.loadedFromDisk())) {
            event.setCanceled(true);
        }
    }

    private boolean refuses(Entity entity, boolean fromASave) {
        return Companions.isCompanion(entity) && (fromASave || !held.holds(entity.getUUID()));
    }
}
