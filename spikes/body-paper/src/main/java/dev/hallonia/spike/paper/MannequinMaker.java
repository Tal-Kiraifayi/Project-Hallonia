package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BodyMaker;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Standing;
import dev.hallonia.spike.paper.body.CompanionBody;
import dev.hallonia.spike.paper.owner.Locations;
import java.util.Optional;
import org.bukkit.entity.Mannequin;

/**
 * Makes a companion's body on Paper, one mannequin with the companion's name and skin ({@link CompanionBody#spawn}),
 * for the core's presence rule ({@link BodyMaker}).
 *
 * @param held the plugin's one set of held body ids, which each body's id joins as it is made and leaves as it is taken out
 * @param name the companion's name, on its name plate
 * @param appearance how the companion looks, whose skin each new body wears
 */
record MannequinMaker(HeldBodies held, String name, Appearance appearance) implements BodyMaker<MannequinBody> {
    /**
     * A new mannequin at the standing place, facing as it says; empty if the world refused it, as when another plugin
     * cancels its spawn ({@link CompanionBody#wasRefused}).
     *
     * @platform.paper body-made-at: World#spawn at the Location made from the standing place ({@link Locations}), its
     *     yaw and pitch with it, in CompanionBody#spawn. Tested headless (demo_fresh_faces_its_owner).
     * @platform.paper name-plate: customName and setCustomNameVisible in CompanionBody#spawn. Tested headless.
     */
    @Override
    public Optional<MannequinBody> make(Standing at) {
        Mannequin made = CompanionBody.spawn(held, name, Locations.location(at), appearance.skin());
        return CompanionBody.wasRefused(made) ? Optional.empty() : Optional.of(new MannequinBody(made, held));
    }
}
