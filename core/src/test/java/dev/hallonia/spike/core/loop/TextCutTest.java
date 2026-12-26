package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The cuts of {@link TextCut} at a character written as two Java characters (a surrogate pair): a cut text never
 * ends in half of one (loop contract, section 2; the rule is written in {@code TextCut}).
 */
class TextCutTest {
    /** U+1F600, written as two Java characters. */
    private static final String PAIR = "\uD83D\uDE00";

    /** Every high surrogate is followed by a low one, and no low surrogate stands alone. */
    private static void assertNoUnpairedSurrogate(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c)) {
                assertTrue(i + 1 < text.length() && Character.isLowSurrogate(text.charAt(i + 1)),
                        "high surrogate with no low one at " + i);
                i++;
            } else {
                assertFalse(Character.isLowSurrogate(c), "low surrogate standing alone at " + i);
            }
        }
    }

    @Test
    void aGameTextCutInsideACharacterWrittenAsTwoDropsThatCharacterWhole() {
        String text = "a".repeat(196) + PAIR + "aaa";
        assertEquals(201, text.length());
        String cut = TextCut.game(text, TextCut.GAME_TEXT);
        assertEquals("a".repeat(196) + "...", cut);
        assertTrue(cut.length() <= TextCut.GAME_TEXT);
        assertTrue(cut.endsWith("..."));
        assertNoUnpairedSurrogate(cut);
    }

    @Test
    void aGameTextCutRightAfterACharacterWrittenAsTwoKeepsItWhole() {
        String text = "a".repeat(195) + PAIR + "aaaa";
        assertEquals(201, text.length());
        String cut = TextCut.game(text, TextCut.GAME_TEXT);
        assertEquals("a".repeat(195) + PAIR + "...", cut);
        assertEquals(TextCut.GAME_TEXT, cut.length());
        assertTrue(cut.endsWith("..."));
        assertNoUnpairedSurrogate(cut);
    }

    @Test
    void aGameTextAtItsLimitThatEndsInACharacterWrittenAsTwoIsNotCut() {
        String text = "a".repeat(198) + PAIR;
        assertEquals(TextCut.GAME_TEXT, text.length());
        assertEquals(text, TextCut.game(text, TextCut.GAME_TEXT));
    }

    /** SnapshotTest already pins the person's split case; this is the case where the pair fits whole. */
    @Test
    void aPersonTextCutRightAfterACharacterWrittenAsTwoKeepsItWhole() {
        String text = "a".repeat(198) + PAIR + "aaa";
        assertEquals(203, text.length());
        String cut = TextCut.person(text, 200);
        assertEquals("a".repeat(198) + PAIR, cut);
        assertNoUnpairedSurrogate(cut);
    }
}
