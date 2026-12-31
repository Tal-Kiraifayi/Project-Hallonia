package dev.hallonia.spike.paper.workload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.Backlog;
import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.Triage;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.Outcome;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.owner.RespawnPoint;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.junit.jupiter.api.Test;

/**
 * A follow or hold that waits for the seed of a harvested plot, and what is asked after it (heuristic F2): carried out
 * once the seed is back, in the order given, each as if nothing had waited. Places have no world.
 */
class WorkloadTest {
    private final Listener owner = new Listener();
    private final Job crops = new Job("gather crops");
    private final List<String> said = new ArrayList<>();
    private final List<CompanionEvents.Event> eventsAsked = new ArrayList<>();
    private String order = "none yet";
    private boolean askingThrows;
    private final NotLogged logged = new NotLogged();
    private final Workload work = workload();

    @Test
    void theOrderWaitsForTheSeedAndThenSetsTheJobAside() {
        harvestAPlot();
        assertEquals(Outcome.STARTS_AFTER_UNIT, obey("follow"));
        work.work();
        assertEquals("none yet", order);
        assertEquals(List.of("gather crops"), inHand());

        plantItBack();
        assertEquals("follow", order);
        assertEquals(List.of(), inHand());
        assertEquals(List.of("gather crops"), waiting());
    }

    @Test
    void resumeAfterTheOrderTakesTheOldestJobAndNotTheOneInHand() {
        work.schedule(new Job("older job"));
        harvestAPlot();
        obey("follow");
        assertEquals(Outcome.STARTS_AFTER_UNIT, work.resume().outcome());

        plantItBack();
        assertEquals("follow", order);
        assertEquals(List.of("older job"), inHand());
        assertEquals(List.of("gather crops"), waiting());
    }

    @Test
    void workAfterTheOrderIsTakenOnWithAFullBacklogSinceTheOrderEndsTheJobInHand() {
        for (int job = 1; job <= Backlog.MOST_WAITING; job++) {
            work.schedule(new Job("job " + job));
        }
        harvestAPlot();
        assertEquals(Backlog.MOST_WAITING, work.waitingJobs());
        obey("follow");
        assertEquals(Outcome.STARTS_AFTER_UNIT, work.schedule(new Job("new job")).orElseThrow().outcome());

        plantItBack();
        assertEquals(List.of("new job"), inHand());
        assertEquals(Backlog.MOST_WAITING, work.waitingJobs());
        assertFalse(waiting().contains("gather crops"));
    }

    /** The request screen asks this before it moves the owner's items: the same rule as the refusal, told once. */
    @Test
    void roomBeforeMovingForIsAskedWithTheRuleThatRefusesItAndTellsOnceWhenThereIsNone() {
        for (int job = 1; job <= Backlog.MOST_WAITING + 1; job++) {
            work.schedule(new Job("job " + job));
        }
        assertEquals(Backlog.MOST_WAITING, work.waitingJobs());
        assertEquals(1, inHand().size());
        owner.told.clear();
        logged.triaged.clear();

        assertFalse(work.roomBeforeMovingFor("gather"));
        assertEquals(1, owner.told.size());
        assertEquals(1, logged.triaged.size());
        assertTrue(owner.told.getFirst().contains("already has 8 jobs"), owner.told.getFirst());
        assertEquals(Backlog.MOST_WAITING, work.waitingJobs());

        owner.told.clear();
        assertEquals(Outcome.REFUSED_BACKLOG_FULL, work.schedule(new Job("one too many")).orElseThrow().outcome());
        assertEquals(1, owner.told.size());
        assertEquals(2, logged.triaged.size());
        assertEquals(logged.triaged.get(0), logged.triaged.get(1));
    }

    /** Side by side: 8 waiting, a plot in hand, a follow waiting for it. A hand-over is put off, a job goes on. */
    @Test
    void withAFullBacklogAndAnOrderWaitingForThePlotAHandOverIsPutOffAndAJobWithoutItemsIsQueued() {
        for (int job = 1; job <= Backlog.MOST_WAITING; job++) {
            work.schedule(new Job("job " + job));
        }
        harvestAPlot();
        obey("follow");
        owner.told.clear();

        assertFalse(work.roomBeforeMovingFor("gather"));
        assertEquals(1, owner.told.size());
        assertTrue(owner.told.getFirst().contains("is finishing"), owner.told.getFirst());
        assertFalse(owner.told.getFirst().contains("jobs waiting"), owner.told.getFirst());

        assertEquals(Outcome.STARTS_AFTER_UNIT, work.schedule(new Job("new job")).orElseThrow().outcome());
        plantItBack();
        assertEquals(List.of("new job"), inHand());
    }

    @Test
    void roomBeforeMovingForIsThereWith8WaitingAndTheHandEmpty() {
        for (int job = 1; job <= Backlog.MOST_WAITING + 1; job++) {
            work.schedule(new Job("job " + job));
        }
        obey("hold");
        assertEquals(Backlog.MOST_WAITING, work.waitingJobs());
        assertEquals(List.of(), inHand());
        owner.told.clear();

        assertTrue(work.roomBeforeMovingFor("gather"));
        assertEquals(List.of(), owner.told);
    }

