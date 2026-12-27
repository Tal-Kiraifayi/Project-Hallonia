package dev.hallonia.spike.core;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A record store in a map, as a game's container would hold it: a getter gives null for a value of another kind. */
final class MapRecordStore implements RecordStore {
    private final Map<String, Object> values = new HashMap<>();

    @Override
    public boolean has(String key) {
        return values.containsKey(key);
    }

    @Override
    public Integer integer(String key) {
        return values.get(key) instanceof Integer value ? value : null;
    }

    @Override
    public Double decimal(String key) {
        return values.get(key) instanceof Double value ? value : null;
    }

    @Override
    public byte[] bytes(String key) {
        return values.get(key) instanceof byte[] value ? value : null;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<RecordStore> list(String key) {
        return values.get(key) instanceof List<?> value ? (List<RecordStore>) value : null;
    }

    @Override
    public void putInteger(String key, int value) {
        values.put(key, value);
    }

    @Override
    public void putDecimal(String key, double value) {
        values.put(key, value);
    }

    @Override
    public void putBytes(String key, byte[] value) {
        values.put(key, value);
    }

    @Override
    public void putList(String key, List<RecordStore> value) {
        values.put(key, List.copyOf(value));
    }

    @Override
    public void remove(String key) {
        values.remove(key);
    }

    /** Bytes the store reports on top of its values, to stand for a value of any size. */
    private long reportedExtra;
    private boolean failsToMeasure;

    /** A value of a kind a newer version might keep: a list of byte arrays, say. */
    void putRaw(String key, Object value) {
        values.put(key, value);
    }

    void failToMeasure() {
        failsToMeasure = true;
    }

    void reportExtra(long bytes) {
        reportedExtra = bytes;
    }

    @Override
    public long bytesOutside(Collection<String> ownKeys) {
        if (failsToMeasure) {
            throw new IllegalStateException("cannot be measured");
        }
        long total = reportedExtra;
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            if (!ownKeys.contains(entry.getKey())) {
                total += entry.getKey().length() + sizeOf(entry.getValue());
            }
        }
        return total;
    }

    private static long sizeOf(Object value) {
        if (value instanceof byte[] bytes) {
            return bytes.length;
        }
        if (value instanceof List<?> rows) {
            return rows.stream().mapToLong(row -> 8 + (row instanceof MapRecordStore store
                    ? store.bytesOutside(List.of()) : sizeOf(row))).sum();
        }
        if (value instanceof String text) {
            return text.length();
        }
        return value instanceof Double ? 8 : 4;
    }

    @Override
    public RecordStore child() {
        return new MapRecordStore();
    }
}
