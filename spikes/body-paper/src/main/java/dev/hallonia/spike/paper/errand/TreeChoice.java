package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.Article;
import dev.hallonia.spike.core.KeptTrees;
import dev.hallonia.spike.core.Plural;
import dev.hallonia.spike.paper.world.Tree;

/**
 * Whether the companion starts on a tree, decided before it walks there, in this order. It leaves standing a
 * tree someone has put something on ({@link PlayerFixtures}). It leaves a tree whose trunk is tall enough to
 * be kept: the owner keeps the giant trees and culls the small ones ({@link KeptTrees}). And it takes a tree
 * whole or not at all: it leaves one with a log it could not cut from the ground, such as a high branch,
 * since cutting the rest would leave that log hanging in the air. Climbing to reach a higher log is not part
 * of this.
 */
final class TreeChoice {
    /** Why a tree is left standing: a few words for the log, and a sentence for the owner. */
    record Refusal(String forLog, String forOwner) {
    }

    private TreeChoice() {
    }

    /** Null if it may take the tree; otherwise why not. {@code name} and {@code eyeHeight} are the companion's. */
    static Refusal refusal(String name, Tree tree, double eyeHeight) {
        String fixture = PlayerFixtures.firstOn(tree);
        if (fixture != null) {
            return new Refusal("it has " + Article.of(fixture) + " on it",
                    "it has " + Article.of(fixture) + " on it, so someone is using it");
        }
        int trunkHeight = tree.trunkHeight();
        if (KeptTrees.isKept(trunkHeight)) {
            return new Refusal("trunk " + trunkHeight + " logs tall, kept",
                    "its trunk is " + trunkHeight + " logs tall, and trees of " + KeptTrees.SHORTEST_KEPT_TRUNK
                            + " or more are kept");
        }
        int logs = tree.logs().size();
        int inReach = tree.logsInReachFromGround(eyeHeight);
        if (inReach < logs) {
            return new Refusal(Plural.of(logs, "log") + ", " + inReach + " in reach from the ground",
                    "it has " + Plural.of(logs, "log") + " and " + name + " can reach " + inReach
                            + " from the ground. They only take a tree they can take whole");
        }
        return null;
    }
}
