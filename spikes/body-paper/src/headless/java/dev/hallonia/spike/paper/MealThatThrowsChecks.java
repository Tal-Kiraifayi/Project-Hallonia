package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.MealTrouble;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.Meal;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.bukkit.Material;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * An error in a meal never costs the companion its things or stops it for good (#269). Each is staged on a meal of its
 * own, run by the check, with a line consumer or a stand-in body that throws; the code reads so, and no play has shown
 * it.
 */
final class MealThatThrowsChecks {
    private static final String STAGED = "staged for the meal checks";
    private static final int MAIN_HAND_SLOT = 40;
    private static final int START_AT = 2;
    private static final int FOOD_AT_START = 10;

    private MealThatThrowsChecks() {
    }

    static List<Check> all() {
        return List.of(new EndThatThrows(), new StartThatKeepsThrowing(), new PieceGivenBack(),
                new KeptPieceAndPackThatThrows());
    }

    private static boolean isStaged(RuntimeException thrown) {
        return STAGED.equals(thrown.getMessage());
    }

    /** The real one in everything but one method, which answers as given. */
    private static <T> T with(Class<T> type, T real, String methodName, Supplier<Object> answer) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            if (method.getName().equals(methodName)) {
                return answer.get();
            }
            try {
                return method.invoke(real, args);
            } catch (InvocationTargetException wrapped) {
                throw wrapped.getCause();
            }
        }));
    }

    private static Object staged() {
        throw new IllegalStateException(STAGED);
    }

    private static int inPack(CompanionPack pack, Material type) {
        return pack.getInventory().all(type).values().stream().mapToInt(ItemStack::getAmount).sum();
    }

    /** The end of the log, for a result line: a trouble that lasts writes a hundred lines. */
    private static String lastOf(List<String> said) {
        return String.join(" / ", said.subList(Math.max(0, said.size() - 6), said.size()));
    }

    /** True if the hands show what the pack says they hold: an empty slot, or a marker, is an empty hand. */
    static boolean handsAsThePackSays(Mannequin body, CompanionPack pack) {
        ItemStack said = pack.getInventory().getItem(MAIN_HAND_SLOT);
        ItemStack held = body.getEquipment().getItemInMainHand();
        if (said == null || CompanionPack.isMarker(said)) {
            return held.isEmpty();
        }
        return said.isSimilar(held);
    }

    private static final class EndThatThrows implements Check {
        private static final int TICKS_AFTER = 6;
        private final List<String> said = new ArrayList<>();
        private Mannequin body;
        private CompanionPack pack;
        private Hunger hunger;
        private Meal meal;
        private int threw;
        private int threwAt = -1;

        @Override
        public String id() {
            return "meal_end_that_throws_gives_the_leftover_and_food_once";
        }

        @Override
        public String claim() {
            return "A stew eaten to its end whose events line throws: the error goes out, and over the next ticks the"
                    + " pack holds exactly one bowl, the food points were added once, no stew is left, and the hands"
                    + " are as the pack says";
        }

        @Override
        public int timeoutTicks() {
            return 120;
        }

        @Override
        public void start(Arena arena) {
            body = arena.mannequin(0, 0);
            pack = new CompanionPack("Ranger");
            pack.getInventory().addItem(new ItemStack(Material.MUSHROOM_STEW, 1));
            hunger = new Hunger();
            hunger.set(FOOD_AT_START, 0.0F);
            // The line a meal says when it ends throws, once.
            meal = new Meal(pack, hunger, line -> {
                said.add(line);
                if (line.startsWith(dev.hallonia.spike.core.Meal.ATE_PREFIX) && threw == 0) {
                    throw new IllegalStateException(STAGED);
                }
            }, "Ranger", said::add);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < START_AT) {
                return null;
            }
            try {
                meal.tick(body);
            } catch (IllegalStateException thrown) {
                if (!isStaged(thrown)) {
                    throw thrown;
                }
                threw++;
                threwAt = tick;
            }
            if (threwAt < 0 || tick < threwAt + TICKS_AFTER) {
                return null;
            }
            int bowls = inPack(pack, Material.BOWL);
            int stews = inPack(pack, Material.MUSHROOM_STEW);
            boolean handsRight = handsAsThePackSays(body, pack);
            boolean stewInHand = body.getEquipment().getItemInMainHand().getType() == Material.MUSHROOM_STEW;
            long ateLines = said.stream().filter(line -> line.startsWith(dev.hallonia.spike.core.Meal.ATE_PREFIX)).count();
            String detail = Checks.fmt("the end threw %d time(s); %d ticks later: %d bowl(s) in the pack, %d stew(s)"
                            + " in the pack, stew in the hand %b, food %d (was %d, a stew gives 6), still eating %b,"
                            + " hands as the pack says %b; 'ate' lines %d; log: %s",
                    threw, tick - threwAt, bowls, stews, stewInHand, hunger.foodLevel(), FOOD_AT_START, meal.isEating(),
                    handsRight, ateLines, lastOf(said));
            boolean pass = threw == 1 && bowls == 1 && stews == 0 && !stewInHand
                    && hunger.foodLevel() == FOOD_AT_START + 6 && !meal.isEating() && handsRight && ateLines == 1;
            return pass ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("the meal never reached its end; log: " + lastOf(said));
        }
    }

    private static final class StartThatKeepsThrowing implements Check {
        private static final int BREAD = 3;
        private static final int FOOD_OF_BREAD = 5;
        private final List<String> said = new ArrayList<>();
        private final List<String> told = new ArrayList<>();
        private Mannequin real;
        private Mannequin throwing;
        private CompanionPack pack;
        private Hunger hunger;
        private Meal meal;
        private int starts;
        private int threw;
        private boolean staged;
        private String detailOfTheRest = "";
        private boolean restHeld;

        @Override
        public String id() {
            return "meal_that_keeps_throwing_rests_and_keeps_the_food";
        }

        @Override
        public String claim() {
            return "A meal whose start throws on every try: after 100 throws the pack holds as many pieces as before,"
                    + " the hands are as the pack says, the companion is not eating, the owner is told once, no try is"
                    + " made for the next 1200 asks, the 1201st is tried, and with the fault gone a meal is eaten";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            real = arena.mannequin(0, 0);
            throwing = with(Mannequin.class, real, "startUsingItem", () -> {
                starts++;
                throw new IllegalStateException(STAGED);
            });
            pack = new CompanionPack("Ranger");
            pack.getInventory().addItem(new ItemStack(Material.BREAD, BREAD));
            hunger = new Hunger();
            hunger.set(FOOD_AT_START, 0.0F);
            meal = new Meal(pack, hunger, said::add, "Ranger", told::add);
        }

        /** One ask of the meal; true if it threw what the check staged. */
        private boolean ask(Mannequin body) {
            try {
                meal.tick(body);
                return false;
            } catch (IllegalStateException thrown) {
                if (!isStaged(thrown)) {
                    throw thrown;
                }
                threw++;
                return true;
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < START_AT) {
                return null;
            }
            if (!staged) {
                staged = true;
                return stageTheTrouble();
            }
            ask(real);
            if (said.stream().noneMatch(line -> line.startsWith(dev.hallonia.spike.core.Meal.ATE_PREFIX + "bread"))) {
                return null;
            }
            long toldLines = told.size();
            String detail = Checks.fmt("%s; later with the fault gone: ate bread, %d in the pack (had %d), food %d"
                            + " (was %d, bread gives %d), the owner was told %d time(s): %s; log: %s",
                    detailOfTheRest, inPack(pack, Material.BREAD), BREAD, hunger.foodLevel(), FOOD_AT_START,
                    FOOD_OF_BREAD, toldLines, told, lastOf(said));
            boolean pass = restHeld && inPack(pack, Material.BREAD) == BREAD - 1
                    && hunger.foodLevel() == FOOD_AT_START + FOOD_OF_BREAD && toldLines == 1;
            return pass ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        /**
         * Asks until the 100th throw, judges that, then asks through the rest with the same failing body: none of those
         * asks tries anything, and the one after them does.
         */
        private Outcome stageTheTrouble() {
            int asks = 0;
            while (threw < MealTrouble.MEAL_TRIES && asks < 4 * MealTrouble.MEAL_TRIES) {
                ask(throwing);
                asks++;
            }
            int breadAfter = inPack(pack, Material.BREAD);
            boolean handsRight = handsAsThePackSays(real, pack);
            boolean eating = meal.isEating();
            int startsAtTheLimit = starts;
            long restLines = said.stream().filter(line -> line.startsWith(dev.hallonia.spike.core.Meal.RESTING_PREFIX)).count();
            int toldAtTheLimit = told.size();
            boolean quiet = true;
            for (int rest = 0; rest < MealTrouble.MEAL_REST_TICKS; rest++) {
                quiet &= !ask(throwing) && !meal.isEating();
            }
            int startsInTheRest = starts - startsAtTheLimit;
            boolean triedAfter = ask(throwing);
            boolean tried = starts == startsAtTheLimit + 1;
            restHeld = quiet && startsInTheRest == 0 && triedAfter && tried;
            detailOfTheRest = Checks.fmt("after %d throws in %d asks: %d bread in the pack (had %d), hands as the pack"
                            + " says %b, eating %b, owner told %d time(s): %s, %d rest line(s) in the log; during"
                            + " %d asks of rest %d starts were made and no throw (quiet %b); the next ask tried %b",
                    threw - (triedAfter ? 1 : 0), asks, breadAfter, BREAD, handsRight, eating, toldAtTheLimit, told,
                    restLines, MealTrouble.MEAL_REST_TICKS, startsInTheRest, quiet, tried);
            boolean atTheLimit = startsAtTheLimit == MealTrouble.MEAL_TRIES && breadAfter == BREAD && handsRight
                    && !eating && toldAtTheLimit == 1 && told.get(0).equals(
                            "Ranger could not eat: it kept going wrong. They will try again in a minute.")
                    && restLines == 1;
            if (!atTheLimit || !restHeld) {
                return Outcome.fail(detailOfTheRest + "; log: " + lastOf(said));
            }
            return null;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("no meal was eaten once the fault was gone; " + detailOfTheRest + "; log: "
                    + lastOf(said));
        }
    }

    /** What it keeps beside its pack ({@link Meal#keepUntilThereIsRoom}), and a pack that throws half way. */
    private static final class KeptPieceAndPackThatThrows implements Check {
        private static final int LOGS = 3;
        private static final int ASKS = 3;
        private final List<String> said = new ArrayList<>();
        private boolean packThrows;
        private Mannequin body;
        private CompanionPack pack;
        private Meal meal;

        @Override
        public String id() {
            return "meal_kept_piece_is_in_one_place_though_the_pack_throws_half_way";
        }

        @Override
        public String claim() {
            return "Three logs kept beside a pack that puts two in and then throws: on each of three ticks the"
                    + " error goes out, the pack holds no log, the three are kept, and a meal is begun all the same;"
                    + " once the pack works, the three are in it, once, and nothing is kept";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            body = arena.mannequin(0, 0);
            pack = new CompanionPack("Ranger", this::throwingHalfWay);
            pack.getInventory().setItem(0, new ItemStack(Material.BREAD, 1));
            Hunger hunger = new Hunger();
            hunger.set(FOOD_AT_START, 0.0F);
            meal = new Meal(pack, hunger, said::add, "Ranger", said::add);
            meal.keepUntilThereIsRoom(new ItemStack(Material.OAK_LOG, LOGS));
        }

        private Inventory throwingHalfWay(Inventory real) {
            return (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(),
                    new Class<?>[] {Inventory.class}, (proxy, method, args) -> {
                        if (packThrows && method.getName().equals("addItem")) {
                            ItemStack item = ((ItemStack[]) args[0])[0];
                            real.addItem(item.asQuantity(item.getAmount() - 1));
                            return staged();
                        }
                        try {
                            return method.invoke(real, args);
                        } catch (InvocationTargetException wrapped) {
                            throw wrapped.getCause();
                        }
                    });
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < START_AT) {
                return null;
            }
            packThrows = true;
            int threw = 0;
            boolean inOnePlace = true;
            for (int ask = 0; ask < ASKS; ask++) {
                threw += PieceGivenBack.threw(() -> meal.tick(body)) ? 1 : 0;
                inOnePlace &= inPack(pack, Material.OAK_LOG) == 0 && kept() == LOGS;
            }
            boolean eating = meal.isEating();
            packThrows = false;
            meal.tick(body);
            int logs = inPack(pack, Material.OAK_LOG);
            String detail = Checks.fmt("%d of %d ticks threw; no log in the pack and all kept each time %b; eating"
                            + " %b; with the pack working %d in the pack, %d kept; log: %s", threw, ASKS, inOnePlace,
                    eating, logs, kept(), lastOf(said));
            boolean pass = threw == ASKS && inOnePlace && eating && logs == LOGS && kept() == 0;
            return pass ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        private int kept() {
            return meal.keptForThePack().stream().mapToInt(ItemStack::getAmount).sum();
        }
    }

    /** A piece whose meal cannot start, or cannot be read when it is cut short, goes back to the pack at once. */
    private static final class PieceGivenBack implements Check {
        private final List<String> said = new ArrayList<>();
        private Mannequin body;
        private CompanionPack pack;
        private Hunger hunger;
        private Meal meal;

        @Override
        public String id() {
            return "meal_that_cannot_start_or_be_read_gives_the_piece_back";
        }

        @Override
        public String claim() {
            return "One bread. A start whose hand cannot be filled, and a meal cut short on a body that cannot say"
                    + " whether it is eating: each time the error goes out once, the bread is in the pack, no food"
                    + " points are added, the companion is not eating and the hands are as the pack says";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            body = arena.mannequin(0, 0);
            pack = new CompanionPack("Ranger");
            pack.getInventory().addItem(new ItemStack(Material.BREAD, 1));
            hunger = new Hunger();
            hunger.set(FOOD_AT_START, 0.0F);
            meal = new Meal(pack, hunger, said::add, "Ranger", said::add);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < START_AT) {
                return null;
            }
            EntityEquipment noHand = with(EntityEquipment.class, body.getEquipment(), "setItemInMainHand",
                    MealThatThrowsChecks::staged);
            Mannequin cannotHold = with(Mannequin.class, body, "getEquipment", () -> noHand);
            Mannequin cannotSay = with(Mannequin.class, body, "hasActiveItem", MealThatThrowsChecks::staged);
            boolean startThrew = threw(() -> meal.tick(cannotHold));
            boolean afterStart = pieceIsBack();
            String detail = "after the start that threw (" + startThrew + "): " + state();
            meal.tick(body);
            boolean underWay = meal.isEating() && body.hasActiveItem();
            boolean cutThrew = threw(() -> meal.interrupt(cannotSay));
            boolean afterCut = pieceIsBack();
            detail += "; a meal under way " + underWay + ", after it was cut short (" + cutThrew + "): " + state();
            boolean quiet = !threw(() -> meal.interrupt(cannotSay));
            detail += "; cut short again, no error " + quiet + "; log: " + lastOf(said);
            boolean pass = startThrew && afterStart && underWay && cutThrew && afterCut && quiet;
            return pass ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        private boolean pieceIsBack() {
            return inPack(pack, Material.BREAD) == 1 && hunger.foodLevel() == FOOD_AT_START && !meal.isEating()
                    && !body.hasActiveItem() && handsAsThePackSays(body, pack);
        }

        private String state() {
            return Checks.fmt("%d bread in the pack (1), food %d (%d), eating %b, body using an item %b, hands as the"
                            + " pack says %b", inPack(pack, Material.BREAD), hunger.foodLevel(), FOOD_AT_START,
                    meal.isEating(), body.hasActiveItem(), handsAsThePackSays(body, pack));
        }

        private static boolean threw(Runnable step) {
            try {
                step.run();
                return false;
            } catch (IllegalStateException thrown) {
                if (!isStaged(thrown)) {
                    throw thrown;
                }
                return true;
            }
        }
    }
}
