package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Expected values from the table of side effects in docs/design/normal-start.md. */
class TestWordsTest {
    @ParameterizedTest
    @ValueSource(strings = {"kit", "fresh", "mob", "swing", "pose", "POSE"})
    void aTestWordIsOneWhateverFollows(String word) {
        assertTrue(TestWords.isTest(List.of(word)));
        assertTrue(TestWords.isTest(List.of(word, "zombie")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"follow", "hold", "come", "skin", "pack", "trade", "backlog", "resume", "drop", "ask",
            "book", "craft", "smelt", "gather", "Follow"})
    void aPlayersWordIsNone(String word) {
        assertFalse(TestWords.isTest(List.of(word)));
        assertFalse(TestWords.isTest(List.of(word, "pose")));
    }

    /** A word somebody adds later is an operator's until it is put on the players' list. */
    @Test
    void aWordOnNoListIsATestWordAndIsRefused() {
        assertTrue(TestWords.isTest(List.of("madeup")));
        assertEquals(Optional.of("Only an operator can use /companion madeup: it is a test command."),
                TestWords.refusal(List.of("madeup", "now")));
    }

    @Test
    void nothingTypedIsNone() {
        assertFalse(TestWords.isTest(List.of()));
        assertEquals(Optional.empty(), TestWords.refusal(List.of()));
    }

    /** Reading the hunger is a player's; setting it, or making food out of nothing, is a test. */
    @Test
    void hungerIsATestWordOnlyWithMoreWords() {
        assertFalse(TestWords.isTest(List.of("hunger")));
        assertTrue(TestWords.isTest(List.of("hunger", "20")));
        assertTrue(TestWords.isTest(List.of("Hunger", "give", "golden_apple", "64")));
    }

    @Test
    void theRefusalNamesTheWord() {
        assertEquals(Optional.of("Only an operator can use /companion pose: it is a test command."),
                TestWords.refusal(List.of("Pose", "sneaking")));
        assertEquals(Optional.of("Only an operator can use /companion swing: it is a test command."),
                TestWords.refusal(List.of("swing")));
        assertEquals(Optional.of("Only an operator can set hunger or give food: it is a test command."),
                TestWords.refusal(List.of("hunger", "give", "bread")));
    }

    /** These three have a refusal of their own, which players have in the demo too. */
    @ParameterizedTest
    @ValueSource(strings = {"kit", "fresh", "mob"})
    void aWordThatIsRefusedWhereItIsCarriedOutHasNoSecondRefusal(String word) {
        assertEquals(Optional.empty(), TestWords.refusal(List.of(word)));
    }

    @Test
    void aPlayersWordIsNotRefused() {
        assertEquals(Optional.empty(), TestWords.refusal(List.of("hunger")));
        assertEquals(Optional.empty(), TestWords.refusal(List.of("follow")));
    }
}
