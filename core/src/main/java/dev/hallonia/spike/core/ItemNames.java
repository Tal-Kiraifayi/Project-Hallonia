package dev.hallonia.spike.core;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * An item's game id ("oak_planks") in the words a player reads: "Oak Planks", as the game shows it in English, and a
 * count before it as "3 \u00d7 Oak Planks". The multiplication sign needs no plural and reads the same in every
 * language, so no word list of plurals is kept for the hundreds of items that can be crafted or smelted. (The food
 * line of {@link FoodWords} keeps its own table: it puts the name after "more", in a sentence.) What an AI app reads
 * keeps the ids; only the lines a player is shown go through here.
 */
public final class ItemNames {
    private ItemNames() {
    }

    /** "Oak Planks" for "oak_planks". An id with a namespace ("minecraft:oak_planks") is read without it. */
    public static String name(String id) {
        String key = id.substring(id.indexOf(':') + 1);
        StringBuilder words = new StringBuilder();
        for (String word : key.split("_")) {
            if (word.isEmpty()) {
                continue;
            }
            if (words.length() > 0) {
                words.append(' ');
            }
            words.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
        }
        return words.toString();
    }

    /** "3 \u00d7 Oak Planks". */
    public static String count(int count, String id) {
        return count + " \u00d7 " + name(id);
    }

    /** What {@link Stock#toString()} says in words: "3 \u00d7 Oak Planks, 2 \u00d7 Stick", in the same order. */
    public static String stock(Stock stock) {
        return stock.ids().stream().map(id -> count(stock.count(id), id)).collect(Collectors.joining(", "));
    }

    /** What {@link Formula#describe(Set)} says in words: "Oak Log", "planks of any kind", "Coal or one of 2 others". */
    public static String kind(Set<String> kind) {
        return Formula.describe(kind, true);
    }
}
