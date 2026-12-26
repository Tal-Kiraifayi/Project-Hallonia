package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReleaseTest {
    @Test
    void theChunksAreLetGoAlsoWhenTheCleanupThrows() {
        List<String> ran = new ArrayList<>();
        IllegalStateException thrown = new IllegalStateException("remove");
        Release release = new Release();

        var result = release.once(() -> {
            throw thrown;
        }, () -> ran.add("unforce"));

        assertEquals(List.of("unforce"), ran);
        assertSame(thrown, result.orElseThrow());
    }

    @Test
    void aSecondThrowIsAddedToTheFirstAndTheStepsRunOnlyOnce() {
        List<String> ran = new ArrayList<>();
        Release release = new Release();
        IllegalStateException first = new IllegalStateException("one");

        var result = release.once(() -> {
            throw first;
        }, () -> {
            throw new IllegalStateException("two");
        });
        var again = release.once(() -> ran.add("again"));

        assertEquals(1, result.orElseThrow().getSuppressed().length);
        assertTrue(again.isEmpty());
        assertTrue(ran.isEmpty());
        assertTrue(release.isDone());
    }

    @Test
    void aSlotThatThrewDoesNotStopAnotherSlotsRelease() {
        List<String> ran = new ArrayList<>();
        Release failing = new Release();
        Release other = new Release();

        failing.once(() -> {
            throw new IllegalStateException("remove");
        });
        var otherResult = other.once(() -> ran.add("other cleanup"), () -> ran.add("other unforce"));

        assertTrue(otherResult.isEmpty());
        assertEquals(List.of("other cleanup", "other unforce"), ran);
    }

    @Test
    void theSameInstanceThrownTwiceIsNotAddedToItself() {
        IllegalStateException same = new IllegalStateException("same");

        var result = new Release().once(() -> {
            throw same;
        }, () -> {
            throw same;
        });

        assertSame(same, result.orElseThrow());
        assertEquals(0, same.getSuppressed().length);
    }
}
