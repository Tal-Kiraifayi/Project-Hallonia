package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.KnownError;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The diary's words. Expectations: the owner's answer of 2027-01-01 ("Day 12: Ranger died at 120, 64, -310 by a
 * creeper, while mining iron."; "A settings switch turns places and words off."), and the Book of Life's design,
 * section 2 ("The same result of the same job in a row is one line with a count"). The lines are the core's own.
 */
class DiaryTest {
    private static final Instant DAY_12 = Instant.parse("2027-01-01T20:55:00.000Z");
    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 12, 21);
    private static final Snapshot.Place PLACE = new Snapshot.Place("world", 120, 64, -310);
    private static final Snapshot.Job MINING = new Snapshot.Job("gather iron", "mining iron", "3 of 8");

    private final Diary diary = new Diary("Ranger", FIRST_DAY, true);
    private final Diary bare = new Diary("Ranger", FIRST_DAY, false);

    private static Map<String, Object> line(LifeEvent event) {
        return DecisionLines.lifeEvent(DAY_12, "key", event).toMap();
    }

    private static Map<String, Object> jobEnded(EventDetail.ReasonCode code, String reason, String tally) {
        return line(LifeEvent.jobEnded(new EventDetail.GoalFinished("gather wood", code, reason, tally)));
    }

    private static Map<String, Object> request() {
        return Map.of("t", "2027-01-01T20:55:00.000Z", "line", "event_made", "kind", "request", "words",
                Map.of("text", "stay here", "from", "owner"));
    }

    private static String one(Diary diary, Map<String, Object> line) {
        List<String> told = diary.sentences(List.of(line));
        assertEquals(1, told.size());
        return told.getFirst();
    }

    @Test
    void aDeathIsToldInTheOwnersOwnExample() {
        Map<String, Object> died = line(LifeEvent.died(PLACE, "minecraft:explosion", "minecraft:creeper", MINING));
        assertEquals("Day 12: Ranger died at 120, 64, -310 by a creeper, while mining iron.", one(diary, died));
        assertEquals("Day 12: Ranger died by a creeper, while mining iron.", one(bare, died));
    }

    @ParameterizedTest
    @CsvSource({"minecraft:fall, ' from a fall'", "minecraft:lava, ' in lava'", "minecraft:starve, ' of hunger'",
            "minecraft:cactus, ' by cactus'", "other_plugin:acid_rain, ' by acid rain'", ", ''"})
    void aDeathByNobodyNamesItsCauseIfThereIsOne(String cause, String told) {
        assertEquals("Day 12: Ranger died" + told + ".", one(bare, line(LifeEvent.died(PLACE, cause, null, null))));
    }

    @Test
    void aReturnNamesItsPlaceUnlessPlacesAreOff() {
        Map<String, Object> returned = line(LifeEvent.returned(PLACE));
        assertEquals("Day 12: Ranger came back at 120, 64, -310.", one(diary, returned));
        assertEquals("Day 12: Ranger came back.", one(bare, returned));
    }

    @Test
    void aJobsEndHasTheWordsTheOwnerWasTold_andOnlyItsCodeWithWordsOff() {
        Map<String, Object> full = jobEnded(EventDetail.ReasonCode.PACK_FULL, "their pack is full",
                "They picked up 1 log.");
        assertEquals("Day 12: Ranger's job ended, gather wood: their pack is full. They picked up 1 log.",
                one(diary, full));
        assertEquals("Day 12: Ranger's job ended, gather wood: pack full.", one(bare, full));
        assertEquals("Day 12: Ranger's job ended, gather wood: count reached.",
                one(diary, jobEnded(EventDetail.ReasonCode.COUNT_REACHED, "", "")));
    }

    @Test
    void anErrorIsToldByItsCode() {
        assertEquals("Day 12: Ranger met an error: body-refused.",
                one(bare, line(LifeEvent.error(KnownError.BODY_REFUSED))));
    }

    @Test
    void whatTheOwnerAskedIsAnEntryOnlyWithWordsOn() {
        assertTrue(Diary.isEntry(request(), true));
        assertFalse(Diary.isEntry(request(), false));
        assertEquals("Day 12: you asked: \"stay here\"", one(diary, request()));
    }

    /** Requests are the only events of the AI's in a diary; what it was sent and ordered stays in the log. */
    @Test
    void otherLinesAreNoEntries() {
        assertFalse(Diary.isEntry(Map.of("line", "event_made", "kind", "timer"), true));
        assertFalse(Diary.isEntry(Map.of("line", "order_received"), true));
        assertTrue(Diary.isEntry(line(LifeEvent.returned(PLACE)), false));
    }

    @Test
    void theOldestIsToldFirst_andTheSameInARowIsOneWithACount() {
        Map<String, Object> full = jobEnded(EventDetail.ReasonCode.PACK_FULL, "", "");
        Map<String, Object> back = line(LifeEvent.returned(PLACE));
        assertEquals(List.of("Day 12: Ranger came back.",
                "Day 12: Ranger's job ended, gather wood: pack full. (3 times)", "Day 12: Ranger came back."),
                bare.sentences(List.of(back, full, full, full, back)));
    }

    private static Map<String, Object> diedAt(int x, String by) {
        return line(LifeEvent.died(new Snapshot.Place("world", x, 64, 0), "minecraft:mob_attack", by, MINING));
    }

    /** The newest first, as the log is read: each death at another place, each return at the same bed. */
    private static List<Map<String, Object>> deathsAndReturns(int times) {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (int x = times; x >= 1; x--) {
            lines.add(line(LifeEvent.returned(PLACE)));
            lines.add(diedAt(x, "minecraft:zombie"));
        }
        return lines;
    }

    /** One that dies again and again at the same job does not fill the book (Proposed): the pair has a count. */
    @Test
    void theSameDeathAndReturnInARowAreTwoSentencesWithACount() {
        assertEquals(List.of("Day 12: Ranger died at 1, 64, 0 by a zombie, while mining iron.",
                "Day 12: Ranger came back at 120, 64, -310."), diary.sentences(deathsAndReturns(1)));
        assertEquals(List.of(
                "Day 12: Ranger died at 5, 64, 0 by a zombie, while mining iron. (5 times, the last one there)",
                "Day 12: Ranger came back at 120, 64, -310. (5 times)"), diary.sentences(deathsAndReturns(5)));
        assertEquals(List.of("Day 12: Ranger died by a zombie, while mining iron. (5 times)",
                "Day 12: Ranger came back. (5 times)"), bare.sentences(deathsAndReturns(5)));
    }

    @Test
    void aDeathByAnotherKindIsAnEntryOfItsOwn_andSoIsTheOneItHasNotComeBackFrom() {
        List<Map<String, Object>> lines = new ArrayList<>(deathsAndReturns(2));
        lines.addFirst(diedAt(9, "minecraft:skeleton"));
        assertEquals(List.of("Day 12: Ranger died by a zombie, while mining iron. (2 times)",
                "Day 12: Ranger came back. (2 times)", "Day 12: Ranger died by a skeleton, while mining iron."),
                bare.sentences(lines));
    }

    /** Ten sentences at most; the log is read on while there may be more to count, and not without end. */
    @Test
    void theNewestTenAreTold_andTheLogIsReadUntilTheirCountsAreWhole() {
        List<Map<String, Object>> lines = new ArrayList<>(deathsAndReturns(20));
        assertFalse(diary.isEnough(lines), "two sentences");
        for (int job = 1; job <= Diary.NEWEST_TOLD - 2; job++) {
            lines.addFirst(jobEnded(EventDetail.ReasonCode.OTHER, "job " + job, ""));
        }
        assertFalse(diary.isEnough(lines), "ten sentences, and the oldest may have more to count");
        lines.add(jobEnded(EventDetail.ReasonCode.OTHER, "an older job", ""));
        assertTrue(diary.isEnough(lines), "eleven sentences");
        List<String> told = diary.sentences(lines);
        assertEquals(Diary.NEWEST_TOLD, told.size());
        assertEquals("Day 12: Ranger died at 20, 64, 0 by a zombie, while mining iron. (20 times, the last one there)",
                told.getFirst());
        assertFalse(diary.isEnough(deathsAndReturns(Diary.MOST_READ / 2 - 1)));
        assertTrue(diary.isEnough(deathsAndReturns(Diary.MOST_READ / 2)));
    }

    @Test
    void theFirstDayIsDayOne() {
        assertEquals("Day 1: Ranger came back.",
                one(new Diary("Ranger", LocalDate.of(2027, 1, 1), false), line(LifeEvent.returned(PLACE))));
    }
}
