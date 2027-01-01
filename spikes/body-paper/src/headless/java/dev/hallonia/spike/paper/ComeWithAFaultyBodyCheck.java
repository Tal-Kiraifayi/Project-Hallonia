package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import java.util.List;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.inventory.EquipmentSlot;

/**
 * A return that is no return from a death (issue 442): {@code /companion come} after a putting away, the road that the
 * AI app's contact takes as well, since both bring the companion back and its own next tick makes the body. Two faults
 * are put into the bodies it is made: the first, that the companion cannot be bound to it (it throws the first time it
 * is asked for, as the steering is made), and the second, that its health throws the first time it is set. What the
 * companion must then be is judged by what it does, not that it stands: the first body is out of the world again (no
 * second body beside it), the second stands, is steered, walks to its owner and is given a job with its own body and
 * steering, and wears its helmet. Its owner is told of the trouble at most once, and no more bodies are made than the
 * two tries, the first thrown and the second a second later.
 * Tested in GitHub run 53142802017, five of five passes.
 */
final class ComeWithAFaultyBodyCheck extends PutAwayChecks.Scene {
    /** Where its owner stands once it is back: 8 blocks from where it comes back. */
    private static final double OWNER_WAITS_AT_DX = 8.0;
    /** It stops 3 blocks from its owner and sets off again at 4. */
    private static final double BESIDE = 4.0;
    private static final String TROUBLE_LINE = "Ranger has run into a problem and may not respond.";

    private enum Step { START, CALLED, WALKING, WORKING }

    /** A job that is never finished and notes what it is given to work with. */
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

    private Step step = Step.START;
    private int heard;
    private NotesItsWorker job;

    static List<Check> all() {
        return List.of(new ComeWithAFaultyBodyCheck());
    }

    @Override
    public String id() {
        return "come_after_put_away_with_a_body_that_cannot_be_bound_and_one_that_refuses_its_health";
    }

    @Override
    public String claim() {
        return "Put away and called back with /companion come, the first body it is made cannot be bound to it and the"
                + " second refuses its health: the first is out of the world again, no more than those two are made,"
                + " the second stands, walks to its owner, wears its helmet and is given its job with its own body and"
                + " steering; its owner is told of the trouble at most once";
    }

    @Override
    public int timeoutTicks() {
        return 400;
    }

    @Override
    Outcome play(int tick) {
        return switch (step) {
            case START -> start();
            case CALLED -> untilItStands(tick);
            case WALKING -> untilItIsBesideItsOwner(tick);
            case WORKING -> untilItsJobIsWorked();
        };
    }

    private Outcome start() {
        leave();
        expectPutAway();
        bodiesThatThrowAsTheyAreMade = Set.of(2);
        bodyThatRefusesItsHealth = 3;
        heard = heard();
        type("come");
        step = Step.CALLED;
        return wrong.isEmpty() ? null : finish();
    }

    /** Watched, not timed: it stands once a try went through, a second after the one that threw. */
    private Outcome untilItStands(int tick) {
        if (!standsThere()) {
            expect(bodies.size() <= 3, "more bodies than the two tries: " + bodies.size());
            return wrong.isEmpty() ? null : finish();
        }
        expectEqual(3, bodies.size(), "bodies made, the first that threw included");
        expect(!bodies.get(1).isValid(), "the body it could not be bound to is still there");
        expect(companion.body() == bodies.get(2), "it does not stand in the third body");
        expectEqual(1L, livingBodies(), "bodies of theirs alive");
        expectEqual(1, healthsRefused, "cannot stage: healths refused");
        expect(heardSince(heard).stream().filter(TROUBLE_LINE::equals).count() <= 1,
                "its owner was told of the trouble more than once");
        seen.add("stands in its third body at tick " + tick);
        player.moveTo(arena.at(OWNER_WAITS_AT_DX, 0, Arena.FACING_PLUS_X));
        step = Step.WALKING;
        return wrong.isEmpty() ? null : finish();
    }

    /** Watched, not timed: with a body nobody steers this never comes, and the check times out. */
    private Outcome untilItIsBesideItsOwner(int tick) {
        Location ownerAt = player.asPlayer().getLocation();
        if (companion.body().getLocation().distance(ownerAt) > BESIDE) {
            return null;
        }
        seen.add("walked to its owner by tick " + tick);
        expectEqual(Material.IRON_HELMET, companion.body().getEquipment().getItem(EquipmentSlot.HEAD).getType(),
                "what it wears on its head");
        job = new NotesItsWorker();
        expect(companion.start(job), "cannot stage: the job was not taken on");
        step = Step.WORKING;
        return wrong.isEmpty() ? null : finish();
    }

    private Outcome untilItsJobIsWorked() {
        if (job.given == null) {
            return null;
        }
        expect(job.given.body() == companion.body(), "its job is given another body");
        expect(job.given.steering() == companion.steering(), "its job is given another steering");
        return finish();
    }
}
