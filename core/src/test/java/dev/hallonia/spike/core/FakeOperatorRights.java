package dev.hallonia.spike.core;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The game's operator list held in memory. It writes each call into a list it shares with {@link FakeKeptIds}, so
 * that a test sees the order of the two, and it can be told to refuse.
 */
final class FakeOperatorRights implements OperatorRights {
    /** Who is an operator now. A test can put ids here directly, as an operator made by hand. */
    final Set<UUID> operators = new HashSet<>();
    private final List<String> calls;
    private final Map<UUID, String> names;
    private boolean refuseGiving;
    private boolean refuseTakingBack;

    FakeOperatorRights(List<String> calls, Map<UUID, String> names) {
        this.calls = calls;
        this.names = names;
    }

    void refuseGiving() {
        refuseGiving = true;
    }

    void refuseTakingBack() {
        refuseTakingBack = true;
    }

    @Override
    public void give(UUID player) {
        calls.add("give " + names.get(player));
        if (refuseGiving) {
            throw new IllegalStateException("told to refuse");
        }
        operators.add(player);
    }

    @Override
    public void takeBack(UUID player) {
        calls.add("take back " + names.get(player));
        if (refuseTakingBack) {
            throw new IllegalStateException("told to refuse");
        }
        operators.remove(player);
    }
}
