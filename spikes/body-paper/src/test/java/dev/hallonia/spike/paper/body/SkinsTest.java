package dev.hallonia.spike.paper.body;

import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/** The choice of a skin, where no profile is made: a choice refused needs no owner and no server. */
class SkinsTest {
    /**
     * Skins.java:33, "Returns null when the choice is neither "own", a built-in skin nor a valid player name". A
     * player's name has letters, digits and underscores only. Catches a choice with a space in it, one with a mark in
     * it and an empty one, each on its own, taken as a name to look up; the owner here is null, so a choice taken as
     * "own" throws.
     */
    @Test
    void aChoiceThatIsNoSkinAndNoPlayersNameIsRefused() {
        assertNull(Skins.choose("bad name", null));
        assertNull(Skins.choose("bad!", null));
        assertNull(Skins.choose("", null));
    }
}
