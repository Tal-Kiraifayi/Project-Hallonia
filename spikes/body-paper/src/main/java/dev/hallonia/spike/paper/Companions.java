package dev.hallonia.spike.paper;

import org.bukkit.entity.Entity;

/**
 * How the rules tell a companion's body from any other mannequin: by a tag on the entity. The shield rule
 * and the mobs' hunting goal look for it, and whatever spawns a body puts it on.
 *
 * @platform.paper companion-tag: A scoreboard tag, Entity#addScoreboardTag. It is saved with the entity. Tested.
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
        body.addScoreboardTag(BODY_TAG);
    }

    static void unmark(Entity body) {
        body.removeScoreboardTag(BODY_TAG);
    }

    static boolean isCompanion(Entity entity) {
        return entity.getScoreboardTags().contains(BODY_TAG);
    }
}
