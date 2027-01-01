package dev.hallonia.spike.paper.fight;

import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.HungerExertion;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.Optional;
import java.util.function.Consumer;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;

/**
 * How a companion fights: the core's rules ({@link dev.hallonia.spike.core.Fight}), for the game's own mobs and
 * mannequin. It outlives each body, so the strike cooldown carries over a return from death.
 */
public final class Fight {
    private final Owner owner;
    private final dev.hallonia.spike.core.Fight<MobFoe> rules;

    public Fight(Owner owner, Hunger hunger, Consumer<String> say) {
        this.owner = owner;
        this.rules = new dev.hallonia.spike.core.Fight<>(say, () -> hunger.exert(HungerExertion.STRIKE));
    }

    /** Call once each tick the body is alive, before anything else in the fight. */
    public void coolDown() {
        rules.coolDown();
    }

    /** The mob it is fighting now, or null. The loop's snapshot reads it. */
    public Mob opponent() {
        return mobOf(rules.opponent());
    }

    /** A new body has no opponent yet. */
    public void forgetOpponent() {
        rules.forgetOpponent();
    }

    /** {@link dev.hallonia.spike.core.Fight#nearestAttacker}, or null. */
    public Mob nearestAttacker(Mannequin body) {
        return mobOf(rules.nearestAttacker(new FightingMannequin(body, owner)));
    }

    /** {@link dev.hallonia.spike.core.Fight#nearestAttackerInReach}, or null. */
    public Mob nearestAttackerInReach(Mannequin body) {
        return mobOf(rules.nearestAttackerInReach(new FightingMannequin(body, owner)));
    }

    private static Mob mobOf(Optional<MobFoe> foe) {
        return foe.map(MobFoe::mob).orElse(null);
    }

    /** Logs a change of opponent, including to none: null. */
    public void noteOpponent(Mob attacker, Mannequin body) {
        rules.noteOpponent(Optional.ofNullable(attacker).map(mob -> new MobFoe(mob, body, owner)));
    }

    /** {@link dev.hallonia.spike.core.Fight#engage}. */
    public void engage(Mannequin body, FollowSteering steering, Mob attacker, boolean mayCloseIn) {
        rules.engage(new FightingMannequin(body, owner), steering.rules(), new MobFoe(attacker, body, owner),
                mayCloseIn);
    }
}
