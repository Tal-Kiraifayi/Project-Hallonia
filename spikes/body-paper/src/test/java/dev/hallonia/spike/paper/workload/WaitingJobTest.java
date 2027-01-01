package dev.hallonia.spike.paper.workload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.owner.RespawnPoint;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.junit.jupiter.api.Test;

/** Where a job set aside waits, whether its owner is near, and the owner's one hearing of it. Places have no world. */
class WaitingJobTest {
    /**
     * WaitingJob.java:6, "the place of the piece of work it left half done, or else where the companion stood", and :8,
     * "within the companion's search range of its owner". Catches the set-aside place winning over the part done's.
     */
    @Test
    void aJobWaitsWhereItsPartDoneIsNotWhereItWasSetAside() {
        Owner owner = new StandingOwner(at(0));

        WaitingJob partFar = new WaitingJob(errand(at(17)), at(1));
        assertEquals(17.0, partFar.place().getX(), 0.0);
        assertFalse(partFar.isNear(owner));

        WaitingJob partNear = new WaitingJob(errand(at(1)), at(17));
        assertEquals(1.0, partNear.place().getX(), 0.0);
        assertTrue(partNear.isNear(owner));
    }

    /**
     * WaitingJob.java:6-8 as above, with spikes/body-paper/README.md:933, "within 16 blocks of you; of one further off
     * it tells you where it is", and WorkArea.java:13, SEARCH_RANGE 16.0. Exactly 16 is read as within, since the
     * README sets "within 16" against "further off". Catches a job that follows the Location it was given, and a range
     * that is wider than 16.
     */
    @Test
    void aJobWithNoPartDoneKeepsItsOwnCopyOfWhereItWasSetAsideAndIsNearWithin16Blocks() {
        Owner owner = new StandingOwner(at(0));
        Location given = at(16);
        WaitingJob job = new WaitingJob(errand(null), given);

        given.setX(17);

        assertEquals(16.0, job.place().getX(), 0.0);
        assertTrue(job.isNear(owner));
        assertFalse(new WaitingJob(errand(null), at(16.25)).isNear(owner));
    }

    /**
     * WaitingJob.java:34, "The owner hears once of each job that waits out of range", so the mark belongs to one job.
     * Catches a mark shared by all jobs. It proves the per-job state only, not the telling.
     */
    @Test
    void theToldMarkIsPerJob() {
        WaitingJob marked = new WaitingJob(errand(null), at(0));
        WaitingJob other = new WaitingJob(errand(null), at(0));
        assertFalse(marked.ownerToldWhereItWaits());
        assertFalse(other.ownerToldWhereItWaits());

        marked.noteOwnerToldWhereItWaits();
        marked.noteOwnerToldWhereItWaits();

        assertTrue(marked.ownerToldWhereItWaits());
        assertFalse(other.ownerToldWhereItWaits());
    }

    private static Location at(double x) {
        return new Location(null, x, 64, 5);
    }

    /** A stand-in errand with the piece part done at the given place, or none if that is null. */
    private static Errand errand(Location partDonePlace) {
        Errand.PartDone part = partDonePlace == null
                ? null
                : new Errand.PartDone("an oak", "is part cut", partDonePlace);
        return new Errand() {
            @Override
            public String name() {
                return "gather wood";
            }

            @Override
            public Optional<PartDone> partDone() {
                return Optional.ofNullable(part);
            }

            @Override
            public String orderWord() {
                return "gather";
            }

            @Override
            public boolean tick(Worker worker) {
                return false;
            }

            @Override
            public ErrandEnding ending() {
                return new ErrandEnding(EventDetail.ReasonCode.COUNT_REACHED, "", "");
            }
        };
    }

    /** An owner standing at one place with no world. */
    private record StandingOwner(Location place) implements Owner {
        @Override
        public Location location() {
            return place;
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
        }
    }
}
