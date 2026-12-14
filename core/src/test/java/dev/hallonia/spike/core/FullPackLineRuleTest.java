package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the long line at most once in 30 minutes, the short line for each further full-pack ending in that
 * time; the 30 minutes count from the long line, and the short line does not move them (the owner, 2026-12-07: "This
 * verbose should be 1x every 30 mins. Each issue after will simply say, \"Aren't you gonna get that?\""; the Epic 0
 * design's decision 34, the loop contract's W4, section 11). The times are given, so no test waits.
 */
class FullPackLineRuleTest {
    private static final Instant START = Instant.parse("2026-12-07T12:00:00Z");

    @Test
    void longLineIntervalIsThirtyMinutes() {
        assertEquals(Duration.ofMinutes(30), FullPackLineRule.LONG_LINE_INTERVAL);
    }

    @Test
    void firstEndingTellsTheLongLine() {
        assertEquals(FullPackLines.LONG, new FullPackLineRule().recordEnding(START));
    }

    @Test
    void at29Minutes59SecondsTheShortLine() {
        assertEquals(List.of(FullPackLines.LONG, FullPackLines.SHORT), endingsAt("00:00", "29:59"));
    }

    @Test
    void at30MinutesTheLongLine() {
        assertEquals(List.of(FullPackLines.LONG, FullPackLines.LONG), endingsAt("00:00", "30:00"));
    }

    @Test
    void aSecondLongLineStartsTheCountAgain() {
        assertEquals(List.of(FullPackLines.LONG, FullPackLines.LONG, FullPackLines.SHORT, FullPackLines.LONG),
                endingsAt("00:00", "30:00", "59:59", "60:00"));
    }

    @Test
    void theShortLineDoesNotMoveTheCount() {
        assertEquals(List.of(FullPackLines.LONG, FullPackLines.SHORT, FullPackLines.SHORT, FullPackLines.LONG),
                endingsAt("00:00", "10:00", "29:59", "30:00"));
    }

    @Test
    void twoEndingsAtTheSameInstantTheSecondIsShort() {
        assertEquals(List.of(FullPackLines.LONG, FullPackLines.SHORT), endingsAt("10:00", "10:00"));
    }

    @Test
    void anEndingTimedBeforeTheLastLongLineIsShort() {
        assertEquals(List.of(FullPackLines.LONG, FullPackLines.SHORT), endingsAt("10:00", "09:00"));
    }

    /** The lines one rule answers for endings at these times, given as minutes and seconds after {@link #START}. */
    private static List<FullPackLines> endingsAt(String... times) {
        FullPackLineRule rule = new FullPackLineRule();
        return Stream.of(times).map(FullPackLineRuleTest::after).map(rule::recordEnding).toList();
    }

    private static Instant after(String minutesAndSeconds) {
        String[] parts = minutesAndSeconds.split(":");
        return START.plus(Duration.ofMinutes(Long.parseLong(parts[0])).plusSeconds(Long.parseLong(parts[1])));
    }
}
