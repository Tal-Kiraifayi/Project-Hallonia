package dev.hallonia.spike;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.TriState;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * A stand-in for a protection mod, the twin of the Paper checks' class of this name: it refuses only the right click of
 * this owner, with the main hand, on the one block it guards. Any other click of the owner's is left alone and noted as
 * a stray, so that a wrong question changes the check's result, not the mod's. Another player's clicks pass.
 */
final class RefusesOwner {
    private final UUID owner;
    private final BlockPos guarded;
    private Consumer<PlayerInteractEvent.RightClickBlock> refusal;
    private int refusals;
    private int allowed;
    private final List<String> strays = new ArrayList<>();
    private Runnable duringTheAsk = () -> {
    };

    /** It allows until it is told to {@link #refuse} or to {@link #denyTheBlock}. */
    RefusesOwner(UUID owner, BlockPos guarded) {
        this.owner = owner;
        this.guarded = guarded;
    }

    /** From now on it cancels the click. */
    void refuse() {
        refusal = click -> click.setCanceled(true);
    }

    /** From now on it leaves the click uncancelled and only denies the use of the block. */
    void denyTheBlock() {
        refusal = click -> click.setUseBlock(TriState.FALSE);
    }

    /** What another mod's listener does inside the question, once, as the next right question comes in. */
    void duringTheNextAsk(Runnable listenersWork) {
        duringTheAsk = listenersWork;
    }

    int refusals() {
        return refusals;
    }

    int allowed() {
        return allowed;
    }

    /** What else of the owner's it heard: none if the companion asked only the right question. */
    List<String> strays() {
        return strays;
    }

    void onClick(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getEntity().getUUID().equals(owner)) {
            return;
        }
        if (event.getHand() != InteractionHand.MAIN_HAND || !event.getPos().equals(guarded)) {
            strays.add(event.getHand() + " on " + event.getPos().toShortString());
            return;
        }
        Runnable work = duringTheAsk;
        duringTheAsk = () -> {
        };
        work.run();
        if (refusal != null) {
            refusals++;
            refusal.accept(event);
        } else {
            allowed++;
        }
    }
}
