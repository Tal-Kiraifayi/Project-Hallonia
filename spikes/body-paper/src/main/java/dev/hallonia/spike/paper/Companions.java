package dev.hallonia.spike.paper;

import org.bukkit.entity.Entity;

/**
 * How the rules tell a companion's body from any other mannequin: by a tag on the entity. The shield rule
 * and the mobs' hunting goal look for it, and whatever spawns a body puts it on.
 *
 * @platform.paper companion-tag: A scoreboard tag, Entity#addScoreboardTag. It is saved with the entity. Tested.
 * @platform.neoforge companion-tag: The same tag list, Entity.addTag and getTags. Not built: that spike's
 *     rules are handed the mannequin they apply to.
 */
final class Companions {
    private static final String BODY_TAG = "hallonia_spike_companion";

    private Companions() {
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
