package dev.hallonia.spike.core;

import java.util.function.BooleanSupplier;

/** What a player's game mode lets them do to the world's blocks and items, as the game itself has it (26.3). */
public enum BuildMode {
    /** Survival and creative: the mode refuses nothing. */
    BUILDS,
    /** Adventure: uses blocks, but breaks and places only what the item in the hand says it may. */
    ONLY_WITH_ITS_ITEM,
    /** Spectator: looks on. */
    LOOKS_ON;

    /** Whether they may use a block, or take an item from the ground. */
    public boolean mayUse() {
        return this != LOOKS_ON;
    }

    /** Whether they may break or place a block. The item is asked only in the mode where it decides. */
    public boolean mayChange(BooleanSupplier itemAllowsIt) {
        return switch (this) {
            case BUILDS -> true;
            case ONLY_WITH_ITS_ITEM -> itemAllowsIt.getAsBoolean();
            case LOOKS_ON -> false;
        };
    }
}
