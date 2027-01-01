package dev.hallonia.spike.core;

import java.util.Optional;

/** What the items a companion may eat are, by the game's own data; each platform's adapter answers. */
public interface Foods<I> {
    /** Food points the game's data gives this food. */
    int nutrition(I food);

    float saturation(I food);

    /** A food a player may eat on a full food level, and that gives status effects: a golden apple. */
    boolean isMedicine(I food);

    /** A new item of what the game leaves of it once it is eaten (a stew's bowl); empty if nothing. */
    Optional<I> remainderOf(I food);

    /** Its name in the log. */
    String name(I item);

    I copyOf(I item);
}
