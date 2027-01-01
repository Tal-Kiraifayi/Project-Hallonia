package dev.hallonia.spike.core;

import java.util.List;

/**
 * A companion's body as its fight's rules see it ({@link Fight}): the mobs round it, and what it does with its hands.
 * Each platform's adapter answers it for its mannequin.
 *
 * @param <F> the platform's own {@link Foe}
 */
public interface FightingBody<F extends Foe> {
    /** Every mob whose box overlaps the body's box grown by this many blocks on every side, in any order. */
    List<F> mobsWithin(double blocks);

    Position at();

    /** Turns head and trunk this way, looking level. */
    void face(float yaw);

    /** Raises what blocks in its off hand; nothing with no such item there, or while it uses an item already. */
    void raiseShield();

    /** Lowers it again; nothing if it is not raised. */
    void lowerShield();

    /** The swing of the main hand that others see. */
    void swing();

    /** What one hit with the item in its main hand deals before armour. */
    double attackDamage();

    /** For a companion that was given no part in fights: it sees nobody, so it never turns on anyone. */
    static <F extends Foe> FightingBody<F> seeingNobody() {
        return new FightingBody<>() {
            @Override
            public List<F> mobsWithin(double blocks) {
                return List.of();
            }

            /** Asked only of a body with an opponent. */
            @Override
            public Position at() {
                throw new IllegalStateException("A body that sees nobody fights nobody");
            }

            @Override
            public void face(float yaw) {
            }

            @Override
            public void raiseShield() {
            }

            @Override
            public void lowerShield() {
            }

            @Override
            public void swing() {
            }

            @Override
            public double attackDamage() {
                return 0.0;
            }
        };
    }
}
