package dev.hallonia.spike;

import dev.hallonia.spike.core.SessionLog;
import java.util.Comparator;
import java.util.EnumSet;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.phys.AABB;

/**
 * When the mob has no target, it picks the nearest visible companion within its follow range: the same rule as Paper's
 * goal of this name, so that monsters notice a companion as soon, and keep after it as long, on both platforms.
 *
 * @platform.neoforge mob-targeting: A Goal of our own in Mob#targetSelector, which only calls setTarget; the mob's own
 *     attack goals take over from there. The game's NearestAttackableTargetGoal works too (the 14 _hunt_goal
 *     checks) but picks one in five times it may, and drops a target out of range or sight, which Paper's does not.
 *     Setting the target alone is Tested headless for a zombie and an enderman (the _set_target_only checks); this
 *     goal is Tested headless for a zombie (fight_spawned_zombie_goes_for_it_and_hits, GitHub run 53082608062); other
 *     mobs:
 *     not run, Hypothesis.
 */
final class HuntCompanionGoal extends Goal {
    private static final double DEFAULT_RANGE = 16.0;
    private static final int PRIORITY = 2;

    private final Mob mob;
    private final Contained contained;
    private Mannequin found;

    private HuntCompanionGoal(Mob mob, SessionLog log) {
        this.mob = mob;
        this.contained = new Contained(log);
        setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    /** Goals are not saved with the mob, so this is safe to call every time a mob enters a level. */
    static void attachTo(Mob mob, SessionLog log) {
        if (!isAttachedTo(mob)) {
            mob.targetSelector.addGoal(PRIORITY, new HuntCompanionGoal(mob, log));
        }
    }

    static boolean isAttachedTo(Mob mob) {
        return mob.targetSelector.getAvailableGoals().stream()
                .anyMatch(goal -> goal.getGoal() instanceof HuntCompanionGoal);
    }

    @Override
    public boolean canUse() {
        if (mob.getTarget() != null) {
            return false;
        }
        double across = 2 * followRange();
        found = mob.level().getEntitiesOfClass(Mannequin.class, AABB.ofSize(mob.position(), across, across, across),
                        body -> Companions.isCompanion(body) && body.isAlive() && mob.hasLineOfSight(body)).stream()
                .min(Comparator.comparingDouble(body -> body.distanceToSqr(mob)))
                .orElse(null);
        return found != null;
    }

    /** Setting the target is all this goal does; the mob's own attack goals take over from there. */
    @Override
    public boolean canContinueToUse() {
        return false;
    }

    /** It posts NeoForge's LivingChangeTargetEvent, in the mob's own tick. */
    @Override
    public void start() {
        contained.run("a monster's choice of a companion", () -> mob.setTarget(found));
    }

    private double followRange() {
        return mob.getAttributes().hasAttribute(Attributes.FOLLOW_RANGE)
                ? mob.getAttributeValue(Attributes.FOLLOW_RANGE) : DEFAULT_RANGE;
    }
}
