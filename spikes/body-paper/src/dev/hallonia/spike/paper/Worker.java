package dev.hallonia.spike.paper;

import java.util.function.Consumer;
import org.bukkit.entity.Mannequin;

/**
 * What an errand works with: the companion's current body, how it walks, what it carries, who it belongs
 * to, and its log. A companion that returns after dying has a new body, and so a new worker.
 */
record Worker(Mannequin body, FollowSteering steering, CompanionPack pack, Owner owner, Consumer<String> say) {
}
