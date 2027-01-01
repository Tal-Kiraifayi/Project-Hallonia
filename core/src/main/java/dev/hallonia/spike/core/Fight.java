package dev.hallonia.spike.core;

import java.util.Comparator;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * How a companion fights: which mob it turns on, closing in, facing it, striking when in reach and when its
 * strike has cooled down, and keeping its shield up in between. Whether it fights at all this tick is the
 * companion's call. It outlives each body, so the strike cooldown carries over a return from death.
 *
 * @param <F> the platform's own {@link Foe}
 */
public final class Fight<F extends Foe> {
    /** The log lines start with these; the headless checks match by them. */
    public static final String OPPONENT_PREFIX = "opponent ";
    public static final String NO_OPPONENT = "no opponent";
    public static final String STRUCK_PREFIX = "struck ";
    private static final double STRIKE_REACH = 3.0;
    private static final double NOTICE_RANGE = 10.0;
    private static final double MELEE_DISTANCE = 1.5;
    private static final int TICKS_BETWEEN_STRIKES = 12;

    private final Consumer<String> say;
    private final Runnable onHurt;
    private Optional<F> opponent = Optional.empty();
    private int strikeCooldown;

    /** {@code onHurt} is run after each strike that took health from its target: as for a player, only that costs. */
    public Fight(Consumer<String> say, Runnable onHurt) {
        this.say = say;
        this.onHurt = onHurt;
    }

    /** Call once each tick the body is alive, before anything else in the fight. */
    public void coolDown() {
        strikeCooldown = Math.max(0, strikeCooldown - 1);
    }

    /** The mob it is fighting now, if any. */
    public Optional<F> opponent() {
        return opponent;
    }

    /** A new body has no opponent yet. */
    public void forgetOpponent() {
        opponent = Optional.empty();
    }

    /**
     * The nearest mob in sight range that is after the companion, its owner or an animal its owner has tamed. What is
     * after the companion or its owner is fought, a pet of the owner's too. For a pet's sake alone it
     * spares what a pet may fight with and the owner would not want hit: any tamed animal (anyone's, the owner's own
     * pets too), a golem a village or a player made, a villager or a wandering trader.
     */
    public Optional<F> nearestAttacker(FightingBody<F> body) {
        return nearestAttacker(body, mob -> true);
    }

    /**
     * As {@link #nearestAttacker}, among those already within strike reach: for a body out past its owner's leash on
     * the walk to bed, which defends itself and goes no further after anything.
     */
    public Optional<F> nearestAttackerInReach(FightingBody<F> body) {
        return nearestAttacker(body, mob -> mob.isWithinReach(STRIKE_REACH));
    }

    private Optional<F> nearestAttacker(FightingBody<F> body, Predicate<F> counts) {
        return body.mobsWithin(NOTICE_RANGE).stream()
                .filter(mob -> !mob.isDead() && isAfterOneItDefends(mob) && counts.test(mob))
                .min(Comparator.comparingDouble(Foe::distance));
    }

    /** Itself, its owner and the owner's pets are one rule: the nearest attacker of any of them comes first. */
    private static boolean isAfterOneItDefends(Foe mob) {
        boolean afterItselfOrItsOwner = mob.isAfterTheCompanion() || mob.isAfterTheOwner();
        return afterItselfOrItsOwner || (mob.isAfterAPetOfTheOwner() && !isSparedForAPet(mob));
    }

    /** Any tamed animal, a golem a village or a player made, a villager or a trader: not hit for a pet's sake. */
    private static boolean isSparedForAPet(Foe mob) {
        return mob.isTamed() || mob.isGolemSomebodyMade() || mob.isVillagerOrTrader();
    }

    /** Logs a change of opponent, including to none. */
    public void noteOpponent(Optional<F> attacker) {
        if (attacker.equals(opponent)) {
            return;
        }
        opponent = attacker;
        say.accept(attacker.map(mob -> String.format(Locale.ROOT, OPPONENT_PREFIX + "%s at %.1f blocks", mob.kind(),
                mob.distance())).orElse(NO_OPPONENT));
    }

    /**
     * While something is after the companion or its owner, the attacker has its attention, not the owner:
     * it closes in (unless told to hold), keeps facing the attacker, and strikes when in reach. Its shield
     * is up the whole time except for the swing itself, as a player has to lower theirs to attack.
     */
    public void engage(FightingBody<F> body, Steering steering, F attacker, boolean mayCloseIn) {
        boolean inReach = attacker.isWithinReach(STRIKE_REACH);
        if (!inReach && mayCloseIn) {
            body.raiseShield();
            steering.closeIn(attacker.at(), MELEE_DISTANCE);
            return;
        }
        steering.stop();
        body.face(Aim.yaw(body.at().x(), body.at().z(), attacker.at().x(), attacker.at().z()));
        if (inReach && strikeCooldown == 0) {
            body.lowerShield();
            strike(body, attacker);
        } else {
            body.raiseShield();
        }
    }

    private void strike(FightingBody<F> body, F attacker) {
        strikeCooldown = TICKS_BETWEEN_STRIKES;
        body.swing();
        double damage = body.attackDamage();
        double healthBefore = attacker.health();
        attacker.takeHit(damage);
        if (attacker.health() < healthBefore) {
            onHurt.run();
        }
        say.accept(String.format(Locale.ROOT, STRUCK_PREFIX + "%s for %.1f, it has %.1f left", attacker.kind(), damage,
                attacker.health()));
    }
}
