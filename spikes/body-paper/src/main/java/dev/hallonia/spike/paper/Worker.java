package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Hunger;
import java.util.function.Consumer;
import org.bukkit.entity.Mannequin;

/**
 * What an errand works with: the companion's current body, how it walks, what it carries, its hunger (work
 * that costs a player hunger is charged there), who it belongs
 * to, and its log. A companion that returns after dying has a new body, and so a new worker.
 */
record Worker(Mannequin body, FollowSteering steering, CompanionPack pack, Hunger hunger, Owner owner, Consumer<String> say) {
}
