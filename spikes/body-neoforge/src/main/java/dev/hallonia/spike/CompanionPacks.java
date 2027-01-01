package dev.hallonia.spike;

import dev.hallonia.spike.core.Carried;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.PackRules;
import dev.hallonia.spike.core.SessionCompanion;
import dev.hallonia.spike.core.SessionListener;
import dev.hallonia.spike.core.SessionLog;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Gives each companion the session tells of its owner's pack to wear, and opens the pack's screen at its owner's right
 * click. The pack is its owner's ({@link ModOwner#pack}) and is asked for each time, so a new login of theirs is
 * answered with what that login holds.
 *
 * @platform.neoforge pack-opens: PlayerInteractEvent.EntityInteract, cancelled for an owner's main hand on their own
 *     companion's body, and ServerPlayer#openMenu. Anyone else's click is left to the game, which does nothing with a
 *     mannequin. A sneaking owner's click is taken, as on Paper, and opens nothing: the mod has no request screen. Read
 *     in the 26.3 source, not run yet: Hypothesis (pack_opens_for_its_owner_alone).
 */
final class CompanionPacks implements SessionListener<ModOwner, SessionCompanion<MannequinBody>> {
    private final String companionName;
    private final SessionLog log;
    private final Map<UUID, OwnersPack> packs = new HashMap<>();

    CompanionPacks(String companionName, SessionLog log) {
        this.companionName = companionName;
        this.log = log;
    }

    @Override
    public void made(UUID ownerId, SessionCompanion<MannequinBody> companion, OwnerSeat<ModOwner> owner, Made how) {
        OwnersPack pack = new OwnersPack(companion, owner);
        packs.put(ownerId, pack);
        companion.carries(pack);
    }

    @Override
    public void ended(UUID ownerId, Ended how) {
        OwnersPack pack = packs.remove(ownerId);
        if (pack != null) {
            pack.shuts();
        }
    }

    /** A companion that waits for its owner's second login: until then its owner can be asked nothing. */
    @Override
    public void waits(UUID ownerId) {
        packs.get(ownerId).ownerIsAway = true;
    }

    @Override
    public void isBack(UUID ownerId) {
        OwnersPack pack = packs.get(ownerId);
        pack.ownerIsAway = false;
        pack.tellingThrew = false;
    }

    /**
     * Each owner who is here, once in a login. For a tick, since a tick comes after the join's welcome. A telling that
     * throws is tried again on the next tick, as on Paper, and the log has the first throw only.
     */
    void tellWhatCouldNotBeRead() {
        packs.forEach((ownerId, pack) -> {
            if (pack.ownerIsAway) {
                return;
            }
            try {
                tellWhatCouldNotBeRead("owner " + ownerId, pack);
            } catch (RuntimeException untold) {
                if (!pack.tellingThrew) {
                    pack.tellingThrew = true;
                    log.trouble("an owner could not be told what of their saved pack cannot be read; it is tried again"
                            + " each tick", untold);
                }
            }
        });
    }

    private void tellWhatCouldNotBeRead(String ownerInTheLog, OwnersPack pack) {
        CompanionPack items = pack.items();
        items.whatCouldNotBeRead().ifPresent(unread -> {
            if (pack.inTheLog != unread) {
                pack.inTheLog = unread;
                log.line(unread.forTheLog(ownerInTheLog));
            }
            pack.owner.tell(unread.forItsOwner(companionName));
            items.isToldOf();
        });
    }

    void onRightClick(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        OwnersPack theirs = packs.get(player.getUUID());
        if (event.getHand() != InteractionHand.MAIN_HAND || theirs == null
                || theirs.companion.body().filter(body -> body.mannequin() == event.getTarget()).isEmpty()) {
            return;
        }
        event.setCanceled(true);
        if (theirs.isOpen && !player.isShiftKeyDown()) {
            CompanionPack items = theirs.items();
            PackDoor door = new PackDoor(items, player.registryAccess(), companionName);
            player.openMenu(new SimpleMenuProvider((id, inventory, opener) ->
                    new PackMenu(id, inventory, items, door, () -> theirs.isOpen),
                    Component.literal(PackRules.title(companionName))));
        }
    }

    /** The pack as one companion wears it. It shuts with that companion: the next one has a part of its own. */
    private static final class OwnersPack implements Carried<MannequinBody> {
        private final SessionCompanion<MannequinBody> companion;
        private final OwnerSeat<ModOwner> owner;
        private boolean isOpen = true;
        private boolean ownerIsAway;
        private boolean tellingThrew;
        /** What the log has a line of already; null if nothing. A new login's pack brings another. */
        private UnreadPack inTheLog;

        OwnersPack(SessionCompanion<MannequinBody> companion, OwnerSeat<ModOwner> owner) {
            this.companion = companion;
            this.owner = owner;
        }

        CompanionPack items() {
            return owner.login().pack();
        }

        /**
         * The body holds the pack's own stacks, so what the game or another mod takes from them, as a totem that saved
         * it, is gone from the pack at once. Only of what wears does it hold a copy: a companion's gear does not wear.
         */
        @Override
        public void dress(MannequinBody body) {
            Mannequin mannequin = body.mannequin();
            CompanionPack items = items();
            for (PackRules.Worn worn : PackRules.Worn.values()) {
                EquipmentSlot slot = CompanionPack.slotOf(worn);
                ItemStack item = items.getItem(worn.index());
                ItemStack onTheBody = mannequin.getItemBySlot(slot);
                boolean asACopy = item.isEmpty() || wears(item);
                if (asACopy ? !ItemStack.matches(item, onTheBody) : item != onTheBody) {
                    mannequin.setItemSlot(slot, asACopy ? item.copy() : item);
                }
            }
        }

        /** Not one that saves its holder from death: the game takes that one, whether or not it can wear. */
        private static boolean wears(ItemStack item) {
            return item.isDamageableItem() && !item.has(DataComponents.DEATH_PROTECTION);
        }

        @Override
        public void opens() {
            isOpen = true;
        }

        @Override
        public void shuts() {
            isOpen = false;
        }
    }
}
