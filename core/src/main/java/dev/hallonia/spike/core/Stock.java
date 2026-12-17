package dev.hallonia.spike.core;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * How many of each item there is to work with, by item id ("oak_planks"). Plain numbers: no stacks, slots
 * or game types, so the planning rules that use it can move into the core as they are.
 */
public final class Stock {
    private final Map<String, Integer> counts = new TreeMap<>();

    public Stock copy() {
        Stock copy = new Stock();
        copy.counts.putAll(counts);
        return copy;
    }

    public int count(String id) {
        return counts.getOrDefault(id, 0);
    }

    public boolean isEmpty() {
        return counts.isEmpty();
    }

    /** The ids it holds at least one of, in alphabetical order. */
    public Set<String> ids() {
        return counts.keySet();
    }

    public int total() {
        return counts.values().stream().mapToInt(Integer::intValue).sum();
    }

    public void add(String id, int amount) {
        if (amount > 0) {
            counts.merge(id, amount, Integer::sum);
        }
    }

    public void addAll(Stock other) {
        other.counts.forEach(this::add);
    }

    /** Takes up to {@code wanted} of one item and returns how many it took. */
    public int take(String id, int wanted) {
        int taken = Math.min(wanted, count(id));
        if (taken == count(id)) {
            counts.remove(id);
        } else {
            counts.put(id, count(id) - taken);
        }
        return taken;
    }

    /**
     * Takes up to {@code wanted} items out of the acceptable ones, in alphabetical order, and adds what it
     * took to {@code into}. Returns how many it took.
     */
    public int takeAny(Set<String> acceptable, int wanted, Stock into) {
        int taken = 0;
        for (String id : acceptable.stream().sorted().toList()) {
            int fromThis = take(id, wanted - taken);
            into.add(id, fromThis);
            taken += fromThis;
        }
        return taken;
    }

    /** For example "3 oak_planks, 2 stick". */
    @Override
    public String toString() {
        return counts.entrySet().stream()
                .map(entry -> entry.getValue() + " " + entry.getKey())
                .collect(Collectors.joining(", "));
    }
}
