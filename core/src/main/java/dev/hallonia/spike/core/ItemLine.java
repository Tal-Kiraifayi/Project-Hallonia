package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * A line a player reads, as text with items in it. An item is kept as its game id ("oak_planks"), not as words: the
 * platform shows the item by the game's own name, in the player's own language (on Paper, a translatable component
 * from the item's translation key). So no names are made up here, and a count is written "3 \u00d7 " before the item,
 * which needs no plural and is right in every language. What a log or an AI app reads is not built from this: it keeps
 * its own text with ids.
 */
public final class ItemLine {
    /** A piece of a line. */
    public sealed interface Part permits Text, Item {
    }

    /** Words, shown as they are. */
    public record Text(String words) implements Part {
    }

    /** An item by its game id. */
    public record Item(String id) implements Part {
    }

    private final List<Part> parts = new ArrayList<>();

    public static ItemLine of(String words) {
        return new ItemLine().then(words);
    }

    public ItemLine then(String words) {
        if (!words.isEmpty()) {
            parts.add(new Text(words));
        }
        return this;
    }

    public ItemLine item(String id) {
        parts.add(new Item(id));
        return this;
    }

    /** "3 \u00d7 " and the item. */
    public ItemLine count(int count, String id) {
        return then(count + " \u00d7 ").item(id);
    }

    /** Each item in the stock with its count, in the order of {@link Stock#toString()}, joined by ", ". */
    public ItemLine stock(Stock stock) {
        boolean first = true;
        for (String id : stock.ids()) {
            if (!first) {
                then(", ");
            }
            count(stock.count(id), id);
            first = false;
        }
        return this;
    }

    /**
     * What {@link Formula#describe(Set)} says: the item itself, or what its ids have in common ("planks of any kind",
     * words, as that is a part of an id and no item), or the first item "or one other" or "or one of 2 others".
     */
    public ItemLine kind(Set<String> kind) {
        List<String> ids = kind.stream().sorted().toList();
        if (ids.size() == 1) {
            return item(ids.getFirst());
        }
        String shared = Formula.sharedEnding(ids);
        if (!shared.isEmpty()) {
            return then(shared.replace('_', ' ') + " of any kind");
        }
        int others = ids.size() - 1;
        return item(ids.getFirst()).then(others == 1 ? " or one other" : " or one of " + others + " others");
    }

    public ItemLine line(ItemLine other) {
        parts.addAll(other.parts);
        return this;
    }

    public List<Part> parts() {
        return List.copyOf(parts);
    }
}
