package dev.hallonia.spike.core;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;

/**
 * A set of player ids kept where a stop of the server cannot lose it. A port of {@link VisitOperatorRights}, which
 * keeps there the ids of the players it made operators and has not yet taken back.
 */
public interface KeptIds {
    /** The ids kept now; none if nothing was ever kept. Throws if what is kept cannot be read. */
    Set<UUID> read() throws IOException;

    /** Replaces what is kept with {@code ids}, and returns only once they are kept. Throws if they could not be. */
    void write(Set<UUID> ids) throws IOException;
}
