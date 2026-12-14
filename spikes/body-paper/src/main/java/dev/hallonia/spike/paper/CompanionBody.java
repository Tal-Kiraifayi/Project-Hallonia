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
     * @platform.neoforge not-saved: Not worked out yet.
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
