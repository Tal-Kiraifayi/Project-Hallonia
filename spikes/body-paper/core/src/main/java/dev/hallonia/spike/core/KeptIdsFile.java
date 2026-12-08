package dev.hallonia.spike.core;

import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;

/** The kept record as one file. As the demo does it today: nothing is kept on disk. */
public final class KeptIdsFile implements KeptIds {
    public KeptIdsFile(Path file) {
    }

    @Override
    public Set<UUID> read() {
        return Set.of();
    }

    @Override
    public void write(Set<UUID> ids) {
    }
}
