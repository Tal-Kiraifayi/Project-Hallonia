package dev.hallonia.spike.core;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A kept record held in memory, standing for the file on disk. It writes each call into a list it shares with
 * {@link FakeOperatorRights}, so that a test sees the order of the two, and it can be told to fail.
 */
final class FakeKeptIds implements KeptIds {
    /** What the record holds, as a stop of the server would find it. A test can put ids here directly. */
    final Set<UUID> onDisk = new LinkedHashSet<>();
    private final List<String> calls;
    private final Map<UUID, String> names;
    private boolean readsFail;
    private boolean writesFail;

    /** {@code names} gives each id the short name the calls are written with. */
    FakeKeptIds(List<String> calls, Map<UUID, String> names) {
        this.calls = calls;
        this.names = names;
    }

    void failReads() {
        readsFail = true;
    }

    void failWrites() {
        writesFail = true;
    }

    @Override
    public Set<UUID> read() throws IOException {
        calls.add("read");
        if (readsFail) {
            throw new IOException("told to fail");
        }
        return Set.copyOf(onDisk);
    }

    @Override
    public void write(Set<UUID> ids) throws IOException {
        calls.add("write " + ids.stream().map(names::get).sorted().toList());
        if (writesFail) {
            throw new IOException("told to fail");
        }
        onDisk.clear();
        onDisk.addAll(ids);
    }
}
