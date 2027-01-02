package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.LifeEvent;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.entity.EntityDamageEvent;

/**
 * What the decision log keeps of a death: the place, the kind of damage, the kind of who did it and the job in
 * hand, or the one it was on its way back to.
 *
 * @platform.paper death-cause: Entity#getLastDamageCause, its DamageSource's type and causing entity, read on the first
 *     tick dead; a body killed with no damage has none. Tested on Paper in server run 199 at a0906d39
 *     (decision_log_death_and_return).
 * @platform.neoforge death-cause: LivingEntity#getLastDamageSource would give the same. Not built: the mod keeps no
 *     decision log.
 */
final class DeathNote {
    private DeathNote() {
    }

    static LifeEvent of(Mannequin dead, DemoCompanion companion) {
        EntityDamageEvent last = dead.getLastDamageCause();
        DamageSource source = last == null ? null : last.getDamageSource();
        Entity by = source == null ? null : source.getCausingEntity();
        return LifeEvent.died(CompanionSnapshot.place(dead.getLocation()),
                source == null ? null : source.getDamageType().getKey().toString(),
                by == null ? null : by.getType().getKey().toString(),
                CompanionSnapshot.job(companion.workload().inHandOrKeptOverADeath()));
    }
}