    @Test
    void roomBeforeMovingForRefusesWith7WaitingOneInHandAndOneWaitingForIt() {
        for (int job = 1; job <= Backlog.MOST_WAITING - 1; job++) {
            work.schedule(new Job("job " + job));
        }
        harvestAPlot();
        assertEquals(Outcome.STARTS_AFTER_UNIT, work.schedule(new Job("next job")).orElseThrow().outcome());
        assertEquals(Backlog.MOST_WAITING - 1, work.waitingJobs());
        owner.told.clear();

        assertFalse(work.roomBeforeMovingFor("gather"));
        assertEquals(1, owner.told.size());
        assertTrue(owner.told.getFirst().contains("already has 8 jobs"), owner.told.getFirst());
    }

    @Test
    void roomBeforeMovingForIsThereWithNothingInHandAndTellsNothing() {
        assertTrue(work.roomBeforeMovingFor("gather"));
        assertEquals(List.of(), owner.told);
    }

    @Test
    void theJobInHandIsSetAsideBeforeTheOneThatWaitedForIt() {
        harvestAPlot();
        work.schedule(new Job("next job"));
        obey("follow");
        work.schedule(new Job("new job"));

        plantItBack();
        assertEquals(List.of("new job"), inHand());
        assertEquals(List.of("gather crops", "next job"), waiting());
    }

    @Test
    void theLastOfTwoOrdersHolds() {
        harvestAPlot();
        obey("follow");
        work.schedule(new Job("new job"));
        obey("hold");

        plantItBack();
        assertEquals("hold", order);
        assertEquals(List.of(), inHand());
        assertEquals(List.of("gather crops", "new job"), waiting());
    }

    @Test
    void dropForgetsNothingUntilTheOrderIsObeyed() {
        work.schedule(new Job("older job"));
        harvestAPlot();
        obey("follow");
        assertFalse(work.drop());

        plantItBack();
        assertEquals(List.of("older job", "gather crops"), waiting());
        assertTrue(work.drop());
        assertFalse(work.drop());
        assertEquals(List.of(), waiting());
    }

    @Test
    void anOwnerWhoCannotBeToldChangesNothingButTheLog() {
        harvestAPlot();
        work.schedule(new Job("next job"));
        obey("follow");
        obey("hold");
        work.schedule(new Job("new job"));
        owner.throwsAt = "Ranger has put";

        plantItBack();
        assertEquals("hold", order);
        assertEquals(List.of("gather crops", "next job"), waiting());
        assertEquals(List.of("new job"), inHand());
        assertEquals(2, failedTellings());

        obey("follow");
        work.idle();
        assertEquals("follow", order);
    }

    @Test
    void theJobInHandEndsWithAFullBacklogAlsoWhenTheOwnerCannotBeTold() {
        for (int job = 1; job <= Backlog.MOST_WAITING; job++) {
            work.schedule(new Job("job " + job));
        }
        harvestAPlot();
        obey("follow");
        owner.throwsAt = "Ranger already has";

        plantItBack();
        assertEquals(List.of(), inHand());
        assertEquals(Backlog.MOST_WAITING, work.waitingJobs());
    }

    @Test
    void aJobThatWillNotBePutDownDoesNotKeepALaterOrderFromBeingObeyed() {
        harvestAPlot();
        obey("follow");
        obey("hold");
        crops.pauseThrows = true;
        crops.seedToPlant = false;
        assertThrows(IllegalStateException.class, work::work);
        assertEquals("hold", order);

        crops.pauseThrows = false;
        obey("follow");
        work.idle();
        assertEquals("follow", order);
        assertEquals(List.of("gather crops"), waiting());
    }

    @Test
    void anErrandThatEndsInTheWaitIsStillAskedAboutAfterTheOrder() {
        harvestAPlot();
        work.schedule(new Job("next job"));
        obey("follow");
        work.schedule(new Job("new job"));
        owner.throwsAt = "Ranger has put";
        crops.ends = true;
        eventsAsked.clear();

        work.work();
        assertEquals(List.of(CompanionEvents.Event.ERRAND_ENDED), eventsAsked);
        assertEquals("follow", order);
        assertEquals(List.of("next job"), waiting());
        assertEquals(List.of("new job"), inHand());
    }

    @Test
    void anEventThatThrowsDoesNotKeepALaterOrderFromBeingObeyed() {
        harvestAPlot();
        work.schedule(new Job("next job"));
        obey("follow");
        obey("hold");
        crops.ends = true;
        askingThrows = true;
        assertThrows(IllegalStateException.class, work::work);
        assertEquals("hold", order);
        assertEquals(List.of("next job"), waiting());

        askingThrows = false;
        obey("follow");
        work.carryOutWhatWaits();
        assertEquals("follow", order);
    }

