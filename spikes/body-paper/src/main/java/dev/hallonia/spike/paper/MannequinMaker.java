package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BodyMaker;
import dev.hallonia.spike.core.Standing;

/**
 * Makes a companion's body on Paper, one mannequin with the companion's name and skin ({@link CompanionBody#spawn}),
 * for the core's presence rule ({@link BodyMaker}).
 *
 * @param name the companion's name, on its name plate
 * @param appearance how the companion looks, whose skin each new body wears
 */
record MannequinMaker(String name, Appearance appearance) implements BodyMaker<MannequinBody> {
    /**
     * A new mannequin at the standing place, facing as it says.
     *
     * @platform.paper body-made-at: World#spawn at the Location made from the standing place ({@link Locations}), its
     *     yaw and pitch with it, in CompanionBody#spawn. Tested headless (demo_fresh_faces_its_owner).
     * @platform.paper name-plate: customName and setCustomNameVisible in CompanionBody#spawn. Tested headless.
     * @platform.neoforge body-made-at: The level's addFreshEntity, the entity moved to the place first. Not built.
     * @platform.neoforge name-plate: setCustomName and setCustomNameVisible. Not built.
     */
    @Override
    public MannequinBody make(Standing at) {
        return new MannequinBody(CompanionBody.spawn(name, Locations.location(at), appearance.skin()));
    }
}
