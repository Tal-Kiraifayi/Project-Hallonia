package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.loop.TypedWords;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Every word a player can type after {@code /companion} is on one of the loop contract's two lists (section 6,
 * "Versions"): it raises the companion's version, or it does not. A new word fails this test until it is put on one.
 */
class TypedWordsTest {
    @Test
    void everyTypedWordIsOnOneOfTheTwoLists() {
        List<String> onNeither = CompanionCommand.words().stream()
                .filter(word -> !TypedWords.RAISE_THE_VERSION.contains(word) && !TypedWords.LEAVE_THE_VERSION.contains(word))
                .toList();
        assertTrue(onNeither.isEmpty(), "typed words on neither list: " + onNeither);
    }

    @Test
    void theCommandKnowsTheWordsThatRaiseTheVersion() {
        assertTrue(CompanionCommand.words().containsAll(TypedWords.RAISE_THE_VERSION),
                "a word that raises the version is not a word of the command: " + TypedWords.RAISE_THE_VERSION);
    }
}
