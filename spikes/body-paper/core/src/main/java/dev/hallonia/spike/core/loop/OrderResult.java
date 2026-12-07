package dev.hallonia.spike.core.loop;

import java.util.List;

/**
 * What the game's entry point did with an order (loop contract, section 3): the outcome, the effects in the order they
 * happened, and the lines the owner was told while it was applied, in the order sent, as plain text.
 */
public record OrderResult(Outcome outcome, List<Effect> effects, List<String> saidToOwner) {
    public OrderResult {
        effects = List.copyOf(effects);
        saidToOwner = List.copyOf(saidToOwner);
    }
}
