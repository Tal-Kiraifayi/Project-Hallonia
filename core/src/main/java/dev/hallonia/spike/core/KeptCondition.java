package dev.hallonia.spike.core;

import java.util.List;
import java.util.OptionalDouble;

/**
 * What is stored of a companion beside its pack's slots, as Paper's record has it ({@link CompanionRecord}).
 *
 * @param beside what is the companion's and in no slot: a meal's piece, or what was left of one and found no room
 * @param health the health its next body starts at; empty: full
 */
public record KeptCondition<I>(List<I> beside, int food, double saturation, OptionalDouble health) {
    /** As a new companion is, and one that comes back after a death: fed, and at full health. */
    public static <I> KeptCondition<I> fed(List<I> beside) {
        return new KeptCondition<>(beside, HungerRules.MAX_FOOD, HungerRules.START_SATURATION, OptionalDouble.empty());
    }
}
