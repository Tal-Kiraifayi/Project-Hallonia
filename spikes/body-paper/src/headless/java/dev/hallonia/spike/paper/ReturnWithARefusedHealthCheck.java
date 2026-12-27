package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.EventDetail;
import java.util.List;
import org.bukkit.Location;

/**
 * A return after a death whose new body refuses its health (issue 432). The body is made by the plugin's own maker and
 * handed to the companion as in play; it differs in one thing, that its health throws the first time it is set. That
 * the companion then stands there alive proves little: before the mend it was steered by the steering of its dead body,
 * and its owner heard that it was back. So the binding itself is judged, by what it does: the new body walks to its
 * owner, and a job is given the new body and its steering. Then it dies again, in the middle of that job, and all of
 * it is asked once more: the whole wait, the line that it was killed, the job dropped, and a third body that walks and
 * works.
 */
final class ReturnWithARefusedHealthCheck extends PutAwayChecks.Scene {
    /** The companion's own ticks from a kill to its return: the first starts a count of 100. */
    private static final int RETURNS_ON_OWN_TICK = 101;
    private static final int DEATHS = 2;
    /** Where its owner stands from the first return on: 12 blocks from where it comes back. */
    private static final double OWNER_WAITS_AT_DX = 8.0;
    /** It stops 3 blocks from its owner and sets off again at 4. */
    private static final double BESIDE = 4.0;
    private static final String KILLED = "Ranger was killed. They come back at your respawn point in 5 seconds, once no"
            + " monster is within 10 blocks there.";
    private static final String RETURNED = "Ranger is resurrected now at your respawn point.";

    private enum Step { ALIVE, DEAD, WALKING, WORKING }

    /** A job that is never finished, and notes what it is given to work with. */
    private static final class NotesItsWorker implements Errand {
        private Worker given;

        @Override
        public String name() {
            return "chores";
        }

        @Override
        public String orderWord() {
            return "gather";
        }

        @Override
        public boolean tick(Worker worker) {
            given = worker;
            return true;
        }

        @Override
        public ErrandEnding ending() {
            return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
        }
    }

    private Step step = Step.ALIVE;
    private int deaths;
    private int ownTicks;
    private int heard;
    private FollowSteering steeringOfTheDead;
    private NotesItsWorker job;

    static List<Check> all() {
        return List.of(new ReturnWithARefusedHealthCheck());
    }

    @Override
    public String id() {
        return "demo_return_with_a_refused_health_steers_the_new_body";
    }

    @Override
    public String claim() {
        return "Killed, and its new body refuses its health as it returns: that body walks to its owner and a job is"
                + " given that body and its steering; killed again in that job, its owner is told, the job is dropped, it"
                + " is back after the whole wait, and its third body walks and works too";
    }

    @Override
    public int timeoutTicks() {
        return 600;
    }

    @Override
    Outcome play(int tick) {
        return switch (step) {
            case ALIVE -> {
                bodyThatRefusesItsHealth = 2;
                yield kill();
            }
            case DEAD -> untilItIsBack(tick);
            case WALKING -> untilItIsBesideItsOwner(tick);
            case WORKING -> untilItsJobIsWorked();
        };
    }

    private Outcome kill() {
        deaths++;
        ownTicks = 0;
        heard = heard();
        steeringOfTheDead = companion.steering();
        companion.body().setHealth(0.0);
        step = Step.DEAD;
        return null;
    }

    private Outcome untilItIsBack(int tick) {
        ownTicks++;
        if (bodies.size() == deaths && ownTicks < RETURNS_ON_OWN_TICK) {
            return null;
        }
        String when = " after death " + deaths;
        expectEqual(1, healthsRefused, "cannot stage: healths refused" + when);
        expectEqual(RETURNS_ON_OWN_TICK, ownTicks, "its own ticks from the kill to its return" + when);
        expectEqual(deaths + 1, bodies.size(), "bodies made" + when);
        expect(standsThere(), "no body of theirs stands there" + when);
        expectEqual(1L, livingBodies(), "bodies of theirs alive" + when);
        expectEqual(List.of(KILLED, RETURNED), heardSince(heard), "the lines" + when);
        expect(!companion.workload().hasErrand() && companion.workload().waitingJobs() == 0,
                "a job outlived death " + deaths);
        expect(companion.steering() != steeringOfTheDead, "it is steered by the dead body's steering" + when);
        if (!wrong.isEmpty()) {
            return finish();
        }
        seen.add("back at tick " + tick);
        player.moveTo(arena.at(OWNER_WAITS_AT_DX, 0, Arena.FACING_PLUS_X));
        step = Step.WALKING;
        return null;
    }

    /** Watched, not timed: with a body nobody steers this never comes, and the check times out. */
    private Outcome untilItIsBesideItsOwner(int tick) {
        Location ownerAt = player.asPlayer().getLocation();
        if (companion.body().getLocation().distance(ownerAt) > BESIDE) {
            return null;
        }
        seen.add("walked to its owner by tick " + tick);
        job = new NotesItsWorker();
        expect(companion.start(job), "cannot stage: the job was not taken on");
        step = Step.WORKING;
        return wrong.isEmpty() ? null : finish();
    }

    private Outcome untilItsJobIsWorked() {
        if (job.given == null) {
            return null;
        }
        expect(job.given.body() == companion.body(), "its job is given another body after death " + deaths);
        expect(job.given.steering() == companion.steering(), "its job is given another steering after death " + deaths);
        return deaths == DEATHS || !wrong.isEmpty() ? finish() : kill();
    }
}
