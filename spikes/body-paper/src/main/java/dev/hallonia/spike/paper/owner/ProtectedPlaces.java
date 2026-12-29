package dev.hallonia.spike.paper.owner;

import java.util.Map;
import java.util.stream.Collectors;
import org.bukkit.block.Block;

/**
 * What the owner may do in the world, asked as the owner: a companion does only what its owner may do (issue 511, owner's
 * ruling of 2026-12-29: protection plugins are asked in the owner's name). Where a question has no answer, because the
 * owner cannot be asked, the answer is no (fail-safe defaults). Each question is added with the part that needs it.
 */
public interface ProtectedPlaces {
    /** True if the owner may use this block as a player does with a right click: open it, put in, take out. */
    boolean mayUse(Block block);

    /**
     * What the owner is told, once per job, when a place is refused: "Ada may not use the furnace here: this place is
     * protected, or you may not build here." The thing is the one the companion was to use, with its article. This
     * cannot say which plugin refused, as an event does not tell.
     */
    static String refusal(String companionName, String thing) {
        return companionName + " may not use " + thing + " here: this place is protected, or you may not build here.";
    }

    /**
     * The same, for a job refused on resume after it had put items in: it adds how many of what it put in, in the order
     * given, as it does not look inside again to see what is there now. Counts of 0 are left out; with nothing put in
     * it is the sentence above.
     */
    static String refusal(String companionName, String thing, Map<String, Integer> leftThere) {
        String left = leftThere.entrySet().stream().filter(item -> item.getValue() > 0)
                .map(item -> item.getValue() + " " + item.getKey()).collect(Collectors.joining(", "));
        return left.isEmpty() ? refusal(companionName, thing) : refusal(companionName, thing) + " Put in before: "
                + left + ".";
    }
}
