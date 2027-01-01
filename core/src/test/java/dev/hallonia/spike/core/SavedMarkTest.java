package dev.hallonia.spike.core;

import static dev.hallonia.spike.core.NbtBytes.BYTE;
import static dev.hallonia.spike.core.NbtBytes.BYTE_ARRAY;
import static dev.hallonia.spike.core.NbtBytes.COMPOUND;
import static dev.hallonia.spike.core.NbtBytes.END;
import static dev.hallonia.spike.core.NbtBytes.INT;
import static dev.hallonia.spike.core.NbtBytes.INT_ARRAY;
import static dev.hallonia.spike.core.NbtBytes.LIST;
import static dev.hallonia.spike.core.NbtBytes.LONG_ARRAY;
import static dev.hallonia.spike.core.NbtBytes.SHORT;
import static dev.hallonia.spike.core.NbtBytes.STRING;
import static dev.hallonia.spike.core.NbtBytes.byteArray;
import static dev.hallonia.spike.core.NbtBytes.compound;
import static dev.hallonia.spike.core.NbtBytes.compoundPayload;
import static dev.hallonia.spike.core.NbtBytes.entry;
import static dev.hallonia.spike.core.NbtBytes.gzip;
import static dev.hallonia.spike.core.NbtBytes.int16;
import static dev.hallonia.spike.core.NbtBytes.int32;
import static dev.hallonia.spike.core.NbtBytes.intNumber;
import static dev.hallonia.spike.core.NbtBytes.join;
import static dev.hallonia.spike.core.NbtBytes.list;
import static dev.hallonia.spike.core.NbtBytes.longNumber;
import static dev.hallonia.spike.core.NbtBytes.nestedCompounds;
import static dev.hallonia.spike.core.NbtBytes.oneOfEachType;
import static dev.hallonia.spike.core.NbtBytes.root;
import static dev.hallonia.spike.core.NbtBytes.text;
import static dev.hallonia.spike.core.SavedMark.Result.FOUND;
import static dev.hallonia.spike.core.SavedMark.Result.NOT_FOUND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Expectations, from the tag format (ids 0 to 12, big-endian, a compound ends with 0, RFC 1952 for the gzip) and from
 * the design's section 10.6, "Found means": the mark is found only at root, BukkitValues, hallonia:companion, with
 * hallonia:mark a byte array of the 16 random bytes and hallonia:mark_try an int of the try, and only when the file is
 * read to its end without a fault. The keys and types are the class's Proposed form.
 */
