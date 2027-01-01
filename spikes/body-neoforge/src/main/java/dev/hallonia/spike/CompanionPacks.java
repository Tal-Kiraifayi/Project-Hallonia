package dev.hallonia.spike;

import dev.hallonia.spike.core.Carried;
import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.Nourishment;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.PackRules;
import dev.hallonia.spike.core.SessionCompanion;
import dev.hallonia.spike.core.SessionListener;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Gives each companion the session tells of its owner's pack to wear and to eat from, with the hunger and health that
 * are stored with it, and opens the pack's screen at its owner's right click. The pack is its owner's ({@link
 * ModOwner#pack}) and is asked for each time, so a new login of theirs is answered with what that login holds.
 *
 * @platform.neoforge pack-opens: PlayerInteractEvent.EntityInteract, cancelled for an owner's main hand on their own
 *     companion's body, and ServerPlayer#openMenu. Anyone else's click is left to the game, which does nothing with a
 *     mannequin. A sneaking owner's click is taken, as on Paper, and opens nothing: the mod has no request screen. Read
 *     in the 26.3 source, not run yet: Hypothesis (pack_opens_for_its_owner_alone).
 */
final class CompanionPacks implements SessionListener<ModOwner, SessionCompanion<MannequinBody>> {
    private final String companionName;
    private final Map<UUID, OwnersPack> packs = new HashMap<>();

    CompanionPacks(String companionName) {
        this.companionName = companionName;
    }

    @Override
    public void made(UUID ownerId, SessionCompanion<MannequinBody> companion, OwnerSeat<ModOwner> owner, Made how) {
        OwnersPack pack = new OwnersPack(companion, owner);
        OwnersPack before = packs.put(ownerId, pack);
        companion.carries(pack);
        if (how == Made.REPLACED && before != null) {
            pack.nourishment.takesOver(before.nourishment);
        } else {
            pack.nourishment.isAsItWent(pack.fedFrom.condition().now());
        }
        pack.fedFrom.condition().isAskedOf(pack.nourishment::condition);
    }

    @Override
    public void ended(UUID ownerId, Ended how) {
        // A replaced one's stays until its replacement, told of next, has taken over its hunger.
        OwnersPack pack = how == Ended.REPLACED ? packs.get(ownerId) : packs.remove(ownerId);
        if (pack != null) {
            pack.ends();
        }
    }

    @Override
    public void isBack(UUID ownerId) {
        OwnersPack pack = packs.get(ownerId);
        if (pack != null) {
            pack.isFedFromItsOwnersPackNow();
        }
    }

    /** The hunger and meals of this owner's companion, for the checks. */
    Optional<Nourishment<MannequinBody, ItemStack>> nourishmentOf(UUID ownerId) {
        return Optional.ofNullable(packs.get(ownerId)).map(pack -> pack.nourishment);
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
                    new PackMenu(id, inventory, items, door, theirs),
                    Component.literal(PackRules.title(companionName))));
        }
    }

    /** The pack as one companion wears it. It shuts with that companion: the next one has a part of its own. */
    private static final class OwnersPack implements Carried<MannequinBody>, PackMenu.Host {
        private final SessionCompanion<MannequinBody> companion;
        private final OwnerSeat<ModOwner> owner;
        private final Nourishment<MannequinBody, ItemStack> nourishment;
        private final FoodGauge gauge = new FoodGauge();
        /** The pack whose record holds this companion's condition: of the login it was last given. */
        private CompanionPack fedFrom;
        private boolean isOpen = true;
        private boolean clicked;

        OwnersPack(SessionCompanion<MannequinBody> companion, OwnerSeat<ModOwner> owner) {
            this.companion = companion;
            this.owner = owner;
            this.fedFrom = items();
            this.nourishment = companion.eats(new PackLarder(this::items), new FoodItems(),
                    body -> new HungryMannequin(body, this::dress));
        }

        CompanionPack items() {
            return owner.login().pack();
        }

        /** Copies, never the pack's own stacks: what the game does to a worn stack must not reach the pack. */
        @Override
        public void dress(MannequinBody body) {
            CompanionPack items = items();
            for (PackRules.Worn worn : PackRules.Worn.values()) {
                EquipmentSlot slot = CompanionPack.slotOf(worn);
                ItemStack item = items.getItem(worn.index());
                if (!ItemStack.matches(item, body.mannequin().getItemBySlot(slot))) {
                    body.mannequin().setItemSlot(slot, item.copy());
                }
            }
        }

        /** Its last condition is kept in the record, with its meal's piece back in the pack or beside it. */
        void ends() {
            shuts();
            try {
                nourishment.stopEatingAndKeep();
            } finally {
                fedFrom.condition().staysAs(nourishment.condition());
            }
        }

        /** A new login of its owner's brings a record of its own, read from their file, which has the word. */
        void isFedFromItsOwnersPackNow() {
            CompanionPack now = items();
            if (now == fedFrom) {
                return;
            }
            fedFrom.condition().staysAs(nourishment.condition());
            nourishment.becomes(now.condition().now());
            now.condition().isAskedOf(nourishment::condition);
            fedFrom = now;
        }

        @Override
        public boolean wasClicked() {
            boolean was = clicked;
            clicked = false;
            return was;
        }

        @Override
        public boolean isOpen() {
            return isOpen;
        }

        @Override
        public ItemStack gauge() {
            Hunger hunger = nourishment.hunger();
            return gauge.at(hunger.foodLevel(), hunger.saturation(), nourishment.hasTheHungerEffect());
        }

        @Override
        public void isClicked() {
            clicked = true;
        }

        @Override
        public void opens() {
            isOpen = true;
            isFedFromItsOwnersPackNow();
        }

        @Override
        public void shuts() {
            isOpen = false;
        }
    }
}
