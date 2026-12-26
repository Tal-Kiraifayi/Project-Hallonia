package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Expectations: the coordinator's rule of 2026-12-26: said once, after the first checks pass; never for a refusal. */
class TakenOnAnnouncementTest {
    private final List<String> told = new ArrayList<>();
    private final TakenOnAnnouncement announcement = new TakenOnAnnouncement();

    @Test
    void saidOnceWhenTheChecksPass() {
        announcement.expect(() -> told.add("will craft"));
        announcement.checksPassed();
        assertEquals(List.of("will craft"), told);
    }

    @Test
    void silentWhenTheJobWasRefusedAtTheStart() {
        announcement.expect(() -> told.add("will craft"));
        assertEquals(List.of(), told);
    }

    @Test
    void silentOnASecondPassAsAfterAResumeOrAPause() {
        announcement.expect(() -> told.add("will craft"));
        announcement.checksPassed();
        announcement.checksPassed();
        assertEquals(List.of("will craft"), told);
    }

    @Test
    void silentWhenNothingWasExpectedAsForAQuietStart() {
        announcement.checksPassed();
        assertEquals(List.of(), told);
    }
}