class SavedMarkTest {
    private static final byte[] RANDOM = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16};
    private static final byte[] OTHER_RANDOM = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 17};
    private static final int ATTEMPT = 7;
    private static final Duration SOON = Duration.ofSeconds(10);

    private final SavedMark wanted = new SavedMark(RANDOM, ATTEMPT);

    enum Position { FIRST, MIDDLE, LAST }

    private static byte[] mark(byte[] random) {
        return byteArray("hallonia:mark", random);
    }

    private static byte[] attempt(int number) {
        return intNumber("hallonia:mark_try", number);
    }

    private static byte[] record(byte[]... entries) {
        return compound("hallonia:companion", entries);
    }

    private static byte[] rightRecord() {
        return record(mark(RANDOM), attempt(ATTEMPT));
    }

    private static byte[] player(byte[]... bukkitValues) {
        return root(compound("BukkitValues", bukkitValues));
    }

    private static byte[] goodPlayer() {
        return player(rightRecord());
    }

    private static byte[] arranged(Position position, String noise, byte[] path) {
        return switch (position) {
            case FIRST -> join(path, oneOfEachType(noise));
            case MIDDLE -> join(oneOfEachType(noise + "a"), path, oneOfEachType(noise + "b"));
            case LAST -> join(oneOfEachType(noise), path);
        };
    }

    private SavedMark.Result lookInTags(byte[] tags) {
        return lookInFile(gzip(tags));
    }

    private SavedMark.Result lookInFile(byte[] file) {
        return wanted.lookIn(new ByteArrayInputStream(file));
    }

    private static byte[] withoutLast(byte[] bytes, int removed) {
        return Arrays.copyOf(bytes, bytes.length - removed);
    }

    // ---- found

    @Test
    void theRightMarkAtItsPathIsFound() {
        assertEquals(FOUND, lookInTags(goodPlayer()));
    }

    @ParameterizedTest
    @EnumSource(Position.class)
    void foundWithEveryLevelOfThePathFirstMiddleOrLastAmongTagsOfAllTwelveTypes(Position position) {
        byte[] values = arranged(position, "v", join(mark(RANDOM), attempt(ATTEMPT)));
        byte[] record = arranged(position, "r", entry(COMPOUND, "hallonia:companion", compoundPayload(values)));
        byte[] bukkit = arranged(position, "b", entry(COMPOUND, "BukkitValues", compoundPayload(record)));
        assertEquals(FOUND, lookInTags(root(bukkit)));
    }

    @Test
    void foundWithTheNumberBeforeTheBytesAndWithTagsBetweenThem() {
        assertEquals(FOUND, lookInTags(player(record(attempt(ATTEMPT), mark(RANDOM)))));
        assertEquals(FOUND, lookInTags(player(record(mark(RANDOM), oneOfEachType("x"), attempt(ATTEMPT)))));
    }

    @Test
    void foundNextToAnotherRecordOfOursAndAnotherPluginsKeys() {
        byte[] shadow = compound("hallonia:companion_trial", mark(OTHER_RANDOM), attempt(1));
        byte[] other = compound("someone:else", mark(OTHER_RANDOM));
        assertEquals(FOUND, lookInTags(player(shadow, rightRecord(), other)));
    }

    @Test
    void foundWithAListOfOneHundredThousandEmptyCompoundsBeforeAndAfter() {
        byte[] hundredThousand = join(new byte[] {LIST}, int16(3), "big".getBytes(), new byte[] {COMPOUND},
                int32(100_000), new byte[100_000]);
        byte[] file = gzip(root(hundredThousand, compound("BukkitValues", hundredThousand, rightRecord()),
                hundredThousand));
        assertTimeout(SOON, () -> assertEquals(FOUND, lookInFile(file)));
    }

    @Test
    void foundWhenAnotherPartOfTheFileIsNestedAsDeepAsTheLimitAllows() {
        byte[] chain = nestedCompounds(SavedMark.MAX_DEPTH - 1);
        assertEquals(FOUND, lookInTags(root(chain, compound("BukkitValues", rightRecord()))));
    }

    @Test
    void theArrayIsCopiedSoLaterChangesToItDoNotMatter() {
        byte[] mine = RANDOM.clone();
        SavedMark mark = new SavedMark(mine, ATTEMPT);
        Arrays.fill(mine, (byte) 0);
        assertEquals(FOUND, mark.lookIn(new ByteArrayInputStream(gzip(goodPlayer()))));
    }

    // ---- the same bytes somewhere else

    @Test
    void theSameBytesInAnItemAreNotFound() {
        byte[] stack = compoundPayload(compound("components", compound("minecraft:custom_data",
                compound("PublicBukkitValues", rightRecord()))));
        byte[] stackWithBukkitValues = compoundPayload(compound("BukkitValues", rightRecord()));
        assertEquals(NOT_FOUND, lookInTags(root(list("Inventory", COMPOUND, stack, stackWithBukkitValues))));
    }

    @Test
    void theSameBytesInTheShadowsKeyAreNotFound() {
        assertEquals(NOT_FOUND,
                lookInTags(player(compound("hallonia:companion_trial", mark(RANDOM), attempt(ATTEMPT)))));
    }

    @Test
    void theSameBytesInAListInsideTheRecordAreNotFound() {
        byte[] row = compoundPayload(mark(RANDOM), attempt(ATTEMPT));
        assertEquals(NOT_FOUND, lookInTags(player(record(list("rows", COMPOUND, row)))));
    }

    @Test
    void theSameBytesOneLevelUpOrDownAreNotFound() {
        assertEquals(NOT_FOUND, lookInTags(player(mark(RANDOM), attempt(ATTEMPT))));
        assertEquals(NOT_FOUND, lookInTags(root(mark(RANDOM), attempt(ATTEMPT))));
        assertEquals(NOT_FOUND, lookInTags(root(rightRecord())));
        assertEquals(NOT_FOUND, lookInTags(player(record(compound("inner", mark(RANDOM), attempt(ATTEMPT))))));
    }

    @Test
    void theRightRecordUnderAnotherNameOrNamespaceIsNotFound() {
        assertEquals(NOT_FOUND, lookInTags(root(compound("PublicBukkitValues", rightRecord()))));
        assertEquals(NOT_FOUND, lookInTags(player(compound("hallonia:other", mark(RANDOM), attempt(ATTEMPT)))));
        assertEquals(NOT_FOUND, lookInTags(player(record(byteArray("mark", RANDOM), intNumber("mark_try", ATTEMPT)))));
    }

    // ---- the wrong values

    @Test
    void anOlderOrNewerNumberIsNotFound() {
        assertEquals(NOT_FOUND, lookInTags(player(record(mark(RANDOM), attempt(ATTEMPT - 1)))));
        assertEquals(NOT_FOUND, lookInTags(player(record(mark(RANDOM), attempt(ATTEMPT + 1)))));
    }

    @Test
    void otherRandomBytesAreNotFoundEvenWithOneByteOfDifference() {
        assertEquals(NOT_FOUND, lookInTags(player(record(mark(OTHER_RANDOM), attempt(ATTEMPT)))));
        byte[] firstDiffers = RANDOM.clone();
        firstDiffers[0] = 99;
        assertEquals(NOT_FOUND, lookInTags(player(record(mark(firstDiffers), attempt(ATTEMPT)))));
    }

    @Test
    void theRightBytesWithAnotherTagTypeAreNotFound() {
        byte[] asInts = entry(INT_ARRAY, "hallonia:mark", join(int32(4), int32(0x01020304), int32(0x05060708),
                int32(0x090A0B0C), int32(0x0D0E0F10)));
        byte[] asString = text("hallonia:mark", new String(RANDOM));
        byte[][] singles = new byte[RANDOM.length][];
        for (int each = 0; each < RANDOM.length; each++) {
            singles[each] = new byte[] {RANDOM[each]};
        }
        byte[] asByteList = list("hallonia:mark", BYTE, singles);
        for (byte[] wrongType : new byte[][] {asInts, asString, asByteList}) {
            assertEquals(NOT_FOUND, lookInTags(player(record(wrongType, attempt(ATTEMPT)))));
        }
    }

    @Test
    void theRightBytesWithAnotherLengthAreNotFound() {
        assertEquals(NOT_FOUND, lookInTags(player(record(mark(Arrays.copyOf(RANDOM, 15)), attempt(ATTEMPT)))));
        assertEquals(NOT_FOUND, lookInTags(player(record(mark(Arrays.copyOf(RANDOM, 17)), attempt(ATTEMPT)))));
        assertEquals(NOT_FOUND, lookInTags(player(record(mark(new byte[0]), attempt(ATTEMPT)))));
    }

    @Test
    void theRightNumberInAnotherTagTypeIsNotFound() {
        byte[][] wrongTypes = {
            longNumber("hallonia:mark_try", ATTEMPT),
            entry(SHORT, "hallonia:mark_try", int16(ATTEMPT)),
            entry(BYTE, "hallonia:mark_try", new byte[] {ATTEMPT}),
            text("hallonia:mark_try", "7")};
        for (byte[] wrongType : wrongTypes) {
            assertEquals(NOT_FOUND, lookInTags(player(record(mark(RANDOM), wrongType))));
        }
    }

    // ---- missing parts

    @Test
    void aMissingPartIsNotFound() {
        assertEquals(NOT_FOUND, lookInTags(player(record(attempt(ATTEMPT)))));
        assertEquals(NOT_FOUND, lookInTags(player(record(mark(RANDOM)))));
        assertEquals(NOT_FOUND, lookInTags(player(record())));
        assertEquals(NOT_FOUND, lookInTags(player()));
        assertEquals(NOT_FOUND, lookInTags(root()));
        assertEquals(NOT_FOUND, lookInTags(root(oneOfEachType("x"))));
    }

    @Test
    void aPartOfThePathThatIsNotACompoundIsNotFound() {
        assertEquals(NOT_FOUND, lookInTags(root(intNumber("BukkitValues", 1))));
        assertEquals(NOT_FOUND, lookInTags(root(list("BukkitValues", COMPOUND, compoundPayload(rightRecord())))));
        assertEquals(NOT_FOUND, lookInTags(player(intNumber("hallonia:companion", 1))));
        assertEquals(NOT_FOUND,
                lookInTags(player(list("hallonia:companion", COMPOUND, compoundPayload(mark(RANDOM), attempt(7))))));
    }

    // ---- a name on the path that stands twice

    @Test
    void aDuplicateOfEachNameOnThePathIsNotFoundEvenWhenEveryCopyIsRight() {
        assertEquals(NOT_FOUND, lookInTags(root(compound("BukkitValues", rightRecord()),
                compound("BukkitValues", rightRecord()))));
        assertEquals(NOT_FOUND, lookInTags(player(rightRecord(), rightRecord())));
        assertEquals(NOT_FOUND, lookInTags(player(record(mark(RANDOM), mark(RANDOM), attempt(ATTEMPT)))));
        assertEquals(NOT_FOUND, lookInTags(player(record(mark(RANDOM), attempt(ATTEMPT), attempt(ATTEMPT)))));
    }

    @Test
    void aDuplicateIsNotFoundWhateverItsOrderOrType() {
        assertEquals(NOT_FOUND, lookInTags(player(record(mark(OTHER_RANDOM), mark(RANDOM), attempt(ATTEMPT)))));
        assertEquals(NOT_FOUND, lookInTags(player(record(mark(RANDOM), attempt(ATTEMPT), attempt(ATTEMPT + 1)))));
        assertEquals(NOT_FOUND, lookInTags(player(record(mark(RANDOM), attempt(ATTEMPT), text("hallonia:mark", "")))));
    }

    // ---- nothing, or not a file of tags

    @Test
    void nothingAtAllIsNotFound() {
        assertEquals(NOT_FOUND, wanted.lookIn(null));
        assertEquals(NOT_FOUND, lookInFile(new byte[0]));
        assertEquals(NOT_FOUND, lookInTags(new byte[0]));
    }

    @Test
    void tagsThatAreNotPackedAreNotFound() {
        assertEquals(NOT_FOUND, lookInFile(goodPlayer()));
    }

    @Test
    void aRootThatIsNotACompoundIsNotFound() {
        byte[] listRoot = join(new byte[] {LIST}, int16(0), new byte[] {END}, int32(0));
        assertEquals(NOT_FOUND, lookInTags(listRoot));
    }

    @Test
    void aGzipHeaderWithAFileNameIsFound() {
        byte[] file = gzip(goodPlayer());
        byte[] header = Arrays.copyOf(file, 10);
        header[3] = 8;
        byte[] rest = Arrays.copyOfRange(file, 10, file.length);
        assertEquals(FOUND, lookInFile(join(header, "player.dat".getBytes(), new byte[] {0}, rest)));
    }

    // ---- bytes after the end

    @Test
    void bytesAfterTheRootTagInsideTheGzipAreNotFound() {
        assertEquals(NOT_FOUND, lookInTags(join(goodPlayer(), new byte[] {0})));
        assertEquals(NOT_FOUND, lookInTags(join(goodPlayer(), goodPlayer())));
    }

    @Test
    void bytesAfterASoundMemberThatAreNoGzipAreNotNoticedAndTheDataIsStillFound() {
        byte[] file = gzip(goodPlayer());
        assertEquals(FOUND, lookInFile(join(file, new byte[] {0})));
        assertEquals(FOUND, lookInFile(join(file, new byte[40])));
    }

    @Test
    void aSecondMemberThatHoldsDataAfterTheRootIsNotFound() {
        assertEquals(NOT_FOUND, lookInFile(join(gzip(goodPlayer()), gzip(goodPlayer()))));
        assertEquals(NOT_FOUND, lookInFile(join(gzip(goodPlayer()), gzip(new byte[] {0}))));
    }

    @Test
    void aRootSplitOverTwoValidMembersIsFoundBecauseTheJdkJoinsMembers() {
        byte[] tags = goodPlayer();
        int middle = tags.length / 2;
        byte[] file = join(gzip(Arrays.copyOf(tags, middle)), gzip(Arrays.copyOfRange(tags, middle, tags.length)));
        assertEquals(FOUND, lookInFile(file));
    }

    @Test
    void aWrongChecksumIsNotFound() {
        byte[] file = gzip(goodPlayer());
        for (int fromEnd = 5; fromEnd <= 8; fromEnd++) {
            assertEquals(NOT_FOUND, lookInFile(flipped(file, file.length - fromEnd)), "checksum byte -" + fromEnd);
        }
    }

    // ---- cut and damaged files

    @Test
    void aFileCutAtEveryBytePositionIsNotFound() {
        byte[] file = gzip(player(oneOfEachType("a"), rightRecord(), oneOfEachType("b")));
        assertEquals(FOUND, lookInFile(file));
        for (int cut = 0; cut < file.length; cut++) {
            assertEquals(NOT_FOUND, lookInFile(Arrays.copyOf(file, cut)), "a file cut after byte " + cut);
        }
    }

    @Test
    void tagsCutAtEveryBytePositionAndPackedWholeAreNotFound() {
        byte[] tags = player(oneOfEachType("a"), rightRecord(), oneOfEachType("b"));
        assertEquals(FOUND, lookInTags(tags));
        for (int cut = 0; cut < tags.length; cut++) {
            assertEquals(NOT_FOUND, lookInTags(Arrays.copyOf(tags, cut)), "tags cut after byte " + cut);
        }
    }

    @Test
    void aDamagedGzipIsNotFound() {
        byte[] file = gzip(player(oneOfEachType("a"), rightRecord()));
        for (int position = 0; position < 3; position++) {
            assertEquals(NOT_FOUND, lookInFile(flipped(file, position)), "header byte " + position);
        }
        assertEquals(NOT_FOUND, lookInFile(flipped(file, file.length / 2)), "a byte of the deflate data");
        for (int fromEnd = 1; fromEnd <= 8; fromEnd++) {
            assertEquals(NOT_FOUND, lookInFile(flipped(file, file.length - fromEnd)), "trailer byte -" + fromEnd);
        }
    }

    private static byte[] flipped(byte[] file, int position) {
        byte[] damaged = file.clone();
        damaged[position] ^= (byte) 0xFF;
        return damaged;
    }

    // ---- what the format does not allow

    @Test
    void aTagTypeNobodyKnowsIsNotFoundBeforeOrAfterThePath() {
        for (int unknown : new int[] {13, 99, 255}) {
            byte[] strange = join(new byte[] {(byte) unknown}, int16(1), new byte[] {'z'}, new byte[] {0, 0});
            assertEquals(NOT_FOUND, lookInTags(root(strange, compound("BukkitValues", rightRecord()))));
            assertEquals(NOT_FOUND, lookInTags(root(compound("BukkitValues", rightRecord()), strange)));
            assertEquals(NOT_FOUND, lookInTags(player(record(mark(RANDOM), attempt(ATTEMPT), strange))));
        }
    }

    @Test
    void aListOfAnUnknownTypeOrOfNothingThatIsNotEmptyIsNotFound() {
        byte[] unknownElements = entry(LIST, "x", join(new byte[] {13}, int32(1), new byte[] {0}));
        byte[] endElements = entry(LIST, "x", join(new byte[] {END}, int32(2)));
        assertEquals(NOT_FOUND, lookInTags(root(unknownElements, compound("BukkitValues", rightRecord()))));
        assertEquals(NOT_FOUND, lookInTags(root(endElements, compound("BukkitValues", rightRecord()))));
    }

    @Test
    void anEmptyListOfAnyKnownTypeIsSkipped() {
        byte[] empty = entry(LIST, "x", join(new byte[] {END}, int32(0)));
        byte[] emptyOfInts = entry(LIST, "y", join(new byte[] {INT}, int32(0)));
        assertEquals(FOUND, lookInTags(root(empty, emptyOfInts, compound("BukkitValues", rightRecord()))));
    }

    // ---- depth

    @Test
    void nestingOneDeeperThanTheLimitIsNotFound() {
        byte[] chain = nestedCompounds(SavedMark.MAX_DEPTH);
        assertEquals(NOT_FOUND, lookInTags(root(chain, compound("BukkitValues", rightRecord()))));
        assertEquals(NOT_FOUND, lookInTags(root(compound("BukkitValues", rightRecord()), chain)));
    }

    @Test
    void nestingOfOneHundredThousandCompoundsIsNotFoundAndDoesNotOverflowTheStack() {
        byte[] file = gzip(root(nestedCompounds(100_000), compound("BukkitValues", rightRecord())));
        assertTimeout(SOON, () -> assertEquals(NOT_FOUND, lookInFile(file)));
    }

    @Test
    void nestingOfOneHundredThousandListsIsNotFoundAndDoesNotOverflowTheStack() {
        ByteArrayOutputStream chain = new ByteArrayOutputStream();
        for (int each = 0; each < 100_000; each++) {
            chain.writeBytes(join(new byte[] {LIST}, int32(1)));
        }
        chain.writeBytes(join(new byte[] {END}, int32(0)));
        byte[] file = gzip(root(entry(LIST, "x", chain.toByteArray()), compound("BukkitValues", rightRecord())));
        assertTimeout(SOON, () -> assertEquals(NOT_FOUND, lookInFile(file)));
    }

    @Test
    void aByteArrayOfSixteenMebibytesIsNotFoundAndOneByteLessIsSkipped() {
        byte[] aLittleLess = entry(BYTE_ARRAY, "x", join(int32(16_777_215), new byte[16_777_215]));
        byte[] atTheBound = entry(BYTE_ARRAY, "x", join(int32(16_777_216), new byte[16_777_216]));
        assertTimeout(SOON, () -> {
            assertEquals(FOUND, lookInTags(root(aLittleLess, compound("BukkitValues", rightRecord()))));
            assertEquals(NOT_FOUND, lookInTags(root(atTheBound, compound("BukkitValues", rightRecord()))));
        });
    }

    @Test
    void everyListCountsForTheDepthEvenWhenItIsSkipped() {
        byte[] emptyList = entry(LIST, "l", join(new byte[] {END}, int32(0)));
        byte[] listOfInts = entry(LIST, "l", join(new byte[] {INT}, int32(1), int32(5)));
        for (byte[] skippable : new byte[][] {emptyList, listOfInts}) {
            byte[] atTheLimit = nestedAround(SavedMark.MAX_DEPTH - 2, skippable);
            byte[] oneTooDeep = nestedAround(SavedMark.MAX_DEPTH - 1, skippable);
            assertEquals(FOUND, lookInTags(root(atTheLimit, compound("BukkitValues", rightRecord()))));
            assertEquals(NOT_FOUND, lookInTags(root(oneTooDeep, compound("BukkitValues", rightRecord()))));
        }
    }

    /** {@code levels} nested compounds named "d", with the entry inside the innermost. */
    private static byte[] nestedAround(int levels, byte[] innerEntry) {
        ByteArrayOutputStream chain = new ByteArrayOutputStream();
        for (int each = 0; each < levels; each++) {
            chain.writeBytes(join(new byte[] {COMPOUND}, int16(1), new byte[] {'d'}));
        }
        chain.writeBytes(innerEntry);
        chain.writeBytes(new byte[levels]);
        return chain.toByteArray();
    }

    @Test
    void aSecondSpellingOfANameOnThePathIsADuplicate() {
        byte[] hWrittenAsTwoBytes = join(new byte[] {BYTE_ARRAY}, int16(14), new byte[] {(byte) 0xC1, (byte) 0xA8},
                "allonia:mark".getBytes(), int32(16), RANDOM);
        assertEquals(NOT_FOUND, lookInTags(player(record(mark(RANDOM), hWrittenAsTwoBytes, attempt(ATTEMPT)))));
    }

    @Test
    void aLoneContinuationByteInAStringAfterTheMarkIsNotFound() {
        byte[] badText = entry(STRING, "s", join(int16(1), new byte[] {(byte) 0x80}));
        assertEquals(NOT_FOUND, lookInTags(player(record(mark(RANDOM), attempt(ATTEMPT), badText))));
    }

    // ---- lengths that lie

    @Test
    void aNegativeLengthIsNotFoundForEveryKindOfLength() {
        for (byte[] hostile : hostileEntries(-1)) {
            assertEquals(NOT_FOUND, lookInTags(root(hostile, compound("BukkitValues", rightRecord()))));
        }
        assertEquals(NOT_FOUND, lookInTags(player(record(entry(BYTE_ARRAY, "hallonia:mark", int32(-1)),
                attempt(ATTEMPT)))));
    }

    @Test
    void aLengthOfIntegerMaxValueIsNotFoundWithoutAllocatingForIt() {
        for (byte[] hostile : hostileEntries(Integer.MAX_VALUE)) {
            byte[] file = gzip(root(hostile, compound("BukkitValues", rightRecord())));
            assertTimeout(SOON, () -> assertEquals(NOT_FOUND, lookInFile(file)));
        }
        byte[] onThePath = gzip(player(record(entry(BYTE_ARRAY, "hallonia:mark", int32(Integer.MAX_VALUE)),
                attempt(ATTEMPT))));
        assertTimeout(SOON, () -> assertEquals(NOT_FOUND, lookInFile(onThePath)));
    }

    /** One entry for each kind of length the format has, each carrying the length and no data. */
    private static byte[][] hostileEntries(int length) {
        return new byte[][] {
            entry(BYTE_ARRAY, "x", int32(length)),
            entry(INT_ARRAY, "x", int32(length)),
            entry(LONG_ARRAY, "x", int32(length)),
            entry(LIST, "x", join(new byte[] {INT}, int32(length))),
            entry(LIST, "x", join(new byte[] {BYTE}, int32(length))),
            entry(LIST, "x", join(new byte[] {STRING}, int32(length))),
            entry(LIST, "x", join(new byte[] {COMPOUND}, int32(length))),
            entry(LIST, "x", join(new byte[] {LIST}, int32(length))),
            entry(LIST, "x", join(new byte[] {END}, int32(length)))};
    }

    // ---- the thread and the stream

    @Test
    void aThreadThatWasInterruptedGetsNotFoundAndStaysInterrupted() {
        Thread.currentThread().interrupt();
        try {
            SavedMark.Result result = lookInTags(goodPlayer());
            assertTrue(Thread.currentThread().isInterrupted(), "the flag is left set");
            assertEquals(NOT_FOUND, result);
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void aStreamThatFailsPartWayIsNotFound() {
        byte[] file = gzip(goodPlayer());
        for (int goodBytes : new int[] {0, 1, 10, file.length - 1}) {
            assertEquals(NOT_FOUND, wanted.lookIn(new FailsAfter(file, goodBytes)), goodBytes + " good bytes");
        }
        assertEquals(FOUND, wanted.lookIn(new FailsAfter(file, file.length)));
    }

    @Test
    void aStreamThatWasClosedIsNotFound() throws IOException {
        InputStream stream = new FailsAfter(gzip(goodPlayer()), Integer.MAX_VALUE);
        stream.close();
        assertEquals(NOT_FOUND, wanted.lookIn(stream));
    }

    @Test
    void theCallersStreamIsLeftOpen() {
        FailsAfter stream = new FailsAfter(gzip(goodPlayer()), Integer.MAX_VALUE);
        wanted.lookIn(stream);
        assertFalse(stream.isClosed());
    }

    @Test
    void aRandomPartThatIsNotSixteenBytesIsTheCallersMistake() {
        assertThrows(IllegalArgumentException.class, () -> new SavedMark(new byte[15], 1));
        assertThrows(IllegalArgumentException.class, () -> new SavedMark(new byte[17], 1));
    }

    /** Gives the first bytes, then fails as a closed stream does. */
    private static final class FailsAfter extends InputStream {
        private final byte[] data;
        private final int goodBytes;
        private int position;
        private boolean closed;

        FailsAfter(byte[] data, int goodBytes) {
            this.data = data;
            this.goodBytes = goodBytes;
        }

        boolean isClosed() {
            return closed;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
        }

        @Override
        public int read(byte[] target, int offset, int length) throws IOException {
            if (closed || position >= goodBytes && position < data.length) {
                throw new IOException("Stream closed");
            }
            if (position >= data.length) {
                return -1;
            }
            int count = Math.min(length, Math.min(goodBytes, data.length) - position);
            System.arraycopy(data, position, target, offset, count);
            position += count;
            return count;
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
