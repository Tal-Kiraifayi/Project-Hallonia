package dev.hallonia.spike.paper.owner;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.junit.jupiter.api.Test;

/** The lines a recording owner writes down, against an owner that keeps every line it is told. */
class RecordingOwnerTest {
    /**
     * RecordingOwner.java:30, "Runs the work, writing down every line the owner is told meanwhile", :14, "the lines
     * told while it ran, in the order sent", and :9-10,
     * "the lines the owner was told while it was applied". Catches a line told outside a recording leaking into it,
     * a line dropped from the owner underneath, and a repeat removed.
     */
    @Test
    void aRecordingKeepsOnlyTheLinesToldWhileItRunsInOrderAndTheOwnerStillHearsAll() {
        List<String> heard = new ArrayList<>();
        RecordingOwner owner = new RecordingOwner(new KeptLinesOwner(heard));

        owner.tell("before");
        RecordingOwner.Recorded<Integer> first = owner.recording(() -> {
            owner.tell("B");
            owner.tell("A");
            owner.tell("B");
            return 42;
        });
        owner.tell("after");
        RecordingOwner.Recorded<String> second = owner.recording(() -> "quiet");

        assertEquals(Integer.valueOf(42), first.result());
        assertEquals(List.of("B", "A", "B"), first.told());
        assertEquals("quiet", second.result());
        assertEquals(List.of(), second.told());
        assertEquals(List.of("before", "B", "A", "B", "after"), heard);
    }

    /** An owner with no world whose chat lines are kept. */
    private record KeptLinesOwner(List<String> told) implements Owner {
        @Override
        public Location location() {
            return new Location(null, 0, 100, 0);
        }

        @Override
        public boolean isSleeping() {
            return false;
        }

        @Override
        public boolean isSneaking() {
            return false;
        }

        @Override
        public boolean isDead() {
            return false;
        }

        @Override
        public Optional<RespawnPoint> respawnPoint() {
            return Optional.empty();
        }

        @Override
        public boolean hasId(UUID entityId) {
            return false;
        }

        @Override
        public boolean isTargetOf(Mob mob) {
            return false;
        }

        @Override
        public dev.hallonia.spike.paper.owner.ProtectedPlaces protectedPlaces() {
            return dev.hallonia.spike.paper.ScriptedPlaces.OPEN;
        }

        @Override
        public void tell(String message) {
            told.add(message);
        }
    }
}
