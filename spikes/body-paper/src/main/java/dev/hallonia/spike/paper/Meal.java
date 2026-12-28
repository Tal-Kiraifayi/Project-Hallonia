package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.EachTried;
import dev.hallonia.spike.core.GiveBack;
import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.HungerAppetite;
import dev.hallonia.spike.core.HungerRules;
import dev.hallonia.spike.core.MealTrouble;
import dev.hallonia.spike.core.TickParts;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.FoodProperties;
import io.papermc.paper.datacomponent.item.UseRemainder;
import io.papermc.paper.datacomponent.item.consumable.ConsumeEffect;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Eating from the pack. The companion takes one piece out of the pack into its main hand and uses it, and
 * the game runs the meal as it does for a player: the animation, the sound, the piece used up, and the
 * food's own status effects. The piece is in the hand or in the pack and never in both: a meal that is cut
 * short puts it back. The game feeds only players, so the food level and saturation the item gives go to the
 * companion's {@link Hunger} here. When it chooses to eat is in {@link HungerAppetite}. Eating gives no
 * health by itself: healing comes from being well fed.
 *
 * <p>An error never costs the companion its things or stops it for good. Whenever a meal ends (eaten, cut short, or
 * given up) the meal is taken out of hand first, and then each step runs on its own: the leftover or the piece into
 * the pack (dropped at its feet if the pack has no room or throws; as the companion leaves by itself its owner gets it
 * instead, and what nobody takes is kept for the pack), the food points, the line, the hands dressed from the pack. The
 * first throw goes on to the caller, later ones added to it as suppressed. A start that throws gives the piece back at
 * once. If reading whether the meal was eaten throws on a tick, the meal stays in hand and is read again. After
 * {@link MealTrouble#MEAL_TRIES} tries that threw, with no meal eaten between them, a piece in hand goes back and the
 * meal rests ({@link MealTrouble#MEAL_REST_TICKS} asks), and the owner is told once.
 *
 * @platform.both eating: The game runs a meal for any living entity and feeds only players, so the food
 *     level and saturation a meal gives a companion are Hallonia's to add on both platforms. Tested on Paper.
 * @platform.paper eating: startUsingItem(EquipmentSlot.HAND) starts the meal; hasActiveItem turning false ends it. Tested.
 * @platform.neoforge eating: The game's startUsingItem(InteractionHand.MAIN_HAND) and isUsingItem. Untested.
 * @platform.both food-effects: The game applies a food's own effects (a golden apple's Regeneration and
 *     Absorption, rotten flesh's Hunger with its 80% chance) to any living entity at the end of the meal, so
 *     the adapter adds none. Tested on Paper.
 * @platform.both food-remainder: The game leaves what a food turns into (a stew's bowl) in the hand that
 *     ate it. The adapter moves it to the pack. Tested on Paper.
 * @platform.paper food-remainder: item.getData(DataComponentTypes.USE_REMAINDER).transformInto(). Tested.
 * @platform.neoforge food-remainder: stack.get(DataComponents.USE_REMAINDER).convertInto(). Not built.
 */
final class Meal {
    private final CompanionPack pack;
    private final Hunger hunger;
    private final Consumer<String> say;
    private final String name;
    private final Consumer<String> tellOwner;
    /** The count and the rest belong to this meal, so a new body does not reset them. */
    private final MealTrouble trouble = new MealTrouble();
    private ItemStack food;
    /** What was left of a meal and nobody took as its companion left by itself; see {@link #keepUntilThereIsRoom}. */
    private final List<ItemStack> keptForThePack = new ArrayList<>();

    Meal(CompanionPack pack, Hunger hunger, Consumer<String> say, String name, Consumer<String> tellOwner) {
        this.pack = pack;
        this.hunger = hunger;
        this.say = say;
        this.name = name;
        this.tellOwner = tellOwner;
    }

    /** Call every tick the companion is free to eat. Not tried while the meal rests, or with items in doubt. */
    void tick(Mannequin body) {
        if (pack.moves().inDoubt()) {
            return;
        }
        TickParts parts = new TickParts();
        parts.run(this::putInThePackWhatWasKept);
        parts.run(() -> eat(body));
        parts.finish();
    }

    private void eat(Mannequin body) {
        if (!trouble.mayTry()) {
            return;
        }
        boolean eaten = false;
        try {
            if (food == null) {
                begin(body);
                return;
            }
            if (body.hasActiveItem()) {
                return;
            }
            eaten = wasEaten(body);
            finish(body, eaten);
        } catch (RuntimeException threw) {
            // A meal that was eaten is no failed try, whatever threw after it.
            throw eaten ? threw : troubled(body, threw);
        }
    }

    boolean isEating() {
        return food != null;
    }

    /**
     * For what was left of a meal as the companion left by itself, with no room in the pack and none for its owner, or
     * as it stood still: it is kept here, and goes into the pack on the first tick the companion may eat and the pack
     * has room.
     */
    void keepUntilThereIsRoom(ItemStack left) {
        keptForThePack.add(left);
    }

    /**
     * What it has beside the pack from now on. What it had is dropped, a piece in its hand too, and given to nobody:
     * the stored record has the word, and holds them as they were (a second login, the record's page, section 10.2).
     */
    void hasOnly(List<ItemStack> beside) {
        food = null;
        keptForThePack.clear();
        keptForThePack.addAll(beside);
    }

    /** Takes this very piece out of what is kept beside the pack; false if it is not there. */
    boolean letsGoOf(ItemStack piece) {
        return keptForThePack.remove(piece);
    }

    List<ItemStack> keptForThePack() {
        return List.copyOf(keptForThePack);
    }

    /** The piece in the hand while a meal is under way, taken out of the pack as it began; null: none. */
    ItemStack inHand() {
        return food == null ? null : food.clone();
    }

    /** What the companion whose place this one's takes still kept. */
    void takeOver(Meal old) {
        keptForThePack.addAll(old.keptForThePack);
        old.keptForThePack.clear();
    }

    private void putInThePackWhatWasKept() {
        // One at a time, each off the list as it goes in: a throw at a later one must not put it in again.
        for (int left = keptForThePack.size(); left > 0; left--) {
            ItemStack piece = keptForThePack.removeFirst();
            try {
                keptForThePack.addAll(pack.takeIn(piece));
            } catch (GiveBack.UndoFailed inDoubt) {
                throw inDoubt;
            } catch (RuntimeException | Error nothingWentIn) {
                keptForThePack.addFirst(piece);
                throw nothingWentIn;
            }
        }
    }

    /**
     * Call when something more urgent than eating comes up. A meal the game has already finished counts as
     * eaten: its effects are on the body by then, so the piece is used up and the food is added. The meal is over after
     * this whatever throws: one that cannot be read was not seen to be eaten, so its piece goes back.
     */
    void interrupt(Mannequin body) {
        interrupt(body, left -> dropOrKeep(left, body));
    }

    /**
     * As {@link #interrupt(Mannequin)}, for a companion whose body is about to go, or whose record has had its last
     * write: what finds no room in the pack, or the whole of it if the pack throws, is given to {@code noRoom} and not
     * dropped at the companion's feet.
     */
    void interrupt(Mannequin body, Consumer<ItemStack> noRoom) {
        if (food == null) {
            return;
        }
        TickParts steps = new TickParts();
        // The game may have ended the meal already. Whether it was eaten is read off the hand, dead or alive.
        boolean ended = steps.ask(() -> !body.hasActiveItem(), false);
        boolean eaten = ended && steps.ask(() -> wasEaten(body), false);
        end(body, eaten, steps, noRoom);
        steps.finish();
    }

    /** Medicine comes before food: a companion in trouble takes the golden apple, not the bread in front of it. */
    private void begin(Mannequin body) {
        ItemStack choice = pack.firstFood(item -> isMedicine(item) && wantsMedicine(body, item));
        if (choice == null) {
            choice = pack.firstFood(item -> !isMedicine(item) && wantsFood(body, item));
        }
        if (choice == null || !takenFromThePack(choice)) {
            return;
        }
        food = choice;
        try {
            body.getEquipment().setItemInMainHand(food);
            body.startUsingItem(EquipmentSlot.HAND);
        } catch (RuntimeException notStarted) {
            // Given back at once: a hand that was never filled would read as a piece eaten.
            TickParts steps = new TickParts();
            end(body, false, steps);
            steps.suppressInto(notStarted);
            throw notStarted;
        }
        say.accept("eating " + name(food));
    }

    /** False if the pack did not have it; if it throws, the pack has it still. */
    private boolean takenFromThePack(ItemStack piece) {
        boolean[] taken = {false};
        pack.moves().run(piece + " out of the pack, to be eaten",
                () -> taken[0] = pack.getInventory().removeItem(piece.clone()).isEmpty(), pack.asItIs());
        return taken[0];
    }

    /** A food a player may eat on a full food level, and that gives status effects: a golden apple. */
    private static boolean isMedicine(ItemStack item) {
        return item.getData(DataComponentTypes.FOOD).canAlwaysEat() && !effectsOf(item).isEmpty();
    }

    private static boolean wantsMedicine(Mannequin body, ItemStack item) {
        boolean stillRunning = effectsOf(item).stream().allMatch(body::hasPotionEffect);
        return HungerAppetite.wantsMedicine((float) body.getHealth(), maxHealth(body), stillRunning);
    }

    private boolean wantsFood(Mannequin body, ItemStack item) {
        int nutrition = item.getData(DataComponentTypes.FOOD).nutrition();
        return HungerAppetite.wantsFood(hunger.foodLevel(), nutrition, body.getHealth() < maxHealth(body));
    }

    private static float maxHealth(Mannequin body) {
        return (float) body.getAttribute(Attribute.MAX_HEALTH).getValue();
    }

    /** Of a meal that has ended: if the game used the piece up it was eaten; otherwise something cut it short. */
    private boolean wasEaten(Mannequin body) {
        ItemStack inHand = body.getEquipment().getItemInMainHand();
        return inHand.isEmpty() || inHand.isSimilar(remainderOf(food));
    }

    private void finish(Mannequin body, boolean eaten) {
        TickParts steps = new TickParts();
        end(body, eaten, steps);
        steps.finish();
    }

    /**
     * The one way a meal ends: it is taken out of hand, then settled. The game is told to stop using a piece that was
     * not eaten, so that it cannot finish it after the piece has gone back.
     */
    private void end(Mannequin body, boolean eaten, TickParts steps) {
        end(body, eaten, steps, left -> dropOrKeep(left, body));
    }

    /**
     * Every step is tried also after an Error in one before it, which goes on at the end: once the piece is out of hand
     * nobody has it until it is settled, and the record may be written right after.
     */
    private void end(Mannequin body, boolean eaten, TickParts steps, Consumer<ItemStack> noRoom) {
        ItemStack piece = takeOutOfHand();
        EachTried withErrors = new EachTried();
        Consumer<Runnable> step = part -> withErrors.run(() -> steps.run(part));
        if (eaten) {
            trouble.eaten();
        } else {
            step.accept(body::clearActiveItem);
        }
        settle(piece, eaten, body, step, noRoom);
        withErrors.passOn();
    }

    /** The meal is no longer in hand, before anything is put anywhere or said, so that nothing after can repeat it. */
    private ItemStack takeOutOfHand() {
        ItemStack piece = food;
        food = null;
        return piece;
    }

    /**
     * Each step of the end of a meal runs on its own, so that one that throws does not stop the next: what the pack
     * is given, the food points, the line, then the hands dressed from the pack.
     */
    private void settle(ItemStack piece, boolean eaten, Mannequin body, Consumer<Runnable> step,
                        Consumer<ItemStack> noRoom) {
        if (eaten) {
            step.accept(() -> keep(remainderOf(piece), noRoom));
            step.accept(() -> {
                FoodProperties props = piece.getData(DataComponentTypes.FOOD);
                hunger.eat(props.nutrition(), props.saturation());
            });
            step.accept(() -> say.accept(String.format(Locale.ROOT, "ate %s: food %d of %d, saturation %.1f%s",
                    name(piece), hunger.foodLevel(), HungerRules.MAX_FOOD, hunger.saturation(),
                    effectsNowOn(body, piece))));
        } else {
            step.accept(() -> keep(piece, noRoom));
            step.accept(() -> say.accept("stopped eating"));
        }
        step.accept(() -> pack.dress(body));
    }

    /**
     * A try threw. Under the limit that is all; on the throw that reaches it a piece in hand goes back by the steps
     * of an ended meal, the hands are dressed, the rest is logged and the owner told if this is the first rest. What
     * those throw is added to {@code threw} as suppressed. Returns {@code threw}, for the caller to throw.
     */
    private RuntimeException troubled(Mannequin body, RuntimeException threw) {
        MealTrouble.Answer answer = trouble.threw();
        if (answer == MealTrouble.Answer.GO_ON) {
            return threw;
        }
        TickParts steps = new TickParts();
        if (food == null) {
            steps.run(() -> pack.dress(body));
        } else {
            // A hand that cannot be read gives the piece back: the meal was not seen to be eaten.
            end(body, steps.ask(() -> wasEaten(body), false), steps);
        }
        steps.run(() -> say.accept("meal resting: it threw " + MealTrouble.MEAL_TRIES + " tries with no meal eaten, no meal for "
                + MealTrouble.MEAL_REST_TICKS + " ticks"));
        // The wording of the line is Proposed.
        if (answer == MealTrouble.Answer.REST_AND_TELL) {
            steps.run(() -> tellOwner.accept(
                    name + " could not eat: it kept going wrong. They will try again in a minute."));
        }
        steps.suppressInto(threw);
        return threw;
    }

    /**
     * A bowl or bottle, or a piece it did not eat after all, goes into the pack; with no room there, or if the pack
     * throws, it goes where {@code noRoom} puts it, by default to the companion's feet. A pack that throws is then
     * still reported. While the companion stands still, or with items in doubt, nothing goes into the pack or away from
     * them, whoever ends the meal: it is kept beside the pack.
     */
    private void keep(ItemStack remainder, Consumer<ItemStack> noRoom) {
        if (remainder == null) {
            return;
        }
        ItemStack item = remainder.clone();
        if (pack.standstill().isPresent() || pack.moves().inDoubt()) {
            keepUntilThereIsRoom(item);
            return;
        }
        Collection<ItemStack> leftOver;
        try {
            leftOver = pack.takeIn(item);
        } catch (GiveBack.UndoFailed inDoubt) {
            throw inDoubt;
        } catch (RuntimeException | Error packThrew) {
            try {
                noRoom.accept(item);
            } catch (RuntimeException dropThrew) {
                packThrew.addSuppressed(dropThrew);
            }
            throw packThrew;
        }
        EachTried dropping = new EachTried();
        leftOver.forEach(left -> dropping.run(() -> noRoom.accept(left)));
        dropping.passOn();
    }

    /**
     * At the companion's feet; if the world does not take it (another plugin refuses the drop, which throws nothing in
     * the game: {@link PackHandOver#drop} finds it out), it is kept beside the pack ({@link #keepUntilThereIsRoom}),
     * so that a meal cut short by a hit or a call away does not lose its food.
     */
    private void dropOrKeep(ItemStack item, Mannequin body) {
        try {
            PackHandOver.drop(body.getLocation(), item);
        } catch (RuntimeException refused) {
            keepUntilThereIsRoom(item);
            say.accept("could not drop " + item + " at their feet; they keep it until the pack has room: " + refused);
        }
    }

    private static ItemStack remainderOf(ItemStack item) {
        UseRemainder remainder = item.getData(DataComponentTypes.USE_REMAINDER);
        return remainder == null ? null : remainder.transformInto();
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

    /** For the log: which of the food's effects the game has put on the body. */
    private static String effectsNowOn(Mannequin body, ItemStack eaten) {
        List<String> names = effectsOf(eaten).stream()
                .filter(body::hasPotionEffect)
                .map(type -> type.getKey().getKey())
                .toList();
        return names.isEmpty() ? "" : "; it now has " + String.join(" and ", names);
    }

    private static String name(ItemStack item) {
        return item.getType().name().toLowerCase(Locale.ROOT);
    }
}
