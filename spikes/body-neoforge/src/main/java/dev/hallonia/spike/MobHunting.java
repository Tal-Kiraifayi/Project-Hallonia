package dev.hallonia.spike;

import dev.hallonia.spike.core.SessionLog;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.entity.monster.breeze.Breeze;
import net.minecraft.world.entity.monster.creaking.Creaking;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.warden.Warden;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * Gives hostile mobs the goal that makes them hunt the companion ({@link HuntCompanionGoal}).
 *
 * @param log where a throw is written: a modded mob whose goals cannot be read still enters its level
 */
record MobHunting(SessionLog log) {
    /**
     * Goals are not saved with a mob, so every hostile mob gets the hunting goal each time it enters a level. Only the
     * mob is asked and changed, never its level, which may still be loading the chunk.
     *
     * @platform.neoforge mob-enters-world: EntityJoinLevelEvent, for a mob that spawns and for one read back with its
     *     chunk; a mob another listener keeps out does not get here. Tested headless for a zombie spawned as NATURAL
     *     (fight_spawned_zombie_goes_for_it_and_hits, GitHub run 53082608062); a mob read back with its chunk: not run,
     *     Hypothesis.
     */
    void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof Mob mob && mob instanceof Enemy && !usesBrainForTargets(mob)) {
            new Contained(log).run("giving a monster its hunting goal", () -> HuntCompanionGoal.attachTo(mob, log));
        }
    }

    /**
     * These pick targets through a brain, which a goal cannot steer: the same as on Paper.
     *
     * @platform.neoforge brain-mobs: Left out, as on Paper. Piglins and piglin brutes, hoglins and the warden can be
     *     set on a mannequin through their memories (the checks of Findings in the README); none of it is wired into
     *     the play start, as on Paper.
     */
    private static boolean usesBrainForTargets(Mob mob) {
        return mob instanceof AbstractPiglin || mob instanceof Hoglin || mob instanceof Zoglin
                || mob instanceof Warden || mob instanceof Breeze || mob instanceof Creaking;
    }
}
