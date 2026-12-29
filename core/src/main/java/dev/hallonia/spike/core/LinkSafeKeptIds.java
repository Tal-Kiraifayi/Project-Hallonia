package dev.hallonia.spike.core;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;

/**
 * A kept record that is never read or written through a link. Each read and write first asks
 * {@link EarlierDataFolder#isOrHoldsALink} about the record's folder, the record and its {@code .next} staging file; if
 * any is a link, a junction included, or cannot be read, it throws before anything is opened, made or emptied.
 * Where the record is used, a failed read or write is already handled (VisitOperatorRights).
 */
public final class LinkSafeKeptIds implements KeptIds {
    private final KeptIds inner;
    private final Path folder;
    private final String recordName;

    public LinkSafeKeptIds(KeptIds inner, Path recordFile) {
        this.inner = inner;
        this.folder = recordFile.toAbsolutePath().getParent();
        this.recordName = recordFile.getFileName().toString();
    }

    @Override
    public Set<UUID> read() throws IOException {
        refuseALink();
        return inner.read();
    }

    @Override
    public void write(Set<UUID> ids) throws IOException {
        refuseALink();
        inner.write(ids);
    }

    private void refuseALink() throws IOException {
        if (EarlierDataFolder.isOrHoldsALink(folder, recordName)) {
            throw new IOException("the folder " + folder.getFileName() + " or its rights record is a link");
        }
    }
}