    @Test
    void anOwnerWhoCouldNotBeToldWhereAJobWaitsIsToldWhenTheyAskAndNotBefore() {
        work.schedule(new Job("older job"));
        work.schedule(crops);
        crops.ends = true;
        work.work();
        owner.at = new Location(null, 100.0, 64.0, 0.0);
        owner.told.clear();
        owner.throwsAt = "Ranger has";
        work.idle();
        work.idle();
        assertEquals(1, failedTellings());

        owner.throwsAt = null;
        work.idle();
        assertEquals(List.of(), owner.told);
        work.resume();
        assertEquals(1, owner.told.size());
    }

    @Test
    void anOrderThatWaitedIsForgottenAlsoWhenTheJobInHandWillNotBePutDown() {
        harvestAPlot();
        obey("hold");
        crops.pauseThrows = true;
        assertThrows(IllegalStateException.class, work::forgetAll);
        work.carryOutWhatWaits();
        assertEquals("none yet", order);
    }

    /** Put away as such a job is in hand: reported as dropped, so neither it nor the one that waits may go on later. */
    @Test
    void aJobThatWillNotBePutDownIsForgottenAllTheSameWithTheOneThatWaits() {
        work.schedule(new Job("older job"));
        work.schedule(crops);
        assertEquals(List.of("gather crops"), inHand());
        assertEquals(List.of("older job"), waiting());
        crops.pauseThrows = true;
        assertThrows(IllegalStateException.class, work::forgetAll);
        assertEquals(List.of(), inHand());
        assertEquals(List.of(), waiting());
        assertTrue(said.contains("backlog cleared: 1 waiting"), said.toString());

        crops.pauseThrows = false;
        work.idle();
        assertEquals(Outcome.NOTHING_WAITING, work.resume().outcome());
        assertEquals(List.of(), inHand());
    }

    @Test
    void aCompanionWhoseWorkIsForgottenForgetsTheOrderThatWaited() {
        harvestAPlot();
        obey("hold");
        work.forgetAll();
        work.idle();
        assertEquals("none yet", order);
        assertEquals(List.of(), inHand());
    }

    private long failedTellings() {
        return said.stream().filter(line -> line.startsWith("telling their owner threw: ")).count();
    }

    private void harvestAPlot() {
        work.schedule(crops);
        crops.seedToPlant = true;
    }

    private void plantItBack() {
        crops.seedToPlant = false;
        work.work();
    }

    private Outcome obey(String word) {
        return work.obey(word, () -> order = word).orElseThrow().outcome();
    }

    private List<String> inHand() {
        return work.inHand().map(Errand::name).stream().toList();
    }

    private List<String> waiting() {
        return work.waiting().stream().map(job -> job.errand().name()).toList();
    }

    private Workload workload() {
        Mannequin body = (Mannequin) Proxy.newProxyInstance(Mannequin.class.getClassLoader(),
                new Class<?>[] {Mannequin.class},
                (proxy, method, args) -> method.getName().equals("getLocation") ? here() : null);
        Worker worker = new Worker("Ranger", body, null, null, null, owner, line -> {
        }, null);
        CompanionEvents.Table table = (event, state) -> {
            eventsAsked.add(event);
            if (askingThrows && event == CompanionEvents.Event.ERRAND_ENDED) {
                throw new IllegalStateException("the table cannot be asked");
            }
            return CompanionEvents.TABLE.decide(event, state);
        };
        return new Workload(new TriageLines("Ranger"), owner, said::add, (decision, raised) -> {
        }, logged, table, () -> worker);
    }

    private static Location here() {
        return new Location(null, 0.0, 64.0, 0.0);
    }

    /** A job with a harvested plot in it or not, that ends or throws as it is put down only if the test says so. */
    private static final class Job implements Errand {
        private final String name;
        private boolean seedToPlant;
        private boolean ends;
        private boolean pauseThrows;

        Job(String name) {
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public String orderWord() {
            return "gather";
        }

        @Override
        public Optional<PartDone> partDone() {
            return Optional.of(new PartDone("the plot", "is not planted", here(), true)).filter(plot -> seedToPlant);
        }

        @Override
        public boolean tick(Worker worker) {
            return !ends;
        }

        @Override
        public void pause(Worker worker) {
            if (pauseThrows) {
                throw new IllegalStateException("it will not be put down");
            }
        }

        @Override
        public ErrandEnding ending() {
            return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
        }
    }

    /** An owner, awake, beside the companion unless the test moves them, whom one line can fail to reach. */
    private static final class Listener implements Owner {
        private final List<String> told = new ArrayList<>();
        private Location at = here();
        private String throwsAt;

        @Override
        public Location location() {
            return at.clone();
        }

        @Override
        public void tell(String line) {
            if (throwsAt != null && line.startsWith(throwsAt)) {
                throw new IllegalStateException("the owner cannot be told");
            }
            told.add(line);
        }

        @Override
        public boolean isSneaking() {
            return false;
        }

        @Override
        public boolean isSleeping() {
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
    }

    private static final class NotLogged implements TableAnswers {
        @Override
        public void answered(CompanionEvents.Decision answer) {
        }

        private final List<Triage.Decision> triaged = new ArrayList<>();

        @Override
        public void triaged(Triage.Decision answer) {
            triaged.add(answer);
        }
    }
}
