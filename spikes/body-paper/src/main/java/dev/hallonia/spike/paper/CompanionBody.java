package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.HeldBodies;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Mannequin;

/**
 * Makes a companion's body: where it appears and what it is made of. Dressing it from the pack and wiring
 * it to the companion's other parts is the companion's job, since that changes with the companion.
 */
final class CompanionBody {
    private CompanionBody() {
    }

    /**
     * A skinned body with this name on its plate, that can deal weapon damage and is never saved with the world. Its id
     * is held in {@code held} before it is added, so the entry rule ({@link BodyEntry}) lets it in, and dropped again if
     * it did not enter: the caller asks {@link #wasRefused}.
     *
     * @platform.paper attack-attribute: registerAttribute(ATTACK_DAMAGE) on each body as it spawns. Tested.
     * @platform.paper not-saved: setPersistent(false) keeps the body out of the world save. Tested for the flag;
     *     a restart with a body out has not been tried.
     * @platform.paper hidden-description: Mannequin#setDescription(null) as the body spawns; the game then sends the
     *     description line empty, and getDescription() reads null. Tested headless (demo_join_commands_quit); seen in a
     *     client (manual case APP-03).
     */
    static Mannequin spawn(HeldBodies held, String name, Location at, ResolvableProfile skin) {
        Mannequin made = at.getWorld().spawn(at, Mannequin.class, false, fresh -> {
            held.add(fresh.getUniqueId());
            Companions.mark(fresh);
            fresh.setPersistent(false);
            fresh.customName(Component.text(name));
            fresh.setCustomNameVisible(true);
            fresh.setDescription(null);
            fresh.setProfile(skin);
            fresh.registerAttribute(Attribute.ATTACK_DAMAGE);
        });
        if (wasRefused(made)) {
            held.drop(made.getUniqueId());
        }
        return made;
    }

    /**
     * Whether the world refused the body {@link #spawn} has just given: a refused add discards the new body, and a
     * fresh one has health, so dead means not added. Asked in the tick it was made only.
     *
     * @platform.paper body-refused: World#spawn gives the entity back also when a CreatureSpawnEvent listener cancelled
     *     its spawn; it is discarded then, so Entity#isDead is true. Read in the play test's log of 2026-12-30, where a
     *     plugin cancelled every spawn; the check presence_waits_while_a_body_is_refused has not run yet.
     */
    static boolean wasRefused(Mannequin justMade) {
        return justMade.isDead();
    }
}
