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
     * it did not enter.
     *
     * @platform.paper attack-attribute: registerAttribute(ATTACK_DAMAGE) on each body as it spawns. Tested.
     * @platform.paper not-saved: setPersistent(false) keeps the body out of the world save. Tested for the flag;
     *     a restart with a body out has not been tried.
     * @platform.paper summon-refusal: Not built: a summon of a mannequin with the companion's tag runs as the game runs
     *     it, with nothing refused before it and no line of the plugin's (issue #277). Read, not tried.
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
        if (made.isDead()) { // A refused add discards the new body; a fresh body has health, so dead means not added.
            held.drop(made.getUniqueId());
        }
        return made;
    }
}
