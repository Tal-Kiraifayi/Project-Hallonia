package dev.hallonia.spike.paper.companion;

import dev.hallonia.spike.core.StartMode;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.pack.CompanionPack;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * What a new companion starts with, stated by the mode it starts in (owner decision of 2026-12-29, relayed): the demo
 * and the checks give the iron kit and the 8 bread, a normal start gives nothing. A companion that is not new (one that
 * takes the place of another, one made fresh, one as its record has it) never goes through here. The operator's own
 * {@code /companion kit} is not here either: it stays, as a command.
 */
public enum StartingItems {
    /** The iron kit and 8 bread: the demo's and the checks' companions, which the checks and the test servers rely on. */
    KIT_AND_BREAD {
        @Override
        public void give(CompanionPack pack, Owner owner, Consumer<String> say) {
            pack.giveIronKit(owner, say);
            pack.giveRations();
        }

        @Override
        public Optional<CompanionPack> replacementPack(String name, Owner owner, Consumer<String> say) {
            CompanionPack staged = new CompanionPack(name);
            give(staged, owner, say);
            return Optional.of(staged);
        }
    },
    /**
     * Empty hands and an empty pack. A login with no record sets the pack to empty, as the kit used to replace it: what
     * a player handed over and the quit save lost is then in no second place (owner ruling of 2026-12-26, nothing
     * doubled). A companion with a record keeps what the record has.
     */
    NOTHING {
        @Override
        public void give(CompanionPack pack, Owner owner, Consumer<String> say) {
        }

        @Override
        public Optional<CompanionPack> replacementPack(String name, Owner owner, Consumer<String> say) {
            return Optional.of(new CompanionPack(name));
        }
    };

    /** The one place a mode says what its new companions start with. */
    public static StartingItems of(StartMode mode) {
        return mode == StartMode.NORMAL ? NOTHING : KIT_AND_BREAD;
    }

    /** Puts a new companion's starting items into its own, new pack. */
    public abstract void give(CompanionPack pack, Owner owner, Consumer<String> say);

    /** The pack a companion that starts anew, with no record, gets in place of the one it has. */
    public abstract Optional<CompanionPack> replacementPack(String name, Owner owner, Consumer<String> say);
}
