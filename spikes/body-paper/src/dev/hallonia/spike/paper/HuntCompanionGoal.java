package dev.hallonia.spike.paper;

import com.destroystokyo.paper.entity.ai.Goal;
import com.destroystokyo.paper.entity.ai.GoalKey;
import com.destroystokyo.paper.entity.ai.GoalType;
import java.util.Comparator;
import java.util.EnumSet;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;

/**
 * The Paper equivalent of vanilla's nearest-attackable-target goal, written against the public goals API:
 * when the mob has no target, pick the nearest visible companion within its follow range.
 *
 * @platform.paper mob-targeting: The game's own target goal is not in the public API, so this goal is written
 *     against the MobGoals API and only calls setTarget. Tested for 14 mob types.
 */
final class HuntCompanionGoal implements Goal<Mob> {
    private static final GoalKey<Mob> KEY = GoalKey.of(Mob.class, new NamespacedKey("hallonia_spike", "hunt_companion"));
    private static final double DEFAULT_RANGE = 16.0;
    private static final int PRIORITY = 2;

    private final Mob mob;
    private Mannequin found;

    private HuntCompanionGoal(Mob mob) {
        this.mob = mob;
    }

    /** Goals are not saved with the mob, so this is safe to call every time a mob enters the world. */
    static void attachTo(Mob mob) {
        if (!Bukkit.getMobGoals().hasGoal(mob, KEY)) {
            Bukkit.getMobGoals().addGoal(mob, PRIORITY, new HuntCompanionGoal(mob));
        }
    }

    @Override
    public boolean shouldActivate() {
        if (mob.getTarget() != null) {
            return false;
        }
        found = mob.getWorld().getNearbyEntitiesByType(Mannequin.class, mob.getLocation(), followRange()).stream()
                .filter(candidate -> candidate.getScoreboardTags().contains(Arena.COMPANION_TAG))
                .filter(candidate -> !candidate.isDead() && mob.hasLineOfSight(candidate))
                .min(Comparator.comparingDouble(candidate -> candidate.getLocation().distanceSquared(mob.getLocation())))
                .orElse(null);
        return found != null;
    }

    /** Setting the target is all this goal does; the mob's own attack goals take over from there. */
    @Override
    public boolean shouldStayActive() {
        return false;
    }

    @Override
    public void start() {
        mob.setTarget(found);
    }

    @Override
    public GoalKey<Mob> getKey() {
        return KEY;
    }

    @Override
    public EnumSet<GoalType> getTypes() {
        return EnumSet.of(GoalType.TARGET);
    }

    private double followRange() {
        AttributeInstance range = mob.getAttribute(Attribute.FOLLOW_RANGE);
        return range == null ? DEFAULT_RANGE : range.getValue();
    }
}
