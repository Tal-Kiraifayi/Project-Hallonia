package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.KnownError;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * A body whose removal fails at a log-out (issue 447). The check's own bodies do not go out of the world while it says
 * so: the owner quits, the removal throws, and the session has no companion for them any more. What must hold is the
 * page's rule that there is never more than one body for an owner: while the old one stands, a login makes no other
 * (that removal fails again, so the removal has failed twice); once it can go, the next login takes it out first and
 * then has its one body. The retries are the session's own, every 20 ticks while the owner is away: one that does
 * not throw but leaves the body standing is not taken for out, a login that waits is joined by the retry that gets
 * the body out, and a second body that fails is first tried on the next tick (the count is not left over from the
 * first). None of this has run on a server: Hypothesis.
 */
final class BodyLeftAtALogOutCheck extends PutAwayChecks.Scene {
    static List<Check> all() {
        return List.of(new BodyLeftAtALogOutCheck());
    }

    @Override
    public String id() {
        return "log_out_with_a_body_that_will_not_go_makes_no_second_body_at_the_login";
    }

    private static final int QUIET_FOR = 25;
    private static final int JOINED_WITHIN = 30;
    private static final int FIRST_RETRY_WITHIN = 3;
    private int phase;
    private int since;
    private int made;
    private int takingsBefore;

    @Override
    public String claim() {
        return "Its owner quits and the removal of its body fails: no companion, one body standing; a login while that"
                + " fails again has the error earlier-body in the log and makes no other body, nor does the retry of a"
                + " removal that does not throw and leaves the body standing, nor does /companion fresh (its"
                + " throw reaches the caller); once it can go, the retry"
                + " takes it out and joins the waiting login with exactly one body, the companion's; a second"
                + " such body is tried again on the next tick";
    }

    @Override
    Outcome play(int tick) {
        switch (phase) {
            case 0 -> {
                made = bodies.size();
                takingOut = PutAwayChecks.TakingOut.STAYS;
                quit();
                expect(demo.of(player.id()) == null, "a companion is left after the quit");
                expectEqual(1L, livingBodies(), "bodies of theirs alive after a quit whose removal fails");
                List<String> errors = ErrorLines.during(
                        () -> demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty())));
                expectEqual(List.of(KnownError.EARLIER_BODY.line()), errors,
                        "the log's error lines of a login while the first stands");
                expect(demo.of(player.id()) == null, "a companion was made while the first body still stands");
                expectEqual(made, bodies.size(), "bodies made by a login while the first stands");
                expectEqual(1L, livingBodies(), "bodies of theirs alive after a login while the first stands");
                boolean freshThrew = false;
                try {
                    demo.makeFresh(player.asPlayer());
                } catch (IllegalStateException waits) {
                    freshThrew = true;
                }
                expect(freshThrew, "fresh was made while the first body still stands");
                expectEqual(made, bodies.size(), "bodies made by a fresh while the first stands");
                expectEqual(1L, livingBodies(), "bodies of theirs alive after a fresh while the first stands");
                takingOut = PutAwayChecks.TakingOut.STAYS_QUIETLY;
                since = tick;
                phase = 1;
            }
            case 1 -> {
                if (tick >= since + QUIET_FOR) {
                    expect(demo.of(player.id()) == null, "the login was joined, but the body was not out");
                    expectEqual(made, bodies.size(), "bodies made while the body stood after a retry without a throw");
                    expectEqual(1L, livingBodies(), "bodies of theirs alive while the body stood after a retry");
                    takingOut = PutAwayChecks.TakingOut.GOES;
                    since = tick;
                    phase = 2;
                }
            }
            case 2 -> {
                DemoCompanion now = demo.of(player.id());
                if (now == null || now.body() == null || !now.body().isValid()) {
                    if (tick > since + JOINED_WITHIN) {
                        expect(false, "the waiting login was not joined within " + JOINED_WITHIN + " ticks");
                        return finish();
                    }
                    return null;
                }
                expectEqual(made + 1, bodies.size(), "bodies made in all");
                expectEqual(1L, livingBodies(), "bodies of theirs alive after the waiting login was joined");
                takingOut = PutAwayChecks.TakingOut.STAYS;
                quit();
                takingsBefore = takingsOut;
                expectEqual(1L, livingBodies(), "bodies of theirs alive after a second quit whose removal fails");
                since = tick;
                phase = 3;
            }
            default -> {
                if (tick >= since + FIRST_RETRY_WITHIN) {
                    expect(takingsOut > takingsBefore,
                            "no retry within " + FIRST_RETRY_WITHIN + " ticks of the second quit");
                    takingOut = PutAwayChecks.TakingOut.GOES;
                    demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
                    DemoCompanion last = demo.of(player.id());
                    expect(last != null && last.body() != null && last.body().isValid(), "the last login gave no body");
                    expectEqual(made + 2, bodies.size(), "bodies made in all after the last login");
                    expectEqual(1L, livingBodies(), "bodies of theirs alive after the last login");
                    seen.add("a quiet failure was not taken for out; the retry joined the login; the next was tried"
                            + " on the next tick");
                    return finish();
                }
            }
        }
        return wrong.isEmpty() ? null : finish();
    }
}
