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
    private boolean failsUnchecked;
    /** The message of every failure: a line must never carry it, as a real one could hold a name or a path. */
    static final String MESSAGE = "told to fail";

    /** {@code names} gives each id the short name the calls are written with. */
    FakeKeptIds(List<String> calls, Map<UUID, String> names) {
        this.calls = calls;
        this.names = names;
    }

    void failReads() {
        readsFail = true;
    }

    /** Reads work again, as when a person has mended the file. */
    void mendReads() {
        readsFail = false;
    }

    void failWrites() {
        writesFail = true;
    }

    /** Every read and write throws an unchecked failure, a fault in the record rather than in the disk. */
    void failUnchecked() {
        failsUnchecked = true;
    }

    @Override
    public Set<UUID> read() throws IOException {
        calls.add("read");
        if (failsUnchecked) {
            throw new IllegalStateException(MESSAGE);
        }
        if (readsFail) {
            throw new IOException(MESSAGE);
        }
        return Set.copyOf(onDisk);
    }

    @Override
    public void write(Set<UUID> ids) throws IOException {
        calls.add("write " + ids.stream().map(names::get).sorted().toList());
        if (failsUnchecked) {
            throw new IllegalStateException(MESSAGE);
        }
        if (writesFail) {
            throw new IOException(MESSAGE);
        }
        onDisk.clear();
        onDisk.addAll(ids);
    }
}
