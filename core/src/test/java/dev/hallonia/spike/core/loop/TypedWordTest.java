package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * Pins the owner's typed order words as they were when held as strings in {@link TypedWords} and {@code Triage} (M5,
 * slice 1: no behaviour change), and ties {@link OrderWord} to them.
 */
class TypedWordTest {
    @Test
    void theTypedOrderWordsAreExactlyTheContractsListInTheirSpelling() {
        assertEquals(Set.of("follow", "hold", "gather", "resume", "craft", "smelt", "drop", "come"),
                Arrays.stream(TypedWord.values()).map(TypedWord::wire).collect(Collectors.toSet()));
        assertEquals(8, TypedWord.values().length);
    }

    @Test
    void theTypedWordsClassKnowsExactlyThoseWords() {
        assertEquals(Arrays.stream(TypedWord.values()).map(TypedWord::wire).collect(Collectors.toSet()),
                TypedWords.RAISE_THE_VERSION);
        for (TypedWord word : TypedWord.values()) {
            assertEquals(word.raisesTheVersionWhen(), TypedWords.RAISE_THE_VERSION_WHEN.get(word.wire()), word.wire());
            assertTrue(TypedWords.raiseTheVersion(word.wire()), word.wire());
        }
    }

    @Test
    void eachWordIsFoundByItsTextAsTypedAndNoOtherWayAndUnknownTextIsEmpty() {
        for (TypedWord word : TypedWord.values()) {
            assertEquals(Optional.of(word), TypedWord.of(word.wire()));
        }
        assertEquals(Optional.empty(), TypedWord.of("Follow"));
        assertEquals(Optional.empty(), TypedWord.of("dance"));
        assertEquals(Optional.empty(), TypedWord.of("fresh"));
        assertEquals(Optional.empty(), TypedWord.of("NO_CHANGE"));
        assertEquals(Optional.empty(), TypedWord.of(""));
    }

    @Test
    void theWordsThatLeaveTheVersionAreNotTypedOrderWords() {
        for (String other : TypedWords.LEAVE_THE_VERSION) {
            assertEquals(Optional.empty(), TypedWord.of(other), other);
        }
    }

    /**
     * The relation today: every {@link OrderWord} but {@code NO_CHANGE} is a typed order word with the same text (the
     * four the AI shares with the owner); {@code NO_CHANGE} is the AI's alone, and four typed words are outside the AI's
     * list.
     */
    @Test
    void theAIsOrderWordsAreTheTypedWordsItSharesAndNoChange() {
        Set<OrderWord> shared = Arrays.stream(OrderWord.values())
                .filter(word -> TypedWord.of(word.wire()).isPresent())
                .collect(Collectors.toSet());
        assertEquals(Set.of(OrderWord.FOLLOW, OrderWord.HOLD, OrderWord.GATHER, OrderWord.RESUME), shared);
        assertEquals(Optional.empty(), TypedWord.of(OrderWord.NO_CHANGE.wire()));
        assertEquals(Set.of(TypedWord.CRAFT, TypedWord.SMELT, TypedWord.DROP, TypedWord.COME),
                Arrays.stream(TypedWord.values())
                        .filter(word -> OrderWord.of(word.wire()).isEmpty())
                        .collect(Collectors.toSet()));
    }
}
