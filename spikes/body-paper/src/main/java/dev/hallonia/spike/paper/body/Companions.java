package dev.hallonia.spike.paper.body;

import java.util.List;
import org.bukkit.entity.Entity;

/**
 * How the rules tell a companion's body from any other mannequin: by a tag on the entity. The shield rule
 * and the mobs' hunting goal look for it, and whatever spawns a body puts it on.
 *
 * @platform.paper companion-tag: A scoreboard tag, Entity#addScoreboardTag. It is saved with the entity. Tested.
 */
public final class Companions {
    private static final String BODY_TAG = "hallonia_companion";
    /** The tag of the earlier test builds, which may still be saved on a body in a world: read as the new one is. */
    private static final String EARLIER_BODY_TAG = "hallonia_spike_companion";

    private Companions() {
    }

    /** The tag itself, for the refusal's line ({@link SummonRefusal}). */
    static String tag() {
        return BODY_TAG;
    }

    /** Every tag that marks a body: the tag and the earlier test builds' tag, which a summon is refused for as well. */
    static List<String> tags() {
        return List.of(BODY_TAG, EARLIER_BODY_TAG);
    }

    public static void mark(Entity body) {
        body.addScoreboardTag(BODY_TAG);
    }

    public static void unmark(Entity body) {
        tags().forEach(body::removeScoreboardTag);
    }

    public static boolean isCompanion(Entity entity) {
        return tags().stream().anyMatch(entity.getScoreboardTags()::contains);
    }
}
