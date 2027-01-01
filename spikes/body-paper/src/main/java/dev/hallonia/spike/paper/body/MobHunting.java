package dev.hallonia.spike.paper.body;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import org.bukkit.entity.Breeze;
import org.bukkit.entity.Creaking;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.PiglinAbstract;
import org.bukkit.entity.Warden;
import org.bukkit.entity.Zoglin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

/** Gives hostile mobs the goal that makes them hunt the companion. */
public final class MobHunting implements Listener {
    /**
     * Goals are not saved with a mob, so every hostile mob gets the hunting goal each time it enters the world.
     *
     * @platform.paper mob-enters-world: EntityAddToWorldEvent. Seen working in the demo.
     * @platform.neoforge mob-enters-world: EntityJoinLevelEvent, in the mod's MobHunting. Tested headless for a zombie
     * on the mod (GitHub run 53082608062).
     */
    @EventHandler
    public void onMobEntersWorld(EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof Mob mob && mob instanceof Enemy && !usesBrainForTargets(mob)) {
            HuntCompanionGoal.attachTo(mob);
        }
    }

    /**
     * These pick targets through a brain, which a goal cannot steer (see the README findings).
     *
     * @platform.paper brain-mobs: Piglin and piglin brute through the public ANGRY_AT memory, warden through
     *     setAnger: both Tested, neither wired into the demo yet. Hoglin has no public route: setTarget is cleared.
     * @platform.both brain-mobs-players-only: The breeze and the creaking attack players only in the game's own
     *     code. No route was found on either platform.
     */
    private static boolean usesBrainForTargets(Mob mob) {
        return mob instanceof PiglinAbstract || mob instanceof Hoglin || mob instanceof Zoglin
                || mob instanceof Warden || mob instanceof Breeze || mob instanceof Creaking;
    }
}
