package dev.hallonia.spike.paper;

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
     * A skinned body with this name on its plate, that can deal weapon damage and is never saved with the world.
     *
     * @platform.paper attack-attribute: registerAttribute(ATTACK_DAMAGE) on each body as it spawns. Tested.
     * @platform.paper not-saved: setPersistent(false) keeps the body out of the world save. Tested for the flag;
     *     a restart with a body out has not been tried.
     * @platform.paper body-entry: Not built: nothing refuses an entity with the companion's tag as it enters a world.
     *     A body is never saved (not-saved), so no copy of one comes back from a save; a mannequin summoned with the
     *     companion's tag would enter, and the rules that look for the tag (the mobs' hunting goal, the shield rule)
     *     would count it. Read, not tried.
     * @platform.paper summon-refusal: Not built: a summon of a mannequin with the companion's tag runs as the game runs
     *     it, with nothing refused before it and no line of the plugin's (issue #277). Read, not tried.
     * @platform.paper hidden-description: Mannequin#setDescription(null) as the body spawns; the game then sends the
     *     description line empty, and getDescription() reads null. Tested headless (demo_join_commands_quit); seen in a
     *     client (manual case APP-03).
     */
    static Mannequin spawn(String name, Location at, ResolvableProfile skin) {
        return at.getWorld().spawn(at, Mannequin.class, false, fresh -> {
            Companions.mark(fresh);
            fresh.setPersistent(false);
            fresh.customName(Component.text(name));
            fresh.setCustomNameVisible(true);
            fresh.setDescription(null);
            fresh.setProfile(skin);
            fresh.registerAttribute(Attribute.ATTACK_DAMAGE);
        });
    }
}
