package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the stored-record page, section 5 (one item cannot be read) and section 10.2 (what was read this time
 * leaves {@code unread}, or it would be there twice). An item is a word, and its bytes are the word's.
 */
class RestoredTest {
    private static final int BESIDE = CompanionRecord.BESIDE;

    private static byte[] bytes(String item) {
        return item.getBytes(StandardCharsets.UTF_8);
    }

    private static CompanionRecord.Unread unread(int slot, String item) {
        return new CompanionRecord.Unread(slot, bytes(item));
    }

    private static CompanionRecord stored(Map<Integer, byte[]> slots, List<byte[]> beside,
            List<CompanionRecord.Unread> unread) {
        return new CompanionRecord(slots, beside, unread, 20, 5.0, OptionalDouble.empty());
    }

    /** Restores on a server that can read all but these items. */
    private static Restored<String> restore(CompanionRecord record, String... unknown) {
        Set<String> cannotRead = Set.of(unknown);
        return Restored.of(record, raw -> Optional.of(new String(raw, StandardCharsets.UTF_8))
                .filter(item -> !cannotRead.contains(item)));
    }

    @Test
    void anEmptyRecordComesToAnEmptyPack() {
        assertEquals(new Restored<String>(Map.of(), List.of(), List.of()),
                restore(stored(Map.of(), List.of(), List.of())));
    }

    @Test
    void whatCanBeReadGoesBackWhereItWas() {
        assertEquals(new Restored<>(Map.of(0, "sword", 41, "helmet"), List.of("bread"), List.of()),
                restore(stored(Map.of(0, bytes("sword"), 41, bytes("helmet")), List.of(bytes("bread")), List.of())));
    }

    @Test
    void whatCannotBeReadKeepsItsBytesAndItsPlaceAndTheRestLoads() {
        assertEquals(new Restored<>(Map.of(0, "sword"), List.of("bread"),
                        List.of(unread(3, "ruby"), unread(BESIDE, "opal"))),
                restore(stored(Map.of(0, bytes("sword"), 3, bytes("ruby")), List.of(bytes("bread"), bytes("opal")),
                        List.of()), "ruby", "opal"));
    }

    @Test
    void anItemReadAtLastLeavesUnreadAndGoesToItsFreeSlot() {
        assertEquals(new Restored<>(Map.of(3, "ruby"), List.of(), List.of()),
                restore(stored(Map.of(), List.of(), List.of(unread(3, "ruby")))));
    }

    @Test
    void anItemReadAtLastGoesBesideIfItsSlotIsTaken() {
        assertEquals(new Restored<>(Map.of(3, "sword"), List.of("ruby"), List.of()),
                restore(stored(Map.of(3, bytes("sword")), List.of(), List.of(unread(3, "ruby")))));
    }

    @Test
    void anItemReadAtLastThatCameFromBesideGoesBeside() {
        assertEquals(new Restored<>(Map.of(), List.of("opal"), List.of()),
                restore(stored(Map.of(), List.of(), List.of(unread(BESIDE, "opal")))));
    }

    @Test
    void ofTwoReadAtLastForOneSlotEachIsThereOnce() {
        assertEquals(new Restored<>(Map.of(3, "ruby"), List.of("opal"), List.of()),
                restore(stored(Map.of(), List.of(), List.of(unread(3, "ruby"), unread(3, "opal")))));
    }

    @Test
    void whatStaysUnreadStaysAsItWasBesideOneThatIsRead() {
        assertEquals(new Restored<>(Map.of(3, "ruby"), List.of(), List.of(unread(5, "opal"))),
                restore(stored(Map.of(), List.of(), List.of(unread(3, "ruby"), unread(5, "opal"))), "opal"));
    }

    @Test
    void aSecondRestoreOfTheSameRecordIsTheSamePack() {
        CompanionRecord record = stored(Map.of(3, bytes("sword")), List.of(bytes("bread")), List.of(unread(3, "ruby")));
        assertEquals(restore(record), restore(record));
    }

    @Test
    void aThrowWhileDecodingGoesOnToTheCaller() {
        CompanionRecord record = stored(Map.of(0, bytes("sword")), List.of(), List.of());
        assertThrows(IllegalArgumentException.class, () -> Restored.of(record, raw -> {
            throw new IllegalArgumentException("a fault, not an unknown item");
        }));
    }
}
