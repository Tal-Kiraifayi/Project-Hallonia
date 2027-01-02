package dev.hallonia.spike.paper.owner;

import dev.hallonia.spike.core.AskedOnce.Answer;
import dev.hallonia.spike.core.NoWayNotice;
import java.util.Map;
import java.util.stream.Collectors;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

/**
 * What the owner may do in the world, asked as the owner: a companion does only what its owner may do (issue 511, owner's
 * ruling of 2026-12-29: protection plugins are asked in the owner's name). Where a question has no answer, because the
 * owner cannot be asked, the answer is no (fail-safe defaults). Each question is added with the part that needs it.
 *
 * <p>Other plugins' listeners run inside each question and may change the world, move items or pause the job. The
 * answer is about the world as it was: whoever asks looks again before acting on it.
 */
public interface ProtectedPlaces {
    /** What came of asking whether the owner may break a block. */
    enum BreakAnswer {
        NO,
        YES,
        /** The block may go, but its drops may not fall: a plugin gives them out itself, or wants none. */
        YES_WITHOUT_DROPS
    }

    /**
     * What came of asking whether the owner may plant.
     *
     * @param seedSpent true if a listener broke the plant that stood there for the question, or made something else of
     *     it, a tree for one: what it grew from has gone with it, whatever the answer
     */
    record PlantAnswer(boolean allowed, boolean seedSpent) {
        /** Refused, and nothing has become of the seed. */
        public static final PlantAnswer NO = new PlantAnswer(false, false);
    }

    /** Why a place is refused, as far as an event tells: it does not say which plugin refused. */
    String WHY_REFUSED = NoWayNotice.WHY_REFUSED;

    /** Why a companion waits ({@link #mustWaitToAskAbout}): the end of the one line in its log as a wait begins. */
    String WHY_IT_WAITS = "its owner is dead, and nobody is asked until they are alive";

    /**
     * False while the owner cannot be asked about this block: they are offline or in another world. Every question
     * below is then answered no, also if they went while it was asked, as a listener may have judged the place they
     * went to. Asks nobody, so nothing changes while it is answered.
     */
    boolean canBeAskedAbout(Block block);

    /** True if the owner may use this block as a player does with a right click: open it, put in, take out. */
    boolean mayUse(Block block);

    /**
     * True while the owner holds something that a click on a block would use, in place of using the block: the tools of
     * a protection plugin, or a sign. Another plugin reads their hand inside {@link #mayUse} and would start a claim or
     * put the sign up, so a companion at a door waits until it is put away (the owner, 2026-12-31).
     */
    default boolean holdsWhatAClickUses() {
        return false;
    }

    /**
     * True while the game ignores the owner's clicks, as it does a dead player's. Another plugin asked by then judges
     * a click that cannot happen, so a companion at a door waits, and an errand too ({@link #mustWaitToAskAbout}).
     */
    default boolean ignoresClicks() {
        return false;
    }

    /**
     * True while the owner is there to be asked about this block but dead. Whoever works there then raises no question
     * and waits where it stands, with nothing ended, told or remembered (HAL-DEF-38). To be looked at right before a
     * question, and again after a no: a listener may have killed the owner inside it, and that no is none. False for an
     * owner who left the server or is in another world, dead or not: for them the rule of {@link #canBeAskedAbout}
     * holds.
     */
    default boolean mustWaitToAskAbout(Block block) {
        return canBeAskedAbout(block) && ignoresClicks();
    }

    /**
     * Whether a yes to {@link #mayUse} still holds as far as the game itself goes, for whoever keeps one over a stay: a
     * yes ends when the owner becomes a spectator. No plugin is asked. True while the owner cannot be asked.
     */
    default boolean mayGoOnUsing(Block block) {
        return true;
    }

    /**
     * Whether the owner may break this block, and whether it then drops anything. The block is not broken by asking.
     */
    BreakAnswer mayBreak(Block block);

    /**
     * Whether the owner may plant this on this spot. The plant stands there while the plugins are asked, as they expect
     * of a block just placed, and is taken back afterwards, whatever the answer. {@code seed} is the one piece it grows
     * from: whoever asks has taken it out of the pack, as a listener can turn the plant into an item or a tree, and
     * gives it back unless it was planted or {@link PlantAnswer#seedSpent}.
     */
    PlantAnswer mayPlant(Block spot, BlockData plant, ItemStack seed);

    /**
     * Whether the owner may pick this item up off the ground. The item is not touched by asking: whoever asks looks at
     * it again afterwards, as a listener may have removed it, changed its stack or moved it. An owner who cannot be
     * asked, or who went while it was asked, gives {@link Answer#NO_ANSWER}: a no for now, and no refusal.
     */
    Answer mayTake(Item item);

    /**
     * "Ada may not use the furnace here: this place is protected, or you may not build here", without its full stop.
     */
    static String mayNot(String who, String deed) {
        return who + " may not " + deed + " here: " + WHY_REFUSED;
    }

    /** The same for an owner who cannot be asked, which says nothing of the place: without its full stop too. */
    static String mayNotWhileAway(String who, String deed) {
        return who + " may not " + deed + " here while you are away: what you may do here can only be asked while you"
                + " are"
                + " in this world";
    }

    /**
     * For a job refused on resume after it had put items in: how many of what it put in, in the order given, as it does
     * not look inside again to see what is there now. Counts of 0 are left out; with nothing put in it is empty.
     */
    static String putInBefore(Map<String, Integer> putIn) {
        String left = putIn.entrySet().stream().filter(item -> item.getValue() > 0)
                .map(item -> item.getValue() + " " + item.getKey()).collect(Collectors.joining(", "));
        return left.isEmpty() ? "" : " Put in before: " + left + ".";
    }

    /**
     * What the owner is told, once per job, when a place is refused: "Ada may not use the furnace here: this place is
     * protected, or you may not build here." The thing is the one the companion was to use, with its article.
     */
    static String refusal(String companionName, String thing) {
        return mayNot(companionName, "use " + thing) + ".";
    }

    /** The same, with what the companion had put in before ({@link #putInBefore}). */
    static String refusal(String companionName, String thing, Map<String, Integer> putIn) {
        return refusal(companionName, thing) + putInBefore(putIn);
    }

    /** The same for an owner who cannot be asked: "Ada may not use the furnace here while you are away: ...". */
    static String refusalWhileAway(String companionName, String thing, Map<String, Integer> putIn) {
        return mayNotWhileAway(companionName, "use " + thing) + "." + putInBefore(putIn);
    }
}
