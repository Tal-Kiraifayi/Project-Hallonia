package dev.hallonia.spike.core;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Operator rights the demo gives a player for their visit. As the demo does it today, moved here as it is so that
 * the tests can run against it: the ids are kept in memory only, nothing is written down, and nothing is done at start.
 */
public final class VisitOperatorRights {
    private final boolean mayGive;
    private final OperatorRights rights;
    private final Set<UUID> given = new HashSet<>();

    public VisitOperatorRights(boolean mayGive, KeptIds record, OperatorRights rights, Consumer<String> note,
            Consumer<String> trouble) {
        this.mayGive = mayGive;
        this.rights = rights;
    }

    public void joined(UUID player, boolean alreadyOperator) {
        if (mayGive && !alreadyOperator) {
            rights.give(player);
            given.add(player);
        }
    }

    public void left(UUID player) {
        if (given.remove(player)) {
            rights.takeBack(player);
        }
    }

    public void reconcile() {
    }

    public void stopping() {
        given.forEach(rights::takeBack);
        given.clear();
    }
}
