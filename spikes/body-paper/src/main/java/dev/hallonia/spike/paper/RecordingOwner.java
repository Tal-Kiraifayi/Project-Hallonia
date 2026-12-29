package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.lines.OwnerLines;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * A companion's owner, as every part of the companion sees it, which can also write down the chat lines it is told
 * while some work runs (a decorator over {@link Owner}). An order's answer gives the lines the owner was told while it
 * was applied (loop contract, section 3, {@code said_to_owner}); the order is applied on the main server thread in one
 * go, so no line told by anything else comes in between.
 */
final class RecordingOwner extends PassingOwner {
    /** What the work returned, and the lines told while it ran, in the order sent. */
    record Recorded<T>(T result, List<String> told) {
    }

    private final Owner owner;
    private List<String> recording;

    RecordingOwner(Owner owner) {
        this.owner = owner;
    }

    @Override
    Owner owner() {
        return owner;
    }

    /** Runs the work, writing down every line the owner is told meanwhile. Not to be nested. */
    <T> Recorded<T> recording(Supplier<T> work) {
        List<String> told = new ArrayList<>();
        recording = told;
        try {
            return new Recorded<>(work.get(), List.copyOf(told));
        } finally {
            recording = null;
        }
    }

    @Override
    public void tell(String message) {
        if (recording != null) {
            recording.add(message);
        }
        super.tell(message);
    }

    @Override
    public void tell(net.kyori.adventure.text.Component line) {
        if (recording != null) {
            recording.add(OwnerLines.flat(line));
        }
        super.tell(line);
    }
}
