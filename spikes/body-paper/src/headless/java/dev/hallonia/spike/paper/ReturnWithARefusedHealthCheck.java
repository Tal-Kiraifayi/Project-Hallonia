package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.inventory.EquipmentSlot;

/**
 * A return after a death whose new body refuses its health (issue 432). The body is made by the plugin's own maker and
 * handed to the companion as in play; it differs in one thing, that its health throws the first time it is set. That
 * the companion then stands there alive proves little: before the mend it was steered by the steering of its dead body,
 * and its owner heard that it was back. So the binding itself is judged, by what it does: the new body walks to its
 * owner, and a job is given the new body and its steering. Then it dies again, in the middle of that job, and all of
 * it is asked once more: the whole wait, the line that it was killed, and a third body that goes on with the same job
 * where it stands, with no walk to its owner first, as the owner asked on 2027-01-01 (docs/book-of-life-design.md,
 * section 4). Two more throws are staged in that second round: the job throws as the death puts it down, and the third
 * body throws as it is dressed, and is dressed again all the same.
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

    /** A job that is never finished, notes what it is given to work with, and throws as a death puts it down. */
    private static final class NotesItsWorker implements Errand {
        private Worker given;
        private int throwsAtADeath;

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
        public void pause(Worker worker) {
            if (worker.body().isDead()) {
                throwsAtADeath++;
                throw new IllegalStateException("staged: it will not be put down");
            }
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
                + " given that body and its steering; killed again in that job, its owner is told, it is back after"
                + " the whole wait, and its third body goes on with the same job; the job throws as the death puts it"
                + " down and that body as it is dressed, and it wears its helmet all the same";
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
                bodyThatRefusesItsDressing = 3;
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
        if (job != null) {
            job.given = null;
        }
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
        expectEqual(deaths - 1, dressingsRefused, "cannot stage: dressings refused" + when);
        expect(job == null || job.throwsAtADeath == 1, "cannot stage: the job did not throw once" + when);
        expectEqual(RETURNS_ON_OWN_TICK, ownTicks, "its own ticks from the kill to its return" + when);
        expectEqual(deaths + 1, bodies.size(), "bodies made" + when);
        expect(standsThere(), "no body of theirs stands there" + when);
        expectEqual(1L, livingBodies(), "bodies of theirs alive" + when);
        expectEqual(List.of(KILLED, RETURNED), heardSince(heard), "the lines" + when);
        expectEqual(job == null ? 0 : 1, jobsItHas(), "jobs it has" + when);
        expect(companion.steering() != steeringOfTheDead, "it is steered by the dead body's steering" + when);
        if (!wrong.isEmpty()) {
            return finish();
        }
        seen.add("back at tick " + tick);
        player.moveTo(arena.at(OWNER_WAITS_AT_DX, 0, Arena.FACING_PLUS_X));
        step = job == null ? Step.WALKING : Step.WORKING;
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

    /** In hand or waiting. */
    private int jobsItHas() {
        return companion.workload().waitingJobs() + (companion.workload().hasErrand() ? 1 : 0);
    }

    private boolean wearsItsHelmet() {
        return companion.body().getEquipment().getItem(EquipmentSlot.HEAD).getType() == Material.IRON_HELMET;
    }

    /** Watched, not timed: a body whose job is not given to it, or that stays undressed, lets the check time out. */
    private Outcome untilItsJobIsWorked() {
        if (job.given == null || !wearsItsHelmet()) {
            return null;
        }
        expect(job.given.body() == companion.body(), "its job is given another body after death " + deaths);
        expect(job.given.steering() == companion.steering(), "its job is given another steering after death " + deaths);
        return deaths == DEATHS || !wrong.isEmpty() ? finish() : kill();
    }
}
