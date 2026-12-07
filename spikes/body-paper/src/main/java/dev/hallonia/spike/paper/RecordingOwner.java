package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.bukkit.entity.Mob;

/**
 * A companion's owner, as every part of the companion sees it, which can also write down the chat lines it is told
 * while some work runs (a decorator over {@link Owner}). An order's answer gives the lines the owner was told while it
 * was applied (loop contract, section 3, {@code said_to_owner}); the order is applied on the main server thread in one
 * go, so no line told by anything else comes in between.
 */
final class RecordingOwner implements Owner {
    /** What the work returned, and the lines told while it ran, in the order sent. */
    record Recorded<T>(T result, List<String> told) {
    }

    private final Owner owner;
    private List<String> recording;

    RecordingOwner(Owner owner) {
        this.owner = owner;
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
        owner.tell(message);
    }

    @Override
    public Location location() {
        return owner.location();
    }

    @Override
    public boolean isSleeping() {
        return owner.isSleeping();
    }

    @Override
    public boolean isSneaking() {
        return owner.isSneaking();
    }

    @Override
    public boolean isDead() {
        return owner.isDead();
    }

    @Override
    public Optional<RespawnPoint> respawnPoint() {
        return owner.respawnPoint();
    }

    @Override
    public boolean hasId(UUID entityId) {
        return owner.hasId(entityId);
    }

    @Override
    public boolean isTargetOf(Mob mob) {
        return owner.isTargetOf(mob);
    }
}
