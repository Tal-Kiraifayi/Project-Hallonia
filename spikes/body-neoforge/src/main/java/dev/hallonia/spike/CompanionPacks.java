package dev.hallonia.spike;

import dev.hallonia.spike.core.Carried;
import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.Nourishment;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.PackRules;
import dev.hallonia.spike.core.SessionCompanion;
import dev.hallonia.spike.core.SessionListener;
import dev.hallonia.spike.core.SessionLog;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Gives each companion the session tells of its owner's pack to wear and to eat from, with the hunger and health that
 * are stored with it, opens the pack's screen at its owner's right click, and takes into it what a dispenser puts on
 * the body. The pack is its owner's ({@link ModOwner#pack}) and is asked for each time, so a new login of theirs is
 * answered with what that login holds.
 *
 * @platform.neoforge pack-opens: PlayerInteractEvent.EntityInteract, cancelled for an owner's main hand on their own
 *     companion's body, and ServerPlayer#openMenu. Anyone else's click is left to the game, which does nothing with a
 *     mannequin. A sneaking owner's click is taken, as on Paper, and opens nothing: the mod has no request screen. Read
 *     in the 26.3 source; Tested headless by pack_opens_for_its_owner_alone (GitHub run 53094152712): the off hand and
 *     a sneaking
 *     click opened nothing, and two owners each had their own screen.
 * @platform.neoforge dispenser-armour: NeoForge has no event of a dispenser's equipping. The game itself says "equip"
 *     in the call in which a body's slot is set (LivingEntity#onEquipItem, ServerLevel#gameEvent, heard as
 *     VanillaGameEvent), not by whom, and not before the body's first tick: a piece put on that early is found at the
 *     next dressing. So whatever else puts a piece on a bare slot of the body, as /item does, gives it to the pack too.
 *     Read in the 26.3 and NeoForge 26.3.0.119 source; Tested headless for a dispenser (the dispenser_armour_ checks,
 *     GitHub run 53103259403), one put on before the body's first tick too (dispenser_armour_goes_into_the_pack). Not
 *     run, Hypothesis: a piece from /item or another mod, and that an early piece is lost at a leave before dressing.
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
            pack.ends(how);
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
        pack.isFedFromItsOwnersPackNow();
    }

    /**
     * Before a leave for a second login, which {@link #ended} is not told of: the file the new login is read from is
     * written after this, so a meal's piece goes to its owner now and is there once.
     */
    void ownerLeaves(UUID ownerId) {
        OwnersPack pack = packs.get(ownerId);
        if (pack != null) {
            pack.itsMealEnds();
        }
    }

    /** The hunger and meals of this owner's companion, for the checks. */
    Optional<Nourishment<MannequinBody, ItemStack>> nourishmentOf(UUID ownerId) {
        return Optional.ofNullable(packs.get(ownerId)).map(pack -> pack.nourishment);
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
        items.condition().sayWhyItWasSetAside(why -> log.line("the stored hunger and health of " + ownerInTheLog
                + " could not be read and are taken as full; they are kept in the record as they were: " + why));
        items.whatCouldNotBeRead().ifPresent(unread -> {
            if (pack.inTheLog != unread) {
                pack.inTheLog = unread;
                log.line(unread.forTheLog(ownerInTheLog));
                unread.error().ifPresent(why -> log.line(why.line()));
            }
            pack.owner.tell(unread.forItsOwner(companionName));
            items.isToldOf();
        });
    }

    void onRightClick(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        OwnersPack theirs = packs.get(player.getUUID());
        if (event.getHand() != InteractionHand.MAIN_HAND || theirs == null || !theirs.isOn(event.getTarget())) {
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

    /** Something was put on a body: of a companion's, what the pack did not put there goes into it, in this call. */
    void onPutOn(VanillaGameEvent event) {
        if (event.getVanillaEvent().value() == GameEvent.EQUIP.value() && event.getCause() instanceof Mannequin body) {
            packs.values().stream().filter(pack -> pack.isOn(body)).forEach(pack -> pack.takesInWhatWasPutOn(body));
        }
    }

    /** The pack as one companion wears it. It shuts with that companion: the next one has a part of its own. */
    private final class OwnersPack implements Carried<MannequinBody>, PackMenu.Host {
        private final SessionCompanion<MannequinBody> companion;
        private final OwnerSeat<ModOwner> owner;
        private final Nourishment<MannequinBody, ItemStack> nourishment;
        private final FoodGauge gauge = new FoodGauge();
        /** The slots the last dressing left empty on the body: what lies there since, someone else put on. */
        private final Set<PackRules.Worn> leftBare = EnumSet.noneOf(PackRules.Worn.class);
        /** The pack whose record holds this companion's condition: of the login it was last given. */
        private CompanionPack fedFrom;
        private boolean isOpen = true;
        private boolean clicked;
        private boolean ownerIsAway;
        private boolean tellingThrew;
        /** What the log has a line of already; null if nothing. A new login's pack brings another. */
        private UnreadPack inTheLog;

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

        boolean isOn(Entity body) {
            return companion.body().filter(its -> its.mannequin() == body).isPresent();
        }

        /**
         * As if its owner had put it there. What the pack cannot take lies at the companion's feet: its slot was filled
         * since the last dressing, it is too heavy, or its owner is away, whose file is written. Not in the main hand,
         * which a meal uses, and which no armour is for.
         */
        void takesInWhatWasPutOn(Mannequin body) {
            for (PackRules.Worn worn : List.copyOf(leftBare)) {
                EquipmentSlot slot = CompanionPack.slotOf(worn);
                ItemStack piece = body.getItemBySlot(slot);
                if (!CompanionPack.isMadeFor(worn, piece)) {
                    continue;
                }
                if (hasRoomFor(piece, worn, body)) {
                    leftBare.remove(worn);
                    items().setItem(worn.index(), wears(piece) ? piece.copy() : piece);
                } else {
                    body.setItemSlot(slot, ItemStack.EMPTY);
                    drop(piece, body);
                }
            }
        }

        private boolean hasRoomFor(ItemStack piece, PackRules.Worn worn, Mannequin body) {
            return !ownerIsAway && items().getItem(worn.index()).isEmpty()
                    && new PackDoor(items(), body.registryAccess(), companionName).refusal(List.of(piece), List.of())
                            .isEmpty();
        }

        /** Contained: this is in the middle of a dispenser's own tick. */
        private void drop(ItemStack piece, Mannequin body) {
            try {
                ItemDrop.atTheFeetOf(body, piece);
            } catch (RuntimeException refused) {
                log.trouble("what was put on a companion could not be laid on the ground and is gone", refused);
            }
        }

        /**
         * The body holds the pack's own stacks, so what the game or another mod takes from them, as a totem that saved
         * it, is gone from the pack at once. Only of what wears does it hold a copy: a companion's gear does not wear.
         */
        @Override
        public void dress(MannequinBody body) {
            Mannequin mannequin = body.mannequin();
            takesInWhatWasPutOn(mannequin);
            leftBare.clear(); // what is put on from here on is the pack's own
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
            for (PackRules.Worn worn : PackRules.Worn.values()) {
                if (worn != PackRules.Worn.MAIN_HAND && items.getItem(worn.index()).isEmpty()) {
                    leftBare.add(worn);
                }
            }
        }

        /** The piece goes back into the pack; with no room there to its owner, as on Paper. */
        void itsMealEnds() {
            nourishment.stopEatingAndGive((piece, refused) -> owner.login().take(piece, refused));
        }

        /** Its last condition is kept in the record. Only one that is replaced keeps a piece: the next one has it. */
        void ends(Ended how) {
            shuts();
            try {
                if (how == Ended.REPLACED) {
                    nourishment.stopEatingAndKeep();
                } else {
                    itsMealEnds();
                }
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

        /** Not one that saves its holder from death: the game takes that one, whether or not it can wear. */
        private static boolean wears(ItemStack item) {
            return item.isDamageableItem() && !item.has(DataComponents.DEATH_PROTECTION);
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
