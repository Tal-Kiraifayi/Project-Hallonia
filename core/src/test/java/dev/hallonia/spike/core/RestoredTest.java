package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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

    private static void assertComesTo(Map<Integer, String> slots, List<String> beside,
            List<CompanionRecord.Unread> unread, Restored<String> restored) {
        assertEquals(slots, restored.slots());
        assertEquals(beside, restored.beside());
        assertEquals(unread, restored.unread());
    }

    @Test
    void anEmptyRecordComesToAnEmptyPack() {
        assertComesTo(Map.of(), List.of(), List.of(),
                restore(stored(Map.of(), List.of(), List.of())));
    }

    @Test
    void whatCanBeReadGoesBackWhereItWas() {
        assertComesTo(Map.of(0, "sword", 41, "helmet"), List.of("bread"), List.of(),
                restore(stored(Map.of(0, bytes("sword"), 41, bytes("helmet")), List.of(bytes("bread")), List.of())));
    }

    @Test
    void whatCannotBeReadKeepsItsBytesAndItsPlaceAndTheRestLoads() {
        assertComesTo(Map.of(0, "sword"), List.of("bread"),
                List.of(unread(3, "ruby"), unread(BESIDE, "opal")),
                restore(stored(Map.of(0, bytes("sword"), 3, bytes("ruby")), List.of(bytes("bread"), bytes("opal")),
                        List.of()), "ruby", "opal"));
    }

    @Test
    void anItemReadAtLastLeavesUnreadAndGoesToItsFreeSlot() {
        assertComesTo(Map.of(3, "ruby"), List.of(), List.of(),
                restore(stored(Map.of(), List.of(), List.of(unread(3, "ruby")))));
    }

    @Test
    void anItemReadAtLastGoesBesideIfItsSlotIsTaken() {
        assertComesTo(Map.of(3, "sword"), List.of("ruby"), List.of(),
                restore(stored(Map.of(3, bytes("sword")), List.of(), List.of(unread(3, "ruby")))));
    }

    @Test
    void anItemReadAtLastThatCameFromBesideGoesBeside() {
        assertComesTo(Map.of(), List.of("opal"), List.of(),
                restore(stored(Map.of(), List.of(), List.of(unread(BESIDE, "opal")))));
    }

    @Test
    void ofTwoReadAtLastForOneSlotEachIsThereOnce() {
        assertComesTo(Map.of(3, "ruby"), List.of("opal"), List.of(),
                restore(stored(Map.of(), List.of(), List.of(unread(3, "ruby"), unread(3, "opal")))));
    }

    @Test
    void whatStaysUnreadStaysAsItWasBesideOneThatIsRead() {
        assertComesTo(Map.of(3, "ruby"), List.of(), List.of(unread(5, "opal")),
                restore(stored(Map.of(), List.of(), List.of(unread(3, "ruby"), unread(5, "opal"))), "opal"));
    }

    /**
     * Fails if a piece that was read stays unread too (an {@code unread.add} outside its "cannot be read" branch), and
     * without the {@code beside.add(item)} for a slot that is taken.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "sword", "bread", "ruby", "opal", "sword bread", "ruby opal", "sword bread ruby opal"})
    void eachPieceIsReadOrUnreadAndNeverBoth(String unknown) {
        CompanionRecord record = stored(Map.of(3, bytes("sword")), List.of(bytes("bread")),
                List.of(unread(3, "ruby"), unread(BESIDE, "opal")));
        Set<String> cannotRead = unknown.isEmpty() ? Set.of() : Set.of(unknown.split(" "));
        Restored<String> restored = restore(record, cannotRead.toArray(String[]::new));

        List<String> read = new ArrayList<>(restored.slots().values());
        read.addAll(restored.beside());
        List<String> stillUnread = restored.unread().stream()
                .map(each -> new String(each.bytes(), StandardCharsets.UTF_8)).toList();
        List<String> all = List.of("bread", "opal", "ruby", "sword");
        assertEquals(all.stream().filter(item -> !cannotRead.contains(item)).toList(), read.stream().sorted().toList());
        assertEquals(all.stream().filter(cannotRead::contains).toList(), stillUnread.stream().sorted().toList());
    }

    /** Fails without a {@code clone()} in {@code Restored.of}, each of the three for its own piece. */
    @Test
    void aDecoderThatChangesWhatItGetsChangesNothingThatIsKept() {
        CompanionRecord record = stored(Map.of(3, bytes("sword")), List.of(bytes("bread")), List.of(unread(5, "ruby")));
        Restored<String> restored = Restored.of(record, raw -> {
            Arrays.fill(raw, (byte) 0);
            return Optional.empty();
        });
        assertComesTo(Map.of(), List.of(), List.of(unread(3, "sword"), unread(BESIDE, "bread"), unread(5, "ruby")),
                restored);
    }

    @Test
    void aThrowWhileDecodingGoesOnToTheCaller() {
        CompanionRecord record = stored(Map.of(0, bytes("sword")), List.of(), List.of());
        assertThrows(IllegalArgumentException.class, () -> Restored.of(record, raw -> {
            throw new IllegalArgumentException("a fault, not an unknown item");
        }));
    }
}
