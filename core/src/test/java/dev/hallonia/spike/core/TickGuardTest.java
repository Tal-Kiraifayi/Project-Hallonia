package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Expectations: TickGuard Javadoc and the demo_tick_guard check in DemoChecks (OneThrowsOthersTick). */
class TickGuardTest {
    private List<String> reports;
    private TickGuard<String> guard;

    @BeforeEach
    void guardThatRecordsReports() {
        reports = new ArrayList<>();
        guard = new TickGuard<>((key, trouble) -> reports.add(key + ": " + trouble.getMessage()));
    }

    private static void throwing(String message) {
        throw new IllegalStateException(message);
    }

    @Test
    void aTickThatThrowsDoesNotStopTheNextKeyTicking() {
        int[] secondTicked = new int[1];
        for (int i = 0; i < 3; i++) {
            guard.tick("first", () -> throwing("broken"));
            guard.tick("second", () -> secondTicked[0]++);
        }
        assertEquals(3, secondTicked[0]);
    }

    @Test
    void troubleIsReportedOnceWhileItLasts() {
        for (int i = 0; i < 3; i++) {
            guard.tick("first", () -> throwing("broken"));
        }
        assertEquals(List.of("first: broken"), reports);
    }

    @Test
    void troubleIsReportedAgainAfterACleanTick() {
        guard.tick("first", () -> throwing("broken"));
        guard.tick("first", () -> { });
        guard.tick("first", () -> throwing("broken again"));
        assertEquals(List.of("first: broken", "first: broken again"), reports);
    }

    @Test
    void aCleanTickReportsNothing() {
        guard.tick("first", () -> { });
        assertEquals(List.of(), reports);
    }

    @Test
    void aTickThatDoesNotThrowRuns() {
        int[] ticked = new int[1];
        guard.tick("first", () -> ticked[0]++);
        assertEquals(1, ticked[0]);
    }

    @Test
    void eachKeyHasItsOwnTroubleReportedOnce() {
        guard.tick("first", () -> throwing("one"));
        guard.tick("second", () -> throwing("two"));
        guard.tick("first", () -> throwing("one"));
        guard.tick("second", () -> throwing("two"));
        assertEquals(List.of("first: one", "second: two"), reports);
    }

    @Test
    void aCleanTickOfOneKeyDoesNotClearTheTroubleOfAnother() {
        guard.tick("first", () -> throwing("broken"));
        guard.tick("second", () -> { });
        guard.tick("first", () -> throwing("broken"));
        assertEquals(List.of("first: broken"), reports);
    }

    @Test
    void aForgottenKeyIsReportedAgainWithoutACleanTick() {
        guard.tick("first", () -> throwing("broken"));
        guard.forget("first");
        guard.tick("first", () -> throwing("broken"));
        assertEquals(List.of("first: broken", "first: broken"), reports);
    }

    @Test
    void forgettingAKeyThatNeverFailedChangesNothing() {
        guard.forget("never");
        guard.tick("never", () -> throwing("broken"));
        assertEquals(List.of("never: broken"), reports);
    }
}
