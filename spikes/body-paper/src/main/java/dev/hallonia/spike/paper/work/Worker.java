package dev.hallonia.spike.paper.work;

import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.paper.owner.FullPackNotice;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.function.Consumer;
import org.bukkit.entity.Mannequin;

/**
 * What an errand works with: the companion's name, their current body, how they walk, what they carry, their hunger
 * (work that costs a player hunger is charged there), who they belong to, their log, and what their owner hears after a
 * full pack ends the errand. A companion that returns after dying has a new body, and so a new worker; the full-pack
 * notice is the companion's own, and stays.
 */
public record Worker(String name, Mannequin body, FollowSteering steering, CompanionPack pack, Hunger hunger,
        Owner owner, Consumer<String> say, FullPackNotice fullPack) {
}
