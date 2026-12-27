package dev.hallonia.spike.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One crafting recipe as plain data: what it makes, how many, and what each cell of its grid accepts.
 * {@code cells} has {@code width * height} entries in reading order; an empty set is an empty cell.
 * No game types, so the planning rules can move into the core as they are.
 */
public record Formula(String makes, int yield, int width, int height, List<Set<String>> cells) {
    /** The crafting grid a player carries with them is 2 by 2. */
    private static final int OWN_GRID = 2;

    /** True if the recipe does not fit a player's own grid, so it has to be made at a crafting table. */
    public boolean needsTable() {
        return width > OWN_GRID || height > OWN_GRID;
    }

    /** How many cells there are of each kind of ingredient, the most particular kind first. */
    public Map<Set<String>, Integer> cellsByKind() {
        Map<Set<String>, Integer> byKind = new LinkedHashMap<>();
        cells.stream()
                .filter(cell -> !cell.isEmpty())
                .sorted((a, b) -> Integer.compare(a.size(), b.size()))
                .forEach(cell -> byKind.merge(cell, 1, Integer::sum));
        return byKind;
    }

    /** A few words for a kind of ingredient: its id, or what its ids have in common ("planks of any kind"). */
    public static String describe(Set<String> kind) {
        return describe(kind, false);
    }

    /** As {@link #describe(Set)}, with the ids in the words a player reads ({@link ItemNames}) when {@code inWords}. */
    static String describe(Set<String> kind, boolean inWords) {
        List<String> ids = kind.stream().sorted().toList();
        if (ids.size() == 1) {
            return inWords ? ItemNames.name(ids.getFirst()) : ids.getFirst();
        }
        String shared = sharedEnding(ids);
        if (!shared.isEmpty()) {
            return (inWords ? shared.replace('_', ' ') : shared) + " of any kind";
        }
        return (inWords ? ItemNames.name(ids.getFirst()) : ids.getFirst()) + " or one of " + (ids.size() - 1) + " others";
    }

    /** The longest run of whole words that every id ends with: "planks" for oak_planks and spruce_planks. */
    private static String sharedEnding(List<String> ids) {
        String[] words = ids.getFirst().split("_");
        for (int from = 1; from < words.length; from++) {
            String ending = String.join("_", List.of(words).subList(from, words.length));
            if (ids.stream().allMatch(id -> id.endsWith("_" + ending))) {
                return ending;
            }
        }
        return "";
    }
}
