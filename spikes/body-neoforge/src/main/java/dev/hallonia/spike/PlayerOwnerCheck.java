package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * The one part of {@link PlayerOwner} a checks run can reach: an owner not on the server's player list is refused at
 * each ask with an {@link IllegalStateException}, never answered. No player is online in a checks run, so the list is
 * empty and every ask finds no one; a real player's answers are a played case. A mod id: Paper's owner is asked through
 * its demo's checks.
 */
final class PlayerOwnerCheck implements Check {
    /** An id no player of the checks' server has: no player is ever online there. */
    private static final UUID NOBODY = UUID.fromString("00000000-0000-4000-8000-000000000241");

    @Override
    public String id() {
        return "owner_not_on_the_list_is_refused";
    }

    @Override
    public String claim() {
        return "An owner not on the server's player list is refused at every ask, never answered";
    }

    @Override
    public int timeoutTicks() {
        return 5;
    }

    @Override
    public void start(Arena arena) {
    }

    @Override
    public Outcome tick(Arena arena, int tick) {
        CheckAnswers answers = new CheckAnswers();
        int online = arena.level.getServer().getPlayerList().getPlayerCount();
        if (online != 0) {
            answers.cannotStage(fmt("%d players online", online));
        }
        PlayerOwner owner = new PlayerOwner(arena.level.getServer(), NOBODY);
        ask(answers, owner, "position", PlayerOwner::position);
        ask(answers, owner, "facing", PlayerOwner::facing);
        ask(answers, owner, "sneaking", PlayerOwner::isSneaking);
        ask(answers, owner, "dead", PlayerOwner::isDead);
        ask(answers, owner, "respawn point", PlayerOwner::respawnPoint);
        ask(answers, owner, "tell", o -> o.tell("a line nobody gets"));
        return answers.outcome();
    }

    private static void ask(CheckAnswers answers, PlayerOwner owner, String question, Consumer<PlayerOwner> asking) {
        String answer;
        try {
            asking.accept(owner);
            answer = "answered";
        } catch (IllegalStateException refused) {
            answer = "IllegalStateException";
        }
        answers.record(fmt("%s: %s", question, answer), answer.equals("IllegalStateException"));
    }
}
