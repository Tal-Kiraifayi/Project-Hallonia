package dev.hallonia.spike.core.loop;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One event made for one companion (loop contract, section 2): its id, kind, time made, the companion's version and
 * snapshot when it was made, and the kind's fields. An event the version has moved past while it waited is marked for a
 * fresh snapshot when it is delivered (section 6).
 */
public final class QueuedEvent {
    /** ISO 8601 in UTC with milliseconds, always three digits (contract, section 2). */
    private static final DateTimeFormatter MADE_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
            .withZone(ZoneOffset.UTC);

    private final String id;
    private final EventDetail detail;
    private final Instant madeAt;
    private final long version;
    private final Snapshot snapshot;
    private boolean needsRefresh;

    QueuedEvent(String id, EventDetail detail, Instant madeAt, long version, Snapshot snapshot) {
        this.id = id;
        this.detail = detail;
        this.madeAt = madeAt;
        this.version = version;
        this.snapshot = snapshot;
    }

    public String id() {
        return id;
    }

    public EventKind kind() {
        return detail.kind();
    }

    EventDetail detail() {
        return detail;
    }

    public long version() {
        return version;
    }

    /** The snapshot it was made with, or the fresh one it was delivered with. */
    Snapshot snapshot() {
        return snapshot;
    }

    boolean needsRefresh() {
        return needsRefresh;
    }

    void markForRefresh() {
        needsRefresh = true;
    }

    /** The same event with the companion's version and snapshot now; its id and the time it was made stay. */
    QueuedEvent refreshed(long currentVersion, Snapshot currentSnapshot) {
        return new QueuedEvent(id, detail, madeAt, currentVersion, currentSnapshot);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("event_id", id);
        map.put("kind", detail.kind().wire());
        map.put("made_at", MADE_AT.format(madeAt));
        map.put("version", version);
        map.put("snapshot", snapshot.toMap());
        map.putAll(detail.fields());
        return map;
    }

    @Override
    public String toString() {
        return id + " " + detail.kind().wire();
    }
}
