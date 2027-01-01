package dev.hallonia.spike;

import net.minecraft.world.entity.Entity;

/**
 * How the mod tells a companion's body from any other mannequin: by a tag on the entity, the same text as the Paper
 * spike's. Whatever makes a body puts it on.
 *
 * @platform.neoforge companion-tag: The entity's own tag list, Entity#addTag and entityTags(); saved with the entity.
 *     Tested headless (mannequin_made_where_and_as_asked).
 */
final class Companions {
    private static final String BODY_TAG = "hallonia_spike_companion";

    private Companions() {
    }

    /** The tag itself, for the refusal's line ({@link SummonRefusal}). */
    static String tag() {
        return BODY_TAG;
    }

    static void mark(Entity body) {
        body.addTag(BODY_TAG);
    }

    static boolean isCompanion(Entity entity) {
        return entity.entityTags().contains(BODY_TAG);
    }
}
