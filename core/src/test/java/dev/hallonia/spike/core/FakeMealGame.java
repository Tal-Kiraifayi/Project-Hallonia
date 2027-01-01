package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * A pack, its foods and a body for the tests of a meal; an item is its name. Bread and the golden apple have the game's
 * numbers (FoodProperties in the 26.3 source), and a stew leaves a bowl.
 */
final class FakeMealGame implements Larder<String>, Foods<String>, Eater<String> {
    final List<String> pack = new ArrayList<>();
    final List<String> dropped = new ArrayList<>();
    final List<String> effects = new ArrayList<>();
    int rows = 36;
    double health = 20.0;
    String hand = "sword";
    boolean using;
    boolean refusesToStart;
    boolean refusesDrops;
    boolean closed;
    boolean inDoubt;

    /** What the game does as the use time runs out. */
    void mealRunsOut() {
        using = false;
        hand = remainderOf(hand).orElse("");
    }

    @Override
    public Optional<String> firstFood(Predicate<String> wanted) {
        return pack.stream().filter(item -> nutrition(item) > 0).filter(wanted).findFirst();
    }

    @Override
    public boolean takeOut(String piece) {
        return pack.remove(piece);
    }

    @Override
    public Collection<String> takeIn(String item) {
        if (pack.size() >= rows) {
            return List.of(item);
        }
        pack.add(item);
        return List.of();
    }

    @Override
    public boolean isInDoubt() {
        return inDoubt;
    }

    @Override
    public boolean isClosed() {
        return closed;
    }

    @Override
    public int nutrition(String food) {
        return switch (food) {
            case "bread" -> 5;
            case "golden_apple" -> 4;
            case "stew" -> 6;
            default -> 0;
        };
    }

    @Override
    public float saturation(String food) {
        return food.equals("golden_apple") ? 9.6F : food.equals("stew") ? 7.2F : 6.0F;
    }

    @Override
    public boolean isMedicine(String food) {
        return food.equals("golden_apple");
    }

    @Override
    public Optional<String> remainderOf(String food) {
        return food.equals("stew") ? Optional.of("bowl") : Optional.empty();
    }

    @Override
    public String name(String item) {
        return item;
    }

    @Override
    public String copyOf(String item) {
        return item;
    }

    @Override
    public double health() {
        return health;
    }

    @Override
    public float greatestHealth() {
        return 20.0F;
    }

    @Override
    public void startEating(String piece) {
        if (refusesToStart) {
            throw new IllegalStateException("the start throws");
        }
        hand = piece;
        using = true;
    }

    @Override
    public boolean isUsingAnItem() {
        return using;
    }

    @Override
    public void stopUsing() {
        using = false;
    }

    @Override
    public boolean handIsEmptyOrHolds(Optional<String> remainder) {
        return hand.isEmpty() || remainder.filter(hand::equals).isPresent();
    }

    @Override
    public boolean hasAllEffectsOf(String food) {
        return effects.contains(food);
    }

    @Override
    public List<String> effectsNowOn(String food) {
        return effects.contains(food) ? List.of("regeneration") : List.of();
    }

    @Override
    public void dress() {
        hand = "sword";
    }

    @Override
    public void drop(String item) {
        if (refusesDrops) {
            throw new IllegalStateException("the drop is refused");
        }
        dropped.add(item);
    }
}
