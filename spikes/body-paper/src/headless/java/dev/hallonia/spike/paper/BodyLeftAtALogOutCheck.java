package dev.hallonia.spike.paper;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * A body whose removal fails at a log-out (issue 447). The check's own bodies do not go out of the world while it says
 * so: the owner quits, the removal throws, and the session has no companion for them any more. What must hold is the
 * page's rule that there is never more than one body for an owner: while the old one stands, a login makes no other
 * (that removal fails again, so the removal has failed twice); once it can go, the next login takes it out first and
 * then has its one body. None of this has run on a server: Hypothesis.
 */
final class BodyLeftAtALogOutCheck extends PutAwayChecks.Scene {
    static List<Check> all() {
        return List.of(new BodyLeftAtALogOutCheck());
    }

    @Override
    public String id() {
        return "log_out_with_a_body_that_will_not_go_makes_no_second_body_at_the_login";
    }

    @Override
    public String claim() {
        return "Its owner quits and the removal of its body fails: no companion, one body standing; a login while that"
                + " fails again makes no other body; once it can go, the next login takes it out and has exactly one"
                + " body, the companion's";
    }

    @Override
    Outcome play(int tick) {
        int made = bodies.size();
        takingOut = PutAwayChecks.TakingOut.STAYS;
        quit();
        expect(demo.of(player.id()) == null, "a companion is left after the quit");
        expectEqual(1L, livingBodies(), "bodies of theirs alive after a quit whose removal fails");
        demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
        expect(demo.of(player.id()) == null, "a companion was made while the first body still stands");
        expectEqual(made, bodies.size(), "bodies made by a login while the first stands");
        expectEqual(1L, livingBodies(), "bodies of theirs alive after a login while the first stands");
        takingOut = PutAwayChecks.TakingOut.GOES;
        demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
        DemoCompanion now = demo.of(player.id());
        expect(now != null && now.body() != null && now.body().isValid(), "the last login gave no companion and body");
        expectEqual(made + 1, bodies.size(), "bodies made in all");
        expectEqual(1L, livingBodies(), "bodies of theirs alive after the login");
        seen.add("the body that would not go was taken out before the login's own body was made");
        return finish();
    }
}
