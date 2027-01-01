package dev.hallonia.spike.paper.pack;

import dev.hallonia.spike.core.Eater;
import dev.hallonia.spike.core.Foods;
import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.Larder;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.UseRemainder;
import io.papermc.paper.datacomponent.item.consumable.ConsumeEffect;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * The core's {@link dev.hallonia.spike.core.Meal} over a mannequin and its {@link CompanionPack}: every rule of when a
 * meal starts and ends, and where its piece goes, is there; here is what the game does for it.
 *
 * @platform.paper eating: startUsingItem(EquipmentSlot.HAND) starts the meal; hasActiveItem turning false ends it. Tested.
 * @platform.neoforge eating: The game's startUsingItem(InteractionHand.MAIN_HAND) and isUsingItem. Untested.
 * @platform.paper food-remainder: item.getData(DataComponentTypes.USE_REMAINDER).transformInto(). Tested.
 * @platform.neoforge food-remainder: stack.get(DataComponents.USE_REMAINDER).convertInto(). Not built.
 */
public final class Meal {
    private final CompanionPack pack;
    private final dev.hallonia.spike.core.Meal<ItemStack> rules;

    public Meal(CompanionPack pack, Hunger hunger, Consumer<String> say, String name, Consumer<String> tellOwner) {
        this.pack = pack;
        this.rules = new dev.hallonia.spike.core.Meal<>(new PackLarder(pack), new GameFoods(), hunger, say, name,
                tellOwner);
    }

    /** Call every tick the companion is free to eat. {@link dev.hallonia.spike.core.Meal#tick}. */
    public void tick(Mannequin body) {
        rules.tick(new MannequinEater(body, pack));
    }

    public boolean isEating() {
        return rules.isEating();
    }

    /** {@link dev.hallonia.spike.core.Meal#keepUntilThereIsRoom}. */
    public void keepUntilThereIsRoom(ItemStack left) {
        rules.keepUntilThereIsRoom(left);
    }

    /** {@link dev.hallonia.spike.core.Meal#hasOnly}. */
    public void hasOnly(List<ItemStack> beside) {
        rules.hasOnly(beside);
    }

    /** Takes this very piece out of what is kept beside the pack; false if it is not there. */
    public boolean letsGoOf(ItemStack piece) {
        return rules.letsGoOf(piece);
    }

    public List<ItemStack> keptForThePack() {
        return rules.keptForThePack();
    }

    /** The piece in the hand while a meal is under way, taken out of the pack as it began; null: none. */
    public ItemStack inHand() {
        return rules.inHand().orElse(null);
    }

    /** What the companion whose place this one's takes still kept. */
    public void takeOver(Meal old) {
        rules.takeOver(old.rules);
    }

    /** {@link dev.hallonia.spike.core.Meal#interrupt(Eater)}. */
    public void interrupt(Mannequin body) {
        rules.interrupt(new MannequinEater(body, pack));
    }

    /** {@link dev.hallonia.spike.core.Meal#interrupt(Eater, Consumer)}. */
    public void interrupt(Mannequin body, Consumer<ItemStack> noRoom) {
        rules.interrupt(new MannequinEater(body, pack), noRoom);
    }

    private record PackLarder(CompanionPack pack) implements Larder<ItemStack> {
        @Override
        public Optional<ItemStack> firstFood(Predicate<ItemStack> wanted) {
            return Optional.ofNullable(pack.firstFood(wanted));
        }

        @Override
        public boolean takeOut(ItemStack piece) {
            boolean[] taken = {false};
            pack.moves().run(piece + " out of the pack, to be eaten",
                    () -> taken[0] = pack.getInventory().removeItem(piece.clone()).isEmpty(), pack.asItIs());
            return taken[0];
        }

        @Override
        public Collection<ItemStack> takeIn(ItemStack item) {
            return pack.takeIn(item);
        }

        @Override
        public boolean isInDoubt() {
            return pack.moves().inDoubt();
        }

        @Override
        public boolean isClosed() {
            return pack.standstill().isPresent();
        }
    }

    private static final class GameFoods implements Foods<ItemStack> {
        @Override
        public int nutrition(ItemStack food) {
            return food.getData(DataComponentTypes.FOOD).nutrition();
        }

        @Override
        public float saturation(ItemStack food) {
            return food.getData(DataComponentTypes.FOOD).saturation();
        }

        @Override
        public boolean isMedicine(ItemStack food) {
            return food.getData(DataComponentTypes.FOOD).canAlwaysEat() && !effectsOf(food).isEmpty();
        }

        @Override
        public Optional<ItemStack> remainderOf(ItemStack food) {
            return Optional.ofNullable(food.getData(DataComponentTypes.USE_REMAINDER)).map(UseRemainder::transformInto);
        }

        @Override
        public String name(ItemStack item) {
            return item.getType().name().toLowerCase(Locale.ROOT);
        }

        @Override
        public ItemStack copyOf(ItemStack item) {
            return item.clone();
        }
    }

    private record MannequinEater(Mannequin body, CompanionPack pack) implements Eater<ItemStack> {
        @Override
        public double health() {
            return body.getHealth();
        }

        @Override
        public float greatestHealth() {
            return (float) body.getAttribute(Attribute.MAX_HEALTH).getValue();
        }

        @Override
        public void startEating(ItemStack piece) {
            body.getEquipment().setItemInMainHand(piece);
            body.startUsingItem(EquipmentSlot.HAND);
        }

        @Override
        public boolean isUsingAnItem() {
            return body.hasActiveItem();
        }

        @Override
        public void stopUsing() {
            body.clearActiveItem();
        }

        @Override
        public boolean handIsEmptyOrHolds(Optional<ItemStack> remainder) {
            ItemStack inHand = body.getEquipment().getItemInMainHand();
            return inHand.isEmpty() || inHand.isSimilar(remainder.orElse(null));
        }

        @Override
        public boolean hasAllEffectsOf(ItemStack food) {
            return effectsOf(food).stream().allMatch(body::hasPotionEffect);
        }

        @Override
        public List<String> effectsNowOn(ItemStack food) {
            return effectsOf(food).stream()
                    .filter(body::hasPotionEffect)
                    .map(type -> type.getKey().getKey())
                    .toList();
        }

        @Override
        public void dress() {
            pack.dress(body);
        }

        @Override
        public void drop(ItemStack item) {
            PackHandOver.drop(body.getLocation(), item);
        }
    }

    /** The status effects a food gives when eaten, whatever their chance. */
    private static List<PotionEffectType> effectsOf(ItemStack item) {
        Consumable consumable = item.getData(DataComponentTypes.CONSUMABLE);
        if (consumable == null) {
            return List.of();
        }
        return consumable.consumeEffects().stream()
                .filter(ConsumeEffect.ApplyStatusEffects.class::isInstance)
                .flatMap(effect -> ((ConsumeEffect.ApplyStatusEffects) effect).effects().stream())
                .map(PotionEffect::getType)
                .toList();
    }
}
